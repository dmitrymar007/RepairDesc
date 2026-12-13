package ru.repairdesk.web;

import ru.repairdesk.domain.Priority;
import ru.repairdesk.domain.TicketStatus;

import java.time.Instant;

public record TicketDto(long id, String deviceName, String issueDescription,
                        Priority priority, TicketStatus status,
                        Instant receivedAt, Instant dueAt,
                        Long technicianId, String resolution) {
}
