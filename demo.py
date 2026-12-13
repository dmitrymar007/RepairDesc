import argparse
import csv
import io
import json
import re
import shlex
import subprocess
import sys
import time
from concurrent.futures import ThreadPoolExecutor
from contextlib import contextmanager
from datetime import datetime, timedelta
from pathlib import Path
from tempfile import TemporaryDirectory
from threading import Barrier


ROOT = Path(__file__).resolve().parent
JAR = ROOT / "target" / "repairdesk-1.0.0.jar"
SERVER_COMMAND = ["java", "-jar", str(JAR), "--server.address=127.0.0.1", "--server.port=0"]


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def step(title, pause):
    print(f"\n=== {title} ===", flush=True)
    if pause:
        input("Нажмите Enter, чтобы продолжить… ")


def request(base_url, method, path, body=None):
    command = ["curl", "-isS", "--max-time", "5", "--noproxy", "127.0.0.1",
               "-X", method, base_url + path]
    if body is not None:
        command.extend(["-H", "Content-Type: application/json", "-d", json.dumps(body)])
    output = subprocess.run(command, capture_output=True, encoding="utf-8", check=True).stdout
    header_block, _, body_text = output.partition("\n\n")
    status_line, *header_lines = header_block.splitlines()
    headers = dict(line.split(":", 1) for line in header_lines)
    headers = {key.lower(): value.strip() for key, value in headers.items()}
    data = json.loads(body_text) if body_text else None
    return command, status_line, headers, data


def show(response, expected_status=None):
    command, status_line, headers, data = response
    status = int(status_line.split()[1])
    print(f"$ {shlex.join(command)}")
    print(status_line.rstrip())
    if "location" in headers:
        print(f"Location: {headers['location']}")
    if data is not None:
        print(json.dumps(data, ensure_ascii=False, indent=2))
    if expected_status is not None:
        require(status == expected_status, f"Ожидался HTTP {expected_status}, получен {status}")
    return status, data


@contextmanager
def server(directory, *options):
    with TemporaryDirectory(prefix="repairdesk-server-") as log_directory:
        log_path = Path(log_directory) / "spring.log"
        command = [*SERVER_COMMAND, f"--repair.export.directory={directory}", *options]
        print(f"$ {shlex.join(command)}", flush=True)
        with log_path.open("w", encoding="utf-8") as log:
            process = subprocess.Popen(command, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT)
        try:
            deadline = time.monotonic() + 30
            while time.monotonic() < deadline and process.poll() is None:
                log_text = log_path.read_text(encoding="utf-8", errors="replace")
                port = re.search(r"Tomcat started on port (\d+)", log_text)
                if port:
                    base_url = f"http://127.0.0.1:{port.group(1)}"
                    try:
                        _, _, _, tickets = request(base_url, "GET", "/tickets")
                        if [t["status"] for t in tickets] == ["IN_PROGRESS", "RECEIVED", "READY"]:
                            break
                    except subprocess.CalledProcessError:
                        pass
                time.sleep(0.1)
            else:
                raise RuntimeError("RepairDesk не запустился с демоданными.\n" +
                                   log_path.read_text(encoding="utf-8", errors="replace"))
            yield base_url
        finally:
            if process.poll() is None:
                process.terminate()
                try:
                    process.wait(timeout=10)
                except subprocess.TimeoutExpired:
                    process.kill()
                    process.wait()


def create_ticket(base_url, name, priority=None):
    body = {"deviceName": name, "issueDescription": "Does not turn on"}
    if priority is not None:
        body["priority"] = priority
    response = request(base_url, "POST", "/tickets", body)
    _, ticket = show(response, 201)
    location = response[2].get("location")
    require(location == f"/tickets/{ticket['id']}", "Неверный заголовок Location")
    require(ticket["status"] == "RECEIVED", "Новая заявка должна иметь статус RECEIVED")
    return location, ticket


def check_deadline(ticket, hours):
    received_at = datetime.fromisoformat(ticket["receivedAt"].replace("Z", "+00:00"))
    due_at = datetime.fromisoformat(ticket["dueAt"].replace("Z", "+00:00"))
    require(due_at - received_at == timedelta(hours=hours), f"Ожидался срок {hours} ч")
    print(f"Проверено: срок ремонта {hours} ч.")


