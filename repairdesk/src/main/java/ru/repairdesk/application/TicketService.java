package ru.repairdesk.application;

import ru.repairdesk.domain.ErrorCode;
import ru.repairdesk.domain.Priority;
import ru.repairdesk.domain.RepairException;
import ru.repairdesk.domain.Status;
import ru.repairdesk.domain.Ticket;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public class TicketService {
    private static final Comparator<Ticket> QUEUE_ORDER = Comparator
            .comparing((Ticket ticket) -> ticket.priority() != Priority.URGENT)
            .thenComparing(Ticket::receivedAt)
            .thenComparingLong(Ticket::id);

    private final TicketRepository tickets;
    private final TechnicianRepository technicians;
    private final Clock clock;
    private final Duration normal;
    private final Duration urgent;

    public TicketService(TicketRepository tickets, TechnicianRepository technicians,
                         Clock clock, Duration normal, Duration urgent) {
        this.tickets = tickets;
        this.technicians = technicians;
        this.clock = clock;
        this.normal = normal;
        this.urgent = urgent;
    }

    public Ticket create(String deviceName, String issueDescription, Priority priority) {
        requireText(deviceName, "deviceName");
        requireText(issueDescription, "issueDescription");
        Priority assignedPriority = priority == null ? Priority.NORMAL : priority;
        Instant receivedAt = clock.instant();
        Duration repairTime = assignedPriority == Priority.URGENT ? urgent : normal;
        Instant dueAt = receivedAt.plus(repairTime);
        return tickets.insert(id -> new Ticket(id, deviceName, issueDescription, assignedPriority,
                Status.RECEIVED, receivedAt, dueAt, null, null));
    }

    public Ticket get(long id) {
        return tickets.find(id).orElseThrow(() -> ticketNotFound(id));
    }

    public Ticket changeStatus(long id, Status status, Long technicianId, String resolution) {
        if (status == null) {
            throw new RepairException(ErrorCode.INVALID_REQUEST, "status is required");
        }
        if (status == Status.IN_PROGRESS && technicianId == null) {
            throw new RepairException(ErrorCode.INVALID_REQUEST, "technicianId is required");
        }
        if (status == Status.READY) {
            requireText(resolution, "resolution");
        }
        return tickets.update(id, current -> {
            current.requireTransitionTo(status);
            Long assignedTechnician = current.technicianId();
            String completedWork = current.resolution();
            if (status == Status.IN_PROGRESS) {
                if (!technicians.exists(technicianId)) {
                    throw new RepairException(ErrorCode.TECHNICIAN_NOT_FOUND,
                            "Technician " + technicianId + " was not found");
                }
                assignedTechnician = technicianId;
            }
            if (status == Status.READY) {
                completedWork = resolution;
            }
            return new Ticket(id, current.deviceName(), current.issueDescription(), current.priority(),
                    status, current.receivedAt(), current.dueAt(), assignedTechnician, completedWork);
        }).orElseThrow(() -> ticketNotFound(id));
    }

    public List<Ticket> list(Status status, Priority priority) {
        return tickets.findAll().stream()
                .filter(ticket -> status == null || ticket.status() == status)
                .filter(ticket -> priority == null || ticket.priority() == priority)
                .sorted(QUEUE_ORDER)
                .toList();
    }

    public WorkloadReport workload() {
        List<Ticket> snapshot = tickets.findAll();
        Instant now = clock.instant();
        Map<Status, Long> byStatus = snapshot.stream().collect(Collectors.groupingBy(
                Ticket::status, () -> new EnumMap<>(Status.class), Collectors.counting()));
        for (Status status : Status.values()) {
            byStatus.putIfAbsent(status, 0L);
        }
        long overdue = snapshot.stream().filter(ticket -> ticket.isOverdue(now)).count();
        return new WorkloadReport(byStatus, overdue);
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new RepairException(ErrorCode.INVALID_REQUEST, field + " is required");
        }
    }

    private static RepairException ticketNotFound(long id) {
        return new RepairException(ErrorCode.TICKET_NOT_FOUND, "Ticket " + id + " was not found");
    }
}
