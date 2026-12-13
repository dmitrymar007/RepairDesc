package ru.repairdesk;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

import static org.junit.jupiter.api.Assertions.*;

class SlaConfigurationTest {
    @ParameterizedTest
    @ValueSource(strings = {"48h", "49h", "0h", "-1h"})
    void invalidSlaPreventsStartup(String urgent) {
        var failure = assertThrows(RuntimeException.class, () -> {
            try (var context = new SpringApplicationBuilder(RepairDeskApplication.class)
                    .web(WebApplicationType.NONE)
                    .run("--repair.sla.urgent=" + urgent,
                            "--logging.level.root=OFF", "--spring.main.banner-mode=off")) {
                fail("Application started with invalid SLA");
            }
        });
        Throwable cause = failure;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        assertInstanceOf(IllegalArgumentException.class, cause);
        assertTrue(cause.getMessage().contains("SLA durations"));
    }
}
