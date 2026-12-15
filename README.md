# RepairDesk

Приложение для небольшой ремонтной мастерской. REST API позволяет принимать устройства, назначать мастеров, завершать ремонт, выдавать устройства и получать отчёт о загрузке.

логи:
дата(время), ip устройства, метод запроса (get/post и прочее), запрос (например http://localhost:8080/tickets)

## 1. Сборка и запуск

Проект создан из шаблона [Spring Initializr](https://start.spring.io): Maven, Java, Spring Boot 4.2.0, JAR, Java 25, Spring Web и Validation.

Из корневого каталога проекта:

```bash
mvn verify
java -jar target/repairdesk-1.0.0.jar
```

JDK 25 используется без preview-функций. Версия Spring Boot закреплена в `pom.xml`.

| Зависимость | Назначение |
| --- | --- |
| spring-boot-starter-webmvc | REST-контроллеры, обработка JSON, встроенный HTTP-сервер |
| spring-boot-starter-validation | Проверка входных DTO через Jakarta Validation |
| spring-boot-starter-webmvc-test | JUnit Jupiter, MockMvc, интеграционные тесты |
| spring-boot-maven-plugin | Сборка запускаемого JAR |

По умолчанию сервер доступен по адресу `http://localhost:8080`. Интерфейс в браузере не нужен: запросы вводятся вручную через `curl` во втором терминале.

### Журнал HTTP-запросов

При запуске из корня проекта Tomcat дописывает запросы в `logs/requests.log`. В каждой строке четыре поля, разделённые `|`. Адрес записывается до знака `?`.

| Дата и время | IP клиента | Метод | URL запроса |
| --- | --- | --- | --- |
| `2026-12-15 13:15:00.123 +0700` | `127.0.0.1` | `GET` | `http://localhost:8080/tickets` |

Чтобы смотреть новые строки в отдельном терминале, выполните из корня проекта:

```bash
tail -n 0 -F logs/requests.log
```

Отправьте запрос командой `curl -i http://localhost:8080/tickets`. Строка появится после обработки запроса. В `application.yml` отключена буферизация журнала, поэтому Tomcat сразу записывает завершённые запросы. Журнал тестового сервера хранится отдельно в `target/test-logs`.

## 2. Демонстрационные данные

При старте приложения выполняется бин `ApplicationRunner` в `RepairDeskConfiguration`. Добавляются два мастера и три заявки.

| ID мастера | Имя |
| --- | --- |
| 1 | Alex |
| 2 | Maria |

| ID заявки | Устройство | Приоритет | Статус |
| --- | --- | --- | --- |
| 1 | Headphones | NORMAL | RECEIVED |
| 2 | Laptop | URGENT | IN_PROGRESS |
| 3 | Phone | NORMAL | READY |

Хранилище находится в памяти, поэтому при перезапуске создаётся заново. Чтобы отключить демоданные, можно передать `--repair.demo.enabled=false`.

## 3. Проверка REST API в терминале

Следующие команды рассчитаны на свежий запуск с демоданными. После создания новой заявки её ID будет равен 4. Если приложение уже использовалось, вместо 4 подставьте ID из заголовка Location.

### Очередь заявок

```bash
curl -i http://localhost:8080/tickets
```

Срочные заявки идут первыми. При равном приоритете применяется сортировка по времени приёма, а затем по ID.

### Приём устройства

```bash
curl -i -X POST http://localhost:8080/tickets -H 'Content-Type: application/json' -d '{"deviceName":"Tablet","issueDescription":"Does not turn on","priority":"URGENT"}'
```

Ответ: 201 Created, заголовок `Location: /tickets/4`, статус заявки RECEIVED. В ответе также содержатся `receivedAt` и `dueAt`.

Чтение новой заявки и поиск по двум фильтрам одновременно:

```bash
curl -i http://localhost:8080/tickets/4
curl -i 'http://localhost:8080/tickets?status=RECEIVED&priority=URGENT'
```

### Недопустимый переход

Попытка выдать устройство до ремонта:

```bash
curl -i -X PATCH http://localhost:8080/tickets/4/status -H 'Content-Type: application/json' -d '{"status":"ISSUED"}'
```

Ожидается 409 Conflict, Problem Details с полем `"code":"INVALID_TRANSITION"`.

### Назначение мастера

```bash
curl -i -X PATCH http://localhost:8080/tickets/4/status -H 'Content-Type: application/json' -d '{"status":"IN_PROGRESS","technicianId":1}'
```

Ожидается 200 OK, новый статус IN_PROGRESS и ID мастера 1.

### Завершение ремонта

```bash
curl -i -X PATCH http://localhost:8080/tickets/4/status -H 'Content-Type: application/json' -d '{"status":"READY","resolution":"Replaced the battery"}'
```

### Выдача устройства

```bash
curl -i -X PATCH http://localhost:8080/tickets/4/status -H 'Content-Type: application/json' -d '{"status":"ISSUED"}'
curl -i http://localhost:8080/tickets/4
```

Заявка остаётся доступной со статусом ISSUED, мастером, результатом ремонта и исходным сроком.

### Отчёт

```bash
curl -i http://localhost:8080/reports/workload
```

При наличии только трёх демозаявок и новой выданной заявки ожидается:

```json
{
  "byStatus": {
    "RECEIVED": 1,
    "IN_PROGRESS": 1,
    "READY": 1,
    "ISSUED": 1
  },
  "overdueCount": 0
}
```

Просроченными считаются только заявки RECEIVED и IN_PROGRESS, у которых текущее время строго позже срока ремонта.

## 4. Ошибки HTTP

| HTTP | code | Причина |
| --- | --- | --- |
| 400 | INVALID_REQUEST | Некорректный JSON, неизвестный статус/приоритет или нет обязательных данных |
| 404 | TICKET_NOT_FOUND | Заявка не найдена |
| 404 | TECHNICIAN_NOT_FOUND | Мастер не найден |
| 409 | INVALID_TRANSITION | Переход недопустим или назначение уже выполнено |
| 500 | REPORT_EXPORT_FAILED | Не удалось опубликовать CSV |

Проверка запроса на смену статуса выполняется до поиска заявки, затем проверяется переход, и только после этого — наличие мастера.

## 5. Настройка сроков через YAML

В `src/main/resources/application.yml` заданы 48 часов для NORMAL и 8 часов для URGENT. Для проверки переопределения остановите сервер (Ctrl+C) и запустите тот же JAR:

```bash
java -jar target/repairdesk-1.0.0.jar --repair.sla.urgent=4h
```

Создайте две заявки:

```bash
curl -i -X POST http://localhost:8080/tickets -H 'Content-Type: application/json' -d '{"deviceName":"Laptop","issueDescription":"No power","priority":"URGENT"}'
curl -i -X POST http://localhost:8080/tickets -H 'Content-Type: application/json' -d '{"deviceName":"Monitor","issueDescription":"No picture"}'
```

Разница между dueAt и receivedAt у первой должна быть 4 часа, у второй — 48 часов. Пересобирать проект не нужно.

Проверка недопустимой конфигурации (выполнить после остановки сервера):

```bash
java -jar target/repairdesk-1.0.0.jar --repair.sla.urgent=48h
```

Приложение не запустится, потому что срочный срок должен быть меньше обычного.

## 6. Дополнительный модуль: файлы

Выбран модуль выгрузки отчёта в CSV. Он не требует базы данных или других сервисов.

```bash
curl -i -X POST http://localhost:8080/reports/workload/export
cat reports/workload.csv
```

Ответ на выгрузку — 204 No Content. Путь к каталогу определяется параметром `repair.export.directory` в YAML. Имя файла — `workload.csv`, кодировка UTF-8, разделитель — запятая. Формат:

```csv
metric,status,count
byStatus,RECEIVED,1
byStatus,IN_PROGRESS,1
byStatus,READY,1
byStatus,ISSUED,1
overdueCount,,0
```

Экспортёр сначала пишет во временный файл в том же каталоге, после чего выполняет перемещение с ATOMIC_MOVE. Если это не поддерживается или происходит ошибка публикации, возвращается ошибка, а предыдущий отчёт не перезаписывается частично. Тест воспроизводит отказ перемещения и проверяет сохранность предыдущего файла.

## 7. Структура проекта

| Пакет | Назначение |
| --- | --- |
| domain | Модель заявки, мастер, приоритет, статусы, правила переходов и просрочки |
| application | Сервис, интерфейсы хранилищ, модель отчёта |
| infrastructure.memory | Реализации репозиториев в памяти |
| infrastructure.files | Экспорт отчёта |
| web | REST-контроллеры, DTO, mapper, обработка ошибок |
| config | Создание бинов, Clock, настройка SLA, демоданные |

При обычном запросе цепочка выглядит так: контроллер принимает DTO, передаёт данные сервису, сервис обращается к интерфейсу репозитория и использует правила модели. Реализация репозитория находится во внешнем слое. Полученная заявка преобразуется в DTO компонентом TicketMapper.

Внутренние пакеты domain и application не зависят от Spring. Срок ремонта вычисляется один раз при создании заявки в TicketService на основе Clock и настроенной длительности. SlaProperties связывает YAML с типом Duration и проверяет значения на старте.

При смене статуса репозиторий выполняет метод update с блокировкой synchronized. Чтение текущей заявки, проверка перехода и сохранение выполняются под одним монитором. Поэтому при двух одновременных назначениях мастер первого успешного запроса сохраняется, а второй запрос получает INVALID_TRANSITION.

## 8. Автоматические тесты

Все тесты запускаются командой `mvn verify`.

| Класс | Проверка |
| --- | --- |
| TicketServiceTest | Сроки, граница просрочки, жизненный цикл, фильтры, сортировка, отчёт и порядок проверок. Без Spring, с фиксированным Clock и подменой репозитория. |
| TicketControllerTest | HTTP 201 и Location, успешный переход, Problem Details с 400, 404 и 409. |
| RepairDeskApplicationTests | Реальные HTTP-запросы к запущенному контексту, переопределение SLA и выгрузка CSV. |
| SlaConfigurationTest | Отказ запуска с недопустимыми значениями SLA. |
| ConcurrentAssignmentTest | Два потока назначают разных мастеров на одну заявку, успешен ровно один. |
| WorkloadCsvExporterTest | Формат CSV, обновление и сохранение старого файла при ошибке публикации. |
