package ru.repairdesk;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import ru.repairdesk.web.TicketDto;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "repair.sla.urgent=4h",
        "repair.export.directory=target/test-reports",
        "server.tomcat.accesslog.directory=${user.dir}/target/test-logs"
})
class RepairDeskApplicationTests {
    @LocalServerPort
    int port;

    @Autowired
    JsonMapper json;

    @Test
    void realHttpRequestsUseOverriddenSlaAndReachStorage() throws Exception {
        try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
            var urgent = create(client, "URGENT");
            var normal = create(client, "NORMAL");
            assertEquals(Duration.ofHours(4), Duration.between(urgent.receivedAt(), urgent.dueAt()));
            assertEquals(Duration.ofHours(48), Duration.between(normal.receivedAt(), normal.dueAt()));

            var found = send(client, "/tickets/" + urgent.id(), "GET", "");
            assertEquals(200, found.statusCode());
            assertEquals(urgent, json.readValue(found.body(), TicketDto.class));

            var invalid = send(client, "/tickets", "POST",
                    """
                    {"deviceName":123,"issueDescription":"No sound"}
                    """);
            assertEquals(400, invalid.statusCode());
            assertEquals("INVALID_REQUEST", json.readTree(invalid.body()).get("code").asString());

            var report = send(client, "/reports/workload", "GET", "");
            assertEquals(200, report.statusCode());
            var counts = json.readTree(report.body()).get("byStatus");
            assertEquals(3, counts.get("RECEIVED").asInt());
            assertEquals(1, counts.get("IN_PROGRESS").asInt());
            assertEquals(1, counts.get("READY").asInt());
            assertEquals(0, counts.get("ISSUED").asInt());

            assertEquals(204, send(client, "/reports/workload/export", "POST", "").statusCode());
            assertTrue(Files.readString(Path.of("target/test-reports/workload.csv"))
                    .contains("byStatus,RECEIVED,3"));
        }
    }

    private TicketDto create(HttpClient client, String priority) throws Exception {
        var response = send(client, "/tickets", "POST", """
                {"deviceName":"Tablet","issueDescription":"No power","priority":"%s"}
                """.formatted(priority));
        assertEquals(201, response.statusCode());
        TicketDto ticket = json.readValue(response.body(), TicketDto.class);
        assertEquals("/tickets/" + ticket.id(), response.headers().firstValue("Location").orElseThrow());
        return ticket;
    }

    private HttpResponse<String> send(HttpClient client, String path, String method, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(body))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
