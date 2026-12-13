package ru.repairdesk.application;

import ru.repairdesk.domain.Priority;
import ru.repairdesk.domain.RepairException;
import ru.repairdesk.domain.Ticket;
import ru.repairdesk.domain.TicketStatus;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static ru.repairdesk.domain.RepairException.Code.*;

public class TicketService {
    private final TicketRepository tickets;
    private final TechnicianRepository technicians;
    private final Clock clock;
    private final Duration normalSla;
    private final Duration urgentSla;

    public TicketService(TicketRepository tickets, TechnicianRepository technicians,
                         Clock clock, Duration normalSla, Duration urgentSla) {
        this.tickets = tickets;
        this.technicians = technicians;
        this.clock = clock;
        this.normalSla = normalSla;
        this.urgentSla = urgentSla;
    }

    public Ticket create(String deviceName, String issueDescription, Priority priority) {
        requireText(deviceName, "deviceName");
        requireText(issueDescription, "issueDescription");
        if (priority == null) {
            priority = Priority.NORMAL;
        }

        Instant receivedAt = clock.instant();
        Duration duration = priority == Priority.URGENT ? urgentSla : normalSla;
        Ticket ticket = new Ticket(tickets.nextId(), deviceName, issueDescription,
                priority, TicketStatus.RECEIVED, receivedAt, receivedAt.plus(duration), null, null);
        tickets.save(ticket);
        return ticket;
    }

    public Ticket get(long id) {
        return tickets.findById(id).orElseThrow(() ->
                new RepairException(TICKET_NOT_FOUND, "Ticket not found: " + id));
    }

    public List<Ticket> find(TicketStatus status, Priority priority) {
        return tickets.findAll().stream()
                .filter(t -> status == null || t.status() == status)
                .filter(t -> priority == null || t.priority() == priority)
                .sorted(Comparator.comparingInt((Ticket t) -> t.priority() == Priority.URGENT ? 0 : 1)
                        .thenComparing(Ticket::receivedAt)
                        .thenComparingLong(Ticket::id))
                .toList();
    }

    public Ticket changeStatus(long id, TicketStatus target, Long technicianId, String resolution) {
        // Validate request before looking up the ticket.
        if (target == null) {
            throw new RepairException(INVALID_REQUEST, "status is required");
        }
        if (target == TicketStatus.IN_PROGRESS && technicianId == null) {
            throw new RepairException(INVALID_REQUEST, "technicianId is required");
        }
        if (target == TicketStatus.READY) {
            requireText(resolution, "resolution");
        }

        return tickets.update(id, ticket -> {
            ticket.checkTransition(target);
            if (target == TicketStatus.IN_PROGRESS && !technicians.existsById(technicianId)) {
                throw new RepairException(TECHNICIAN_NOT_FOUND, "Technician not found: " + technicianId);
            }
            return ticket.changeStatus(target, technicianId, resolution);
        });
    }

    public WorkloadReport workload() {
        List<Ticket> snapshot = tickets.findAll();
        Instant now = clock.instant();
        Map<TicketStatus, Long> counts = snapshot.stream().collect(
                Collectors.groupingBy(Ticket::status,
                        () -> new EnumMap<>(TicketStatus.class), Collectors.counting()));
        for (TicketStatus status : TicketStatus.values()) {
            counts.putIfAbsent(status, 0L);
        }
        long overdueCount = snapshot.stream().filter(t -> t.isOverdue(now)).count();
        return new WorkloadReport(counts, overdueCount);
    }

    private void requireText(String text, String field) {
        if (text == null || text.isBlank()) {
            throw new RepairException(INVALID_REQUEST, field + " is required");
        }
    }
}
