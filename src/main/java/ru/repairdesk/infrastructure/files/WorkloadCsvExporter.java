package ru.repairdesk.infrastructure.files;

import ru.repairdesk.application.WorkloadReport;
import ru.repairdesk.domain.TicketStatus;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public class WorkloadCsvExporter {
    private final Path directory;

    public WorkloadCsvExporter(Path directory) {
        this.directory = directory;
    }

    public void export(WorkloadReport report) throws IOException {
        StringBuilder csv = new StringBuilder("metric,status,count\n");
        for (TicketStatus status : TicketStatus.values()) {
            csv.append("byStatus,").append(status).append(',')
                    .append(report.byStatus().get(status)).append('\n');
        }
        csv.append("overdueCount,,").append(report.overdueCount()).append('\n');

        Files.createDirectories(directory);
        Path temp = Files.createTempFile(directory, "workload-", ".tmp");
        try {
            Files.writeString(temp, csv.toString(), StandardCharsets.UTF_8);
            publish(temp, directory.resolve("workload.csv"));
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    void publish(Path temp, Path reportFile) throws IOException {
        Files.move(temp, reportFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }
}
