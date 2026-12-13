package ru.repairdesk.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import ru.repairdesk.application.TicketService;
import ru.repairdesk.infrastructure.memory.InMemoryTicketRepository;

import java.time.Clock;
import java.time.Duration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(TicketController.class)
@Import({TicketMapper.class, TicketControllerTest.ServiceSetup.class})
class TicketControllerTest {
    @Autowired
    private MockMvc mvc;

    @Test
    void createsTicketWithLocationAndAssignsTechnician() throws Exception {
        String location = createTicket();
        mvc.perform(get(location))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RECEIVED"))
                .andExpect(jsonPath("$.dueAt").isString());

        mvc.perform(patch(location + "/status").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"IN_PROGRESS","technicianId":1}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.technicianId").value(1));
    }

    @Test
    void invalidRequestsReturnProblemDetails() throws Exception {
        for (String body : new String[]{
                "{",
                "{}",
                """
                {"deviceName":" ","issueDescription":"No sound"}
                """,
                """
                {"deviceName":"Headphones","issueDescription":"No sound","priority":"HIGH"}
                """,
                """
                {"deviceName":"Headphones","issueDescription":"No sound","priority":0}
                """
        }) {
            mvc.perform(post("/tickets").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
        mvc.perform(get("/tickets").param("status", "UNKNOWN"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mvc.perform(patch("/tickets/999/status").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"IN_PROGRESS"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void unknownTicketAndTechnicianReturn404() throws Exception {
        mvc.perform(get("/tickets/999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TICKET_NOT_FOUND"));
        mvc.perform(patch(createTicket() + "/status").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"IN_PROGRESS","technicianId":99}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TECHNICIAN_NOT_FOUND"));
    }

    @Test
    void forbiddenTransitionReturns409() throws Exception {
        mvc.perform(patch(createTicket() + "/status").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"ISSUED"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
    }

    private String createTicket() throws Exception {
        return mvc.perform(post("/tickets").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"deviceName":"Headphones","issueDescription":"No sound"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.priority").value("NORMAL"))
                .andReturn().getResponse().getHeader("Location");
    }

    @TestConfiguration
    static class ServiceSetup {
        @Bean
        TicketService ticketService() {
            return new TicketService(new InMemoryTicketRepository(), id -> id == 1,
                    Clock.systemUTC(), Duration.ofHours(48), Duration.ofHours(8));
        }
    }
}
