package ru.repairdesk.infrastructure.files;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.repairdesk.application.WorkloadReport;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;
import static ru.repairdesk.domain.TicketStatus.*;

class WorkloadCsvExporterTest {
    @TempDir
    Path directory;

    @Test
    void exportsUtf8ReportAndUpdatesIt() throws IOException {
        var exporter = new WorkloadCsvExporter(directory);
        Path file = directory.resolve("workload.csv");
        exporter.export(report(1));
        assertEquals("""
                metric,status,count
                byStatus,RECEIVED,1
                byStatus,IN_PROGRESS,0
                byStatus,READY,0
                byStatus,ISSUED,0
                overdueCount,,1
                """, Files.readString(file, UTF_8));
        exporter.export(report(2));
        assertTrue(Files.readString(file, UTF_8).contains("byStatus,RECEIVED,2"));
    }

    @Test
    void failedAtomicMovePreservesPreviousReport() throws IOException {
        new WorkloadCsvExporter(directory).export(report(1));
        Path file = directory.resolve("workload.csv");
        byte[] previous = Files.readAllBytes(file);

        var failing = new WorkloadCsvExporter(directory) {
            @Override
            void publish(Path temp, Path destination) throws IOException {
                throw new AtomicMoveNotSupportedException(temp.toString(), destination.toString(),
                        "Atomic move is not supported");
            }
        };
        assertThrows(AtomicMoveNotSupportedException.class, () -> failing.export(report(2)));
        assertArrayEquals(previous, Files.readAllBytes(file));
        try (var files = Files.list(directory)) {
            assertEquals(1, files.count());
        }
    }

    private WorkloadReport report(long received) {
        return new WorkloadReport(Map.of(RECEIVED, received, IN_PROGRESS, 0L, READY, 0L, ISSUED, 0L), received);
    }
}
