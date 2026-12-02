package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.scheduler;

import co.edu.univalle.fleetops.mantenimiento.domain.port.in.PublishPendingOutboxUseCase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class OutboxRelaySchedulerTest {

    private final PublishPendingOutboxUseCase useCase = mock(PublishPendingOutboxUseCase.class);
    private final OutboxRelayScheduler scheduler = new OutboxRelayScheduler(useCase);

    @Test
    @DisplayName("Cada ejecución delega en el relay del outbox")
    void shouldDelegateToRelay() {
        scheduler.relay();

        verify(useCase).publishPendingMessages();
    }

    @Test
    @DisplayName("Un error del relay no detiene la programación")
    void shouldSwallowRelayErrors() {
        doThrow(new IllegalStateException("db down")).when(useCase).publishPendingMessages();

        assertDoesNotThrow(scheduler::relay);
    }
}
