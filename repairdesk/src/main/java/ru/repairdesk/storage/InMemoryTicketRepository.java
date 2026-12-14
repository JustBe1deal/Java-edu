package ru.repairdesk.storage;

import org.springframework.stereotype.Repository;
import ru.repairdesk.application.TicketRepository;
import ru.repairdesk.domain.Ticket;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.LongFunction;
import java.util.function.UnaryOperator;

@Repository
public class InMemoryTicketRepository implements TicketRepository {
    private final Map<Long, Ticket> tickets = new HashMap<>();
    private long nextId = 1;

    @Override
    public synchronized Ticket insert(LongFunction<Ticket> ticketWithId) {
        Ticket ticket = ticketWithId.apply(nextId++);
        tickets.put(ticket.id(), ticket);
        return ticket;
    }

    @Override
    public synchronized Optional<Ticket> find(long id) {
        return Optional.ofNullable(tickets.get(id));
    }

    @Override
    public synchronized List<Ticket> findAll() {
        return List.copyOf(tickets.values());
    }

    @Override
    public synchronized Optional<Ticket> update(long id, UnaryOperator<Ticket> change) {
        Ticket updated = tickets.computeIfPresent(id, (key, current) -> change.apply(current));
        return Optional.ofNullable(updated);
    }
}
