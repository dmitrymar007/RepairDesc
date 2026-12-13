package ru.repairdesk.domain;

import java.time.Instant;

public record Ticket(long id, String deviceName, String issueDescription,
                     Priority priority, TicketStatus status,
                     Instant receivedAt, Instant dueAt,
                     Long technicianId, String resolution) {

    public void checkTransition(TicketStatus target) {
        boolean allowed = switch (status) {
            case RECEIVED -> target == TicketStatus.IN_PROGRESS;
            case IN_PROGRESS -> target == TicketStatus.READY;
            case READY -> target == TicketStatus.ISSUED;
            case ISSUED -> false;
        };
        if (!allowed) {
            throw new RepairException(RepairException.Code.INVALID_TRANSITION,
                    "Cannot change status from " + status + " to " + target);
        }
    }

    public boolean isOverdue(Instant now) {
        return (status == TicketStatus.RECEIVED || status == TicketStatus.IN_PROGRESS)
                && now.isAfter(dueAt);
    }

    public Ticket changeStatus(TicketStatus target, Long technicianId, String resolution) {
        return new Ticket(id, deviceName, issueDescription, priority, target, receivedAt, dueAt,
                target == TicketStatus.IN_PROGRESS ? technicianId : this.technicianId,
                target == TicketStatus.READY ? resolution : this.resolution);
    }
}
