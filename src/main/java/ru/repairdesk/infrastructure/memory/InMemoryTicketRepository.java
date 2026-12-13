package ru.repairdesk.infrastructure.memory;

import org.springframework.stereotype.Repository;
import ru.repairdesk.application.TicketRepository;
import ru.repairdesk.domain.RepairException;
import ru.repairdesk.domain.Ticket;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;

@Repository
public class InMemoryTicketRepository implements TicketRepository {
    private final Map<Long, Ticket> tickets = new HashMap<>();
    private long lastId;

    @Override
    public synchronized long nextId() {
        return ++lastId;
    }

    @Override
    public synchronized void save(Ticket ticket) {
        tickets.put(ticket.id(), ticket);
    }

    @Override
    public synchronized Optional<Ticket> findById(long id) {
        return Optional.ofNullable(tickets.get(id));
    }

    @Override
    public synchronized List<Ticket> findAll() {
        return new ArrayList<>(tickets.values());
    }

    @Override
    public synchronized Ticket update(long id, UnaryOperator<Ticket> change) {
        Ticket ticket = tickets.get(id);
        if (ticket == null) {
            throw new RepairException(RepairException.Code.TICKET_NOT_FOUND, "Ticket not found: " + id);
        }
        Ticket updated = change.apply(ticket);
        tickets.put(id, updated);
        return updated;
    }
}
