package ru.repairdesk.application;

import ru.repairdesk.domain.Ticket;

import java.util.List;
import java.util.Optional;
import java.util.function.LongFunction;
import java.util.function.UnaryOperator;

public interface TicketRepository {
    Ticket insert(LongFunction<Ticket> ticketWithId);
    Optional<Ticket> find(long id);
    List<Ticket> findAll();

    /** Applies the change atomically against the latest ticket, if it exists. */
    Optional<Ticket> update(long id, UnaryOperator<Ticket> change);
}
