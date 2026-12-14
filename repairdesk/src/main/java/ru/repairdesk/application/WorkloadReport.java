package ru.repairdesk.application;

import ru.repairdesk.domain.Status;

import java.util.Map;

public record WorkloadReport(Map<Status, Long> byStatus, long overdueCount) {
    public WorkloadReport {
        byStatus = Map.copyOf(byStatus);
    }
}
