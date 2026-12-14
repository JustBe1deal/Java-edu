package ru.repairdesk.storage;

import org.junit.jupiter.api.Test;
import ru.repairdesk.application.TicketService;
import ru.repairdesk.domain.RepairException;
import ru.repairdesk.domain.Status;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static ru.repairdesk.domain.ErrorCode.INVALID_TRANSITION;

class ConcurrentAssignmentTest {
    @Test
    void exactlyOneAssignmentWinsAndItsTechnicianRemains() throws Exception {
        var service = new TicketService(new InMemoryTicketRepository(), new InMemoryTechnicianRepository(),
                Clock.systemUTC(), Duration.ofHours(48), Duration.ofHours(8));
        long id = service.create("Laptop", "Broken screen", null).id();
        var start = new CyclicBarrier(2);
        var workers = Executors.newFixedThreadPool(2);
        try {
            List<Future<Long>> attempts = List.of(1L, 2L).stream()
                    .map(technician -> workers.submit(() -> {
                        start.await(5, TimeUnit.SECONDS);
                        service.changeStatus(id, Status.IN_PROGRESS, technician, null);
                        return technician;
                    }))
                    .toList();

            int successes = 0;
            Long winner = null;
            for (Future<Long> attempt : attempts) {
                try {
                    winner = attempt.get(5, TimeUnit.SECONDS);
                    successes++;
                } catch (ExecutionException failed) {
                    var error = assertInstanceOf(RepairException.class, failed.getCause());
                    assertEquals(INVALID_TRANSITION, error.code());
                }
            }
            assertEquals(1, successes);
            assertEquals(winner, service.get(id).technicianId());
            assertEquals(Status.IN_PROGRESS, service.get(id).status());
        } finally {
            workers.shutdownNow();
        }
    }
}
