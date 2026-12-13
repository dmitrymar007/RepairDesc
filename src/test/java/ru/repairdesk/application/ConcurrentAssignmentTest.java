package ru.repairdesk.application;

import org.junit.jupiter.api.Test;
import ru.repairdesk.domain.RepairException;
import ru.repairdesk.domain.TicketStatus;
import ru.repairdesk.infrastructure.memory.InMemoryTicketRepository;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class ConcurrentAssignmentTest {
    @Test
    void exactlyOneTechnicianWins() throws Exception {
        var service = new TicketService(new InMemoryTicketRepository(), id -> id == 1 || id == 2,
                Clock.systemUTC(), Duration.ofHours(48), Duration.ofHours(8));

        try (var executor = Executors.newFixedThreadPool(2)) {
            for (int i = 0; i < 20; i++) {
                long id = service.create("Laptop", "No power", null).id();
                CountDownLatch ready = new CountDownLatch(2);
                CountDownLatch start = new CountDownLatch(1);
                var first = executor.submit(() -> assign(service, id, 1, ready, start));
                var second = executor.submit(() -> assign(service, id, 2, ready, start));
                assertTrue(ready.await(5, TimeUnit.SECONDS));
                start.countDown();
                Long firstWinner = first.get(5, TimeUnit.SECONDS);
                Long secondWinner = second.get(5, TimeUnit.SECONDS);

                assertTrue((firstWinner != null) ^ (secondWinner != null));
                assertEquals(TicketStatus.IN_PROGRESS, service.get(id).status());
                assertEquals(firstWinner != null ? firstWinner : secondWinner, service.get(id).technicianId());
            }
        }
    }

    private Long assign(TicketService service, long ticketId, long technicianId,
                        CountDownLatch ready, CountDownLatch start) throws InterruptedException {
        ready.countDown();
        if (!start.await(5, TimeUnit.SECONDS)) {
            throw new AssertionError("Assignment did not start");
        }
        try {
            return service.changeStatus(ticketId, TicketStatus.IN_PROGRESS, technicianId, null).technicianId();
        } catch (RepairException e) {
            assertEquals(RepairException.Code.INVALID_TRANSITION, e.getCode());
            return null;
        }
    }
}
