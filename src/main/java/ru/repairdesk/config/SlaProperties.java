package ru.repairdesk.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import java.time.Duration;

@ConfigurationProperties("repair.sla")
public record SlaProperties(Duration normal, Duration urgent) {
    public SlaProperties {
        if (normal == null || urgent == null || !normal.isPositive() || !urgent.isPositive()
                || urgent.compareTo(normal) >= 0) {
            throw new IllegalArgumentException("SLA durations must be positive and urgent must be shorter than normal");
        }
    }
}
