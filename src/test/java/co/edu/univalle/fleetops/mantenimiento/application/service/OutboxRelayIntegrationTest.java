package co.edu.univalle.fleetops.mantenimiento.application.service;

import co.edu.univalle.fleetops.mantenimiento.AbstractIntegrationTest;
import co.edu.univalle.fleetops.mantenimiento.domain.model.OutboxMessage;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.OutboxStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.PublishPendingOutboxUseCase;
import co.edu.univalle.fleetops.mantenimiento.domain.port.out.OutboxRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.time.Month;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Relay behaviour against PostgreSQL. SNS is disabled in the test profile, so the publisher is the
 * no-op adapter, which rejects every event: that is exactly the "SNS is down" case.
 */
class OutboxRelayIntegrationTest extends AbstractIntegrationTest {

    private static final LocalDateTime FIXED_TIME = LocalDateTime.of(2026, Month.NOVEMBER, 18, 10, 0);

    @Autowired
    private PublishPendingOutboxUseCase relay;
    @Autowired
    private OutboxRepositoryPort outboxRepository;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void cleanOutbox() {
        jdbc.execute("TRUNCATE TABLE outbox_message");
    }

    private UUID givenPendingMessage() {
        UUID id = UUID.randomUUID();
        outboxRepository.save(OutboxMessage.builder()
                .id(id)
                .eventType("maintenance_completed_event")
                .destination("mantenimiento.finalizado")
                .routingKey("mantenimiento.finalizado")
                .payload("{\"event_id\":\"" + id + "\"}")
                .messageGroupId("vehicle-1")
                .deduplicationId(id.toString())
                .status(OutboxStatus.PENDING)
                .retryCount(0)
                .createdAt(FIXED_TIME)
                .build());
        return id;
    }

    private Map<String, Object> row(UUID id) {
        return jdbc.queryForMap("SELECT status, attempts, last_error, next_attempt_at, sent_at "
                + "FROM outbox_message WHERE id = ?", id);
    }

    private void makeDueNow(UUID id) {
        jdbc.update("UPDATE outbox_message SET next_attempt_at = now() - interval '1 minute' WHERE id = ?", id);
    }

    @Test
    @DisplayName("Si no se puede publicar, el mensaje sigue PENDING con backoff y no se marca SENT")
    void shouldKeepMessagePendingWithBackoffWhenPublishingFails() {
        UUID id = givenPendingMessage();

        relay.publishPendingMessages();

        Map<String, Object> row = row(id);
        assertThat(row)
                .containsEntry("status", "PENDING")
                .containsEntry("attempts", 1);
        assertThat((String) row.get("last_error")).contains("deshabilitado");
        assertThat(row.get("sent_at")).isNull();
        assertThat(jdbc.queryForObject("SELECT next_attempt_at > now() FROM outbox_message WHERE id = ?",
                Boolean.class, id)).isTrue();
    }

    @Test
    @DisplayName("Un mensaje en backoff no se reintenta antes de tiempo")
    void shouldNotRetryBeforeNextAttempt() {
        UUID id = givenPendingMessage();
        relay.publishPendingMessages();

        relay.publishPendingMessages();

        assertThat(row(id)).containsEntry("attempts", 1);
    }

    @Test
    @DisplayName("Después del máximo de intentos el mensaje queda FAILED")
    void shouldMarkFailedAfterMaxAttempts() {
        UUID id = givenPendingMessage();

        relay.publishPendingMessages();
        makeDueNow(id);
        relay.publishPendingMessages();
        makeDueNow(id);
        relay.publishPendingMessages();

        Map<String, Object> row = row(id);
        assertThat(row)
                .containsEntry("status", "FAILED")
                .containsEntry("attempts", 3);
    }

    @Test
    @DisplayName("Dos relays a la vez no toman las mismas filas (FOR UPDATE SKIP LOCKED)")
    void shouldSkipRowsLockedByAnotherRelay() throws Exception {
        givenPendingMessage();
        givenPendingMessage();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        CompletableFuture<Integer> first = CompletableFuture.supplyAsync(() -> tx.execute(status -> {
            List<OutboxMessage> rows = outboxRepository.findPendingMessages(10);
            locked.countDown();
            await(release);
            return rows.size();
        }));
        assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();

        Integer seenBySecond = tx.execute(status -> outboxRepository.findPendingMessages(10).size());
        release.countDown();

        assertThat(first.get(10, TimeUnit.SECONDS)).isEqualTo(2);
        assertThat(seenBySecond).isZero();
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting for the second relay");
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }
}