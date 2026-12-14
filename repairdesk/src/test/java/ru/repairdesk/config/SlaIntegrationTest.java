package ru.repairdesk.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.web.client.RestClient;
import ru.repairdesk.web.TicketDto;

import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "repair.sla.urgent=4h")
class SlaIntegrationTest {
    @LocalServerPort
    private int port;

    @Test
    void newTicketsUseOverriddenUrgentAndYamlNormalDurations() {
        RestClient client = RestClient.create("http://localhost:" + port);
        checkDeadline(client, "URGENT", Duration.ofHours(4));
        checkDeadline(client, "NORMAL", Duration.ofHours(48));
    }

    private void checkDeadline(RestClient client, String priority, Duration expected) {
        var response = client.post().uri("/tickets")
                .body(Map.of("deviceName", "Camera", "issueDescription", "No image", "priority", priority))
                .retrieve().toEntity(TicketDto.class);
        assertEquals(201, response.getStatusCode().value());
        TicketDto ticket = response.getBody();
        assertNotNull(ticket);
        assertEquals(expected, Duration.between(ticket.receivedAt(), ticket.dueAt()));
        assertEquals(ticket, client.get().uri("/tickets/{id}", ticket.id()).retrieve().body(TicketDto.class));
    }
}
