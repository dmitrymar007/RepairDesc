package ru.repairdesk.application;

import org.junit.jupiter.api.Test;
import ru.repairdesk.domain.Priority;
import ru.repairdesk.domain.RepairException;
import ru.repairdesk.domain.Ticket;
import ru.repairdesk.domain.TicketStatus;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.*;
import static ru.repairdesk.domain.Priority.*;
import static ru.repairdesk.domain.TicketStatus.*;
import static ru.repairdesk.domain.RepairException.Code.*;

class TicketServiceTest {
    private final Instant start = Instant.parse("2026-12-10T10:00:00Z");
    private final TicketRepository tickets = new FakeTickets();

    private TicketService serviceAt(Instant now) {
        return new TicketService(tickets, id -> id == 1 || id == 2,
                Clock.fixed(now, ZoneOffset.UTC), Duration.ofHours(48), Duration.ofHours(8));
    }

    @Test
    void calculatesBothDeadlinesAndDefaultPriority() {
        var service = serviceAt(start);
        Ticket normal = service.create("Phone", "Broken screen", null);
        Ticket urgent = service.create("Laptop", "No power", URGENT);

        assertEquals(NORMAL, normal.priority());
        assertEquals(start, normal.receivedAt());
        assertEquals(start.plus(Duration.ofHours(48)), normal.dueAt());
        assertEquals(start.plus(Duration.ofHours(8)), urgent.dueAt());
        assertEquals(RECEIVED, urgent.status());
    }

    @Test
    void overdueStartsStrictlyAfterDeadline() {
        Ticket ticket = serviceAt(start).create("Laptop", "No power", URGENT);
        assertEquals(0, serviceAt(ticket.dueAt()).workload().overdueCount());
        assertEquals(1, serviceAt(ticket.dueAt().plusNanos(1)).workload().overdueCount());

        var later = serviceAt(ticket.dueAt().plusSeconds(1));
        later.changeStatus(ticket.id(), IN_PROGRESS, 1L, null);
        assertEquals(1, later.workload().overdueCount());
        later.changeStatus(ticket.id(), READY, null, "Fixed");
        assertEquals(0, later.workload().overdueCount());
        later.changeStatus(ticket.id(), ISSUED, null, null);
        assertEquals(0, later.workload().overdueCount());
    }

    @Test
    void normalTicketIsNotOverdueAtItsDeadline() {
        Ticket ticket = serviceAt(start).create("Phone", "No sound", NORMAL);
        assertEquals(0, serviceAt(ticket.dueAt()).workload().overdueCount());
        assertEquals(1, serviceAt(ticket.dueAt().plusNanos(1)).workload().overdueCount());
    }

    @Test
    void fullLifecyclePreservesTicketHistory() {
        var service = serviceAt(start);
        Ticket original = service.create("Monitor", "No image", NORMAL);
        long id = original.id();

        assertEquals(IN_PROGRESS, service.changeStatus(id, IN_PROGRESS, 2L, null).status());
        assertEquals(READY, service.changeStatus(id, READY, null, "Replaced cable").status());
        service.changeStatus(id, ISSUED, null, null);

        Ticket issued = service.get(id);
        assertEquals(ISSUED, issued.status());
        assertEquals(2L, issued.technicianId());
        assertEquals("Replaced cable", issued.resolution());
        assertEquals(original.receivedAt(), issued.receivedAt());
        assertEquals(original.dueAt(), issued.dueAt());
        assertEquals(original.deviceName(), issued.deviceName());
        assertEquals(original.issueDescription(), issued.issueDescription());
    }

    @Test
    void rejectsForbiddenTransitionsAndValidatesInCorrectOrder() {
        var service = serviceAt(start);
        long id = service.create("Phone", "No sound", NORMAL).id();

        assertEquals(INVALID_REQUEST, failure(() -> service.changeStatus(999, READY, null, " ")));
        assertEquals(TICKET_NOT_FOUND, failure(() -> service.changeStatus(999, IN_PROGRESS, 999L, null)));
        assertEquals(INVALID_TRANSITION, failure(() -> service.changeStatus(id, ISSUED, null, null)));
        assertEquals(TECHNICIAN_NOT_FOUND, failure(() -> service.changeStatus(id, IN_PROGRESS, 999L, null)));
        assertEquals(RECEIVED, service.get(id).status());

        service.changeStatus(id, IN_PROGRESS, 1L, null);
        assertEquals(INVALID_TRANSITION, failure(() -> service.changeStatus(id, IN_PROGRESS, 999L, null)));
        assertEquals(INVALID_TRANSITION, failure(() -> service.changeStatus(id, RECEIVED, null, null)));
        assertEquals(1L, service.get(id).technicianId());
    }

    @Test
    void combinesFiltersAndSortsByPriorityTimeAndId() {
        var service = serviceAt(start);
        Ticket normal = service.create("Phone", "Broken screen", NORMAL);
        Ticket urgent1 = service.create("PC", "No power", URGENT);
        Ticket urgent2 = service.create("TV", "No picture", URGENT);
        Ticket earlier = serviceAt(start.minusSeconds(1)).create("Tablet", "No sound", URGENT);

        assertEquals(List.of(earlier, urgent1, urgent2, normal), service.find(null, null));
        service.changeStatus(urgent2.id(), IN_PROGRESS, 1L, null);
        assertEquals(List.of(earlier, urgent1), service.find(RECEIVED, URGENT));
        assertEquals(List.of(normal), service.find(RECEIVED, NORMAL));
    }

    @Test
    void reportIncludesAllStatusesEvenWhenEmpty() {
        var service = serviceAt(start);
        assertEquals(Map.of(RECEIVED, 0L, IN_PROGRESS, 0L, READY, 0L, ISSUED, 0L),
                service.workload().byStatus());
        service.create("Mouse", "Broken button", NORMAL);
        assertEquals(Map.of(RECEIVED, 1L, IN_PROGRESS, 0L, READY, 0L, ISSUED, 0L),
                service.workload().byStatus());
    }

    private RepairException.Code failure(org.junit.jupiter.api.function.Executable action) {
        return assertThrows(RepairException.class, action).getCode();
    }

    // A test substitute for the repository, independent of Spring.
    private static class FakeTickets implements TicketRepository {
        private final Map<Long, Ticket> values = new HashMap<>();
        private long lastId;

        public long nextId() { return ++lastId; }
        public void save(Ticket ticket) { values.put(ticket.id(), ticket); }
        public Optional<Ticket> findById(long id) { return Optional.ofNullable(values.get(id)); }
        public List<Ticket> findAll() { return new ArrayList<>(values.values()); }
        public Ticket update(long id, UnaryOperator<Ticket> change) {
            Ticket ticket = findById(id).orElseThrow(() ->
                    new RepairException(TICKET_NOT_FOUND, "Ticket not found"));
            Ticket result = change.apply(ticket);
            save(result);
            return result;
        }
    }
}
