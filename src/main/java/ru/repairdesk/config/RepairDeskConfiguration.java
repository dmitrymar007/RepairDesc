package ru.repairdesk.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import ru.repairdesk.application.TechnicianRepository;
import ru.repairdesk.application.TicketRepository;
import ru.repairdesk.application.TicketService;
import ru.repairdesk.domain.Priority;
import ru.repairdesk.domain.Technician;
import ru.repairdesk.domain.TicketStatus;
import ru.repairdesk.infrastructure.files.WorkloadCsvExporter;
import ru.repairdesk.infrastructure.memory.InMemoryTechnicianRepository;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.type.LogicalType;

import java.nio.file.Path;
import java.time.Clock;

@Configuration
@EnableConfigurationProperties(SlaProperties.class)
public class RepairDeskConfiguration {
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    TicketService ticketService(TicketRepository tickets, TechnicianRepository technicians,
                                Clock clock, SlaProperties sla) {
        return new TicketService(tickets, technicians, clock, sla.normal(), sla.urgent());
    }

    @Bean
    WorkloadCsvExporter workloadCsvExporter(@Value("${repair.export.directory}") String directory) {
        return new WorkloadCsvExporter(Path.of(directory));
    }

    @Bean
    JsonMapperBuilderCustomizer strictTextFields() {
        return builder -> builder.withCoercionConfig(LogicalType.Textual, config -> config
                .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail));
    }

    @Bean
    @ConditionalOnProperty(name = "repair.demo.enabled", havingValue = "true")
    ApplicationRunner demoData(TicketService service, InMemoryTechnicianRepository technicians) {
        return args -> {
            technicians.save(new Technician(1, "Alex"));
            technicians.save(new Technician(2, "Maria"));
            service.create("Headphones", "No sound", Priority.NORMAL);
            var laptop = service.create("Laptop", "Battery does not charge", Priority.URGENT);
            service.changeStatus(laptop.id(), TicketStatus.IN_PROGRESS, 1L, null);
            var phone = service.create("Phone", "Cracked screen", Priority.NORMAL);
            service.changeStatus(phone.id(), TicketStatus.IN_PROGRESS, 2L, null);
            service.changeStatus(phone.id(), TicketStatus.READY, null, "Replaced screen");
        };
    }
}