def show_lifecycle(url, pause):
    step("Очередь, приём заявки и фильтры", pause)
    _, queue = show(request(url, "GET", "/tickets"), 200)
    require([ticket["id"] for ticket in queue] == [2, 1, 3], "Неверный порядок демозаявок")
    path, ticket = create_ticket(url, "Tablet", "URGENT")
    check_deadline(ticket, 8)
    _, filtered = show(request(url, "GET", "/tickets?status=RECEIVED&priority=URGENT"), 200)
    require(filtered == [ticket], "Фильтры должны вернуть только новую срочную заявку")

    step("Назначение мастера и отказ в досрочной выдаче", pause)
    status_path = path + "/status"
    _, assigned = show(request(url, "PATCH", status_path,
                               {"status": "IN_PROGRESS", "technicianId": 1}), 200)
    require(assigned["status"] == "IN_PROGRESS" and assigned["technicianId"] == 1,
            "Назначение мастера не сохранилось")
    _, problem = show(request(url, "PATCH", status_path, {"status": "ISSUED"}), 409)
    require(problem["code"] == "INVALID_TRANSITION", "Неверный код отказа")
    _, after_rejection = show(request(url, "GET", path), 200)
    require(after_rejection == assigned, "Неудачный запрос изменил заявку")

    step("Завершение ремонта и выдача устройства", pause)
    _, ready = show(request(url, "PATCH", status_path,
                            {"status": "READY", "resolution": "Replaced the battery"}), 200)
    require(ready["status"] == "READY", "Ремонт должен перейти в READY")
    _, issued = show(request(url, "PATCH", status_path, {"status": "ISSUED"}), 200)
    require(issued["status"] == "ISSUED" and issued["technicianId"] == 1 and
            issued["resolution"] == "Replaced the battery" and issued["dueAt"] == ticket["dueAt"],
            "После выдачи должны сохраниться мастер, результат и срок")
    _, saved = show(request(url, "GET", path), 200)
    require(saved == issued, "Выданная заявка должна оставаться доступной")


def show_report(url, directory, pause):
    step("Отчёт о загрузке и выгрузка CSV", pause)
    _, report = show(request(url, "GET", "/reports/workload"), 200)
    statuses = ("RECEIVED", "IN_PROGRESS", "READY", "ISSUED")
    expected = {"byStatus": dict.fromkeys(statuses, 1), "overdueCount": 0}
    require(report == expected, "Отчёт о загрузке содержит неверные количества")
    show(request(url, "POST", "/reports/workload/export"), 204)
    report_file = directory / "workload.csv"
    content = report_file.read_text(encoding="utf-8")
    print(f"$ cat {shlex.quote(str(report_file))}\n{content}", end="")
    expected_rows = [["metric", "status", "count"]]
    expected_rows.extend(["byStatus", status, str(report["byStatus"][status])] for status in statuses)
    expected_rows.append(["overdueCount", "", str(report["overdueCount"])])
    require(list(csv.reader(io.StringIO(content))) == expected_rows, "CSV отличается от отчёта")


def show_concurrent_assignment(url, pause):
    step("Два одновременных назначения одной заявки", pause)
    start = Barrier(2, timeout=5)

    def assign(technician_id):
        start.wait()
        return request(url, "PATCH", "/tickets/1/status",
                       {"status": "IN_PROGRESS", "technicianId": technician_id})

    with ThreadPoolExecutor(max_workers=2) as pool:
        responses = list(pool.map(assign, (1, 2)))
    results = [show(response) for response in responses]
    require(sorted(status for status, _ in results) == [200, 409], "Должно быть одно назначение")
    accepted = next(data for status, data in results if status == 200)
    rejected = next(data for status, data in results if status == 409)
    require(rejected["code"] == "INVALID_TRANSITION", "Неверный код отказа")
    _, saved = show(request(url, "GET", "/tickets/1"), 200)
    require(saved["technicianId"] == accepted["technicianId"], "Должен сохраниться победивший мастер")


def main():
    parser = argparse.ArgumentParser(description="Показ RepairDesk в терминале")
    parser.add_argument("--auto", action="store_true", help="пройти все этапы без пауз")
    parser.add_argument("--skip-build", action="store_true", help="запустить уже собранный JAR")
    args = parser.parse_args()
    pause = sys.stdin.isatty() and not args.auto

    if not args.skip_build:
        step("Сборка и автоматические тесты", pause)
        print("$ mvn verify", flush=True)
        subprocess.run(["mvn", "verify"], cwd=ROOT, check=True)
    require(JAR.is_file(), f"JAR не найден: {JAR}. Запустите сценарий без --skip-build.")

    with TemporaryDirectory(prefix="repairdesk-demo-") as temp:
        directory = Path(temp)
        with server(directory) as url:
            show_lifecycle(url, pause)
            show_report(url, directory, pause)
            show_concurrent_assignment(url, pause)
        step("Срок срочного ремонта 4 часа без пересборки", pause)
        with server(directory, "--repair.sla.urgent=4h") as url:
            _, urgent = create_ticket(url, "Laptop", "URGENT")
            check_deadline(urgent, 4)
            _, normal = create_ticket(url, "Monitor")
            check_deadline(normal, 48)

    step("Отказ запуска при неверном SLA", pause)
    command = [*SERVER_COMMAND, "--repair.sla.urgent=48h"]
    print(f"$ {shlex.join(command)}", flush=True)
    failure = subprocess.run(command, cwd=ROOT, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                             encoding="utf-8", timeout=30)
    messages = [line.strip() for line in failure.stdout.splitlines() if "SLA durations" in line]
    require(failure.returncode != 0 and messages, f"Ожидался отказ из-за SLA:\n{failure.stdout}")
    print(messages[0])
    print("\nДемонстрация завершена. Все проверки прошли.")


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        sys.exit("\nДемонстрация остановлена.")
    except (RuntimeError, ValueError, OSError, subprocess.SubprocessError) as error:
        sys.exit(f"Проверка завершилась ошибкой: {error}")
