package ru.repairdesk.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties("repair.sla")
public record SlaProperties(Duration normal, Duration urgent) {
    public SlaProperties {
        if (normal == null || urgent == null || !normal.isPositive() || !urgent.isPositive()) {
            throw new IllegalArgumentException("repair.sla.normal and repair.sla.urgent must both be positive");
        }
        if (urgent.compareTo(normal) >= 0) {
            throw new IllegalArgumentException("repair.sla.urgent must be shorter than repair.sla.normal");
        }
    }
}
