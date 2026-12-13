package ru.repairdesk.web;

import org.springframework.stereotype.Component;
import ru.repairdesk.domain.Ticket;

@Component
public class TicketMapper {
    public TicketDto toDto(Ticket ticket) {
        return new TicketDto(ticket.id(), ticket.deviceName(), ticket.issueDescription(),
                ticket.priority(), ticket.status(), ticket.receivedAt(), ticket.dueAt(),
                ticket.technicianId(), ticket.resolution());
    }
}
