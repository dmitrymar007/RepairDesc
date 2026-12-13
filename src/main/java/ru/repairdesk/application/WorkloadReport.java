package ru.repairdesk.application;

import ru.repairdesk.domain.TicketStatus;

import java.util.Map;

public record WorkloadReport(Map<TicketStatus, Long> byStatus, long overdueCount) {
}
