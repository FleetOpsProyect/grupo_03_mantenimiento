package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.scheduler;

import co.edu.univalle.fleetops.mantenimiento.domain.port.in.PublishPendingOutboxUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs the outbox relay periodically. It is disabled together with SNS: without a real publisher the
 * pending events must stay in the outbox until SNS is enabled again.
 */
@Component
@ConditionalOnProperty(name = "spring.cloud.aws.sns.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxRelayScheduler {

    private static final Logger LOG = LoggerFactory.getLogger(OutboxRelayScheduler.class);

    private final PublishPendingOutboxUseCase publishPendingOutbox;

    public OutboxRelayScheduler(PublishPendingOutboxUseCase publishPendingOutbox) {
        this.publishPendingOutbox = publishPendingOutbox;
    }

    @Scheduled(
            fixedDelayString = "${scheduler.outbox-relay.fixed-delay-ms:5000}",
            initialDelayString = "${scheduler.outbox-relay.fixed-delay-ms:5000}"
    )
    public void relay() {
        try {
            publishPendingOutbox.publishPendingMessages();
        } catch (RuntimeException ex) {
            // A database failure must not stop the schedule; the next run retries the same rows
            LOG.error("Fallo al ejecutar el relay del outbox: {}", ex.getMessage(), ex);
        }
    }
}
