package ru.repairdesk.application;

import ru.repairdesk.domain.Ticket;

import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;

public interface TicketRepository {
    long nextId();
    void save(Ticket ticket);
    Optional<Ticket> findById(long id);
    List<Ticket> findAll();

    // Reading, checking and saving must be one atomic operation.
    Ticket update(long id, UnaryOperator<Ticket> change);
}
