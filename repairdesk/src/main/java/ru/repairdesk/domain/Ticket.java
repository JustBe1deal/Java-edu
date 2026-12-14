package ru.repairdesk.domain;

import java.time.Instant;

public record Ticket(
        long id,
        String deviceName,
        String issueDescription,
        Priority priority,
        Status status,
        Instant receivedAt,
        Instant dueAt,
        Long technicianId,
        String resolution
) {
    public boolean isOverdue(Instant now) {
        boolean awaitingRepair = status == Status.RECEIVED || status == Status.IN_PROGRESS;
        return awaitingRepair && now.isAfter(dueAt);
    }

    public void requireTransitionTo(Status target) {
        boolean allowed = switch (status) {
            case RECEIVED -> target == Status.IN_PROGRESS;
            case IN_PROGRESS -> target == Status.READY;
            case READY -> target == Status.ISSUED;
            case ISSUED -> false;
        };
        if (!allowed) {
            throw new RepairException(ErrorCode.INVALID_TRANSITION,
                    "Cannot change status from " + status + " to " + target);
        }
    }
}
