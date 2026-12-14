package ru.repairdesk.web;

import java.time.Instant;
import ru.repairdesk.domain.Priority;
import ru.repairdesk.domain.Status;

public record TicketDto(long id, String deviceName, String issueDescription, Priority priority,
                        Status status, Instant receivedAt, Instant dueAt, Long technicianId,
                        String resolution) {
}
