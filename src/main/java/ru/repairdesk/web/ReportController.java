package ru.repairdesk.web;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ru.repairdesk.application.TicketService;
import ru.repairdesk.application.WorkloadReport;
import ru.repairdesk.infrastructure.files.WorkloadCsvExporter;

import java.io.IOException;

@RestController
@RequestMapping("/reports/workload")
public class ReportController {
    private final TicketService service;
    private final WorkloadCsvExporter exporter;

    public ReportController(TicketService service, WorkloadCsvExporter exporter) {
        this.service = service;
        this.exporter = exporter;
    }

    @GetMapping
    public WorkloadReport workload() {
        return service.workload();
    }

    @PostMapping("/export")
    public ResponseEntity<Void> export() throws IOException {
        exporter.export(service.workload());
        return ResponseEntity.noContent().build();
    }
}
