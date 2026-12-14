package ru.repairdesk.application;

import org.junit.jupiter.api.Test;
import ru.repairdesk.domain.ErrorCode;
import ru.repairdesk.domain.Priority;
import ru.repairdesk.domain.RepairException;
import ru.repairdesk.domain.Status;
import ru.repairdesk.domain.Ticket;
import ru.repairdesk.storage.InMemoryTicketRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TicketServiceTest {
    private static final Instant START = Instant.parse("2026-01-01T10:00:00Z");
    private final TicketRepository repository = new InMemoryTicketRepository();
    private final TicketService service = serviceAt(START);

    private TicketService serviceAt(Instant now) {
        return new TicketService(repository, id -> id == 1,
                Clock.fixed(now, ZoneOffset.UTC), Duration.ofHours(48), Duration.ofHours(8));
    }

    @Test
    void storesBothDeadlinesAndDefaultsToNormal() {
        Ticket normal = service.create("Camera", "Broken lens", null);
        Ticket urgent = service.create("Phone", "Broken port", Priority.URGENT);
        assertEquals(Priority.NORMAL, normal.priority());
        assertEquals(START, normal.receivedAt());
        assertEquals(START.plus(Duration.ofHours(48)), service.get(normal.id()).dueAt());
        assertEquals(START.plus(Duration.ofHours(8)), service.get(urgent.id()).dueAt());
    }

    @Test
    void overdueStartsStrictlyAfterDeadlineAndEndsWhenReady() {
        Ticket ticket = service.create("Phone", "Broken port", Priority.URGENT);
        TicketService afterDeadline = serviceAt(ticket.dueAt().plusNanos(1));
        assertEquals(0, serviceAt(ticket.dueAt()).workload().overdueCount());
        assertEquals(1, afterDeadline.workload().overdueCount());
        service.changeStatus(ticket.id(), Status.IN_PROGRESS, 1L, null);
        assertEquals(1, afterDeadline.workload().overdueCount());
        service.changeStatus(ticket.id(), Status.READY, null, "Replaced port");
        assertEquals(0, afterDeadline.workload().overdueCount());
        service.changeStatus(ticket.id(), Status.ISSUED, null, null);
        assertEquals(0, afterDeadline.workload().overdueCount());
    }

    @Test
    void issuedTicketRetainsWorkTechnicianAndDeadline() {
        Ticket ticket = service.create("Phone", "Broken port", null);
        assertEquals(Status.RECEIVED, ticket.status());
        assertNull(ticket.technicianId());
        assertNull(ticket.resolution());
        Ticket assigned = service.changeStatus(ticket.id(), Status.IN_PROGRESS, 1L, null);
        assertEquals(1L, assigned.technicianId());
        Ticket ready = service.changeStatus(ticket.id(), Status.READY, null, "Replaced port");
        assertEquals(Status.READY, ready.status());
        service.changeStatus(ticket.id(), Status.ISSUED, null, null);
        Ticket issued = service.get(ticket.id());
        assertEquals(Status.ISSUED, issued.status());
        assertEquals(1L, issued.technicianId());
        assertEquals("Replaced port", issued.resolution());
        assertEquals(ticket.dueAt(), issued.dueAt());
    }

    @Test
    void checksRequestThenTicketThenTransitionThenTechnician() {
        long id = service.create("Radio", "Silent", null).id();
        assertCode(ErrorCode.INVALID_REQUEST, () -> service.changeStatus(999, Status.READY, null, " "));
        assertCode(ErrorCode.INVALID_REQUEST, () -> service.changeStatus(999, Status.IN_PROGRESS, null, null));
        assertCode(ErrorCode.TICKET_NOT_FOUND, () -> service.changeStatus(999, Status.IN_PROGRESS, 77L, null));
        assertCode(ErrorCode.INVALID_TRANSITION, () -> service.changeStatus(id, Status.ISSUED, null, null));
        assertCode(ErrorCode.TECHNICIAN_NOT_FOUND, () -> service.changeStatus(id, Status.IN_PROGRESS, 77L, null));
        service.changeStatus(id, Status.IN_PROGRESS, 1L, null);
        assertCode(ErrorCode.INVALID_TRANSITION, () -> service.changeStatus(id, Status.IN_PROGRESS, 77L, null));
        assertCode(ErrorCode.INVALID_TRANSITION, () -> service.changeStatus(id, Status.RECEIVED, null, null));
    }

    @Test
    void rejectsBlankDeviceAndMissingDescription() {
        assertCode(ErrorCode.INVALID_REQUEST, () -> service.create(" ", "Shuts down", null));
        assertCode(ErrorCode.INVALID_REQUEST, () -> service.create("Laptop", null, null));
        assertTrue(service.list(null, null).isEmpty());
    }

    @Test
    void combinesFiltersSortsQueueAndReportsEmptyStatuses() {
        Ticket normal = service.create("Radio", "Silent", null);
        Ticket urgent = service.create("Phone", "Broken port", Priority.URGENT);
        Ticket sameTime = service.create("Laptop", "No power", Priority.URGENT);
        Ticket earlier = serviceAt(START.minusSeconds(1)).create("TV", "No image", Priority.URGENT);
        Ticket assigned = service.changeStatus(urgent.id(), Status.IN_PROGRESS, 1L, null);
        assertEquals(List.of(earlier, assigned, sameTime, normal), service.list(null, null));
        assertEquals(List.of(earlier, sameTime), service.list(Status.RECEIVED, Priority.URGENT));
        assertEquals(Map.of(Status.RECEIVED, 3L, Status.IN_PROGRESS, 1L,
                Status.READY, 0L, Status.ISSUED, 0L), service.workload().byStatus());
    }

    private static void assertCode(ErrorCode expected, Runnable operation) {
        RepairException error = assertThrows(RepairException.class, operation::run);
        assertEquals(expected, error.code());
    }
}
