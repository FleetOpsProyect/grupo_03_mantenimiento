package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.mapper;

import co.edu.univalle.fleetops.mantenimiento.domain.model.MaintenanceOrder;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceOrigin;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceStatus;
import co.edu.univalle.fleetops.mantenimiento.domain.model.enums.MaintenanceType;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.QueryOrdersUseCase.OrderFilter;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.QueryOrdersUseCase.PagedOrdersResult;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.dto.PagedOrdersResponse;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.exception.InvalidRequestException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrderQueryWebMapperTest {

    private final OrderQueryWebMapper mapper = new OrderQueryWebMapper();

    @ParameterizedTest
    @CsvSource({
            "PROGRAMADO_PENDIENTE, SCHEDULED_PENDING",
            "scheduled_pending, SCHEDULED_PENDING",
            "EN_PROCESO, IN_PROGRESS",
            "in_progress, IN_PROGRESS"
    })
    @DisplayName("toMyOrdersFilter acepta estados permitidos para técnico en español e inglés")
    void shouldBuildValidFilterWithAllowedStatuses(String rawStatus, MaintenanceStatus expected) {
        UUID techId = UUID.randomUUID();
        OrderFilter filter = mapper.toMyOrdersFilter(techId.toString(), null, rawStatus, null, 1, 20);

        assertEquals(techId, filter.technicianId());
        assertEquals(expected, filter.status());
        assertEquals(1, filter.page());
        assertEquals(20, filter.size());
    }

    @Test
    @DisplayName("toMyOrdersFilter acepta alias en español tecnico_id y estado, y permite status null")
    void shouldAcceptSpanishAliasesAndOptionalStatus() {
        UUID techId = UUID.randomUUID();
        OrderFilter filterNoStatus = mapper.toMyOrdersFilter(null, techId.toString(), null, null, 2, 50);
        assertEquals(techId, filterNoStatus.technicianId());
        assertNull(filterNoStatus.status());
        assertEquals(2, filterNoStatus.page());
        assertEquals(50, filterNoStatus.size());

        OrderFilter filterWithSpanish = mapper.toMyOrdersFilter(
                techId.toString(), techId.toString(), "EN_PROCESO", "en_proceso", 1, 10);
        assertEquals(MaintenanceStatus.IN_PROGRESS, filterWithSpanish.status());
    }

    @Test
    @DisplayName("toMyOrdersFilter rechaza technician_id faltante o en blanco")
    void shouldRejectMissingOrBlankTechnicianId() {
        InvalidRequestException missing = assertThrows(InvalidRequestException.class,
                () -> mapper.toMyOrdersFilter(null, null, null, null, 1, 20));
        assertEquals("technician_id", missing.getField());
        assertEquals("CAMPO_REQUERIDO", missing.getCode());

        InvalidRequestException blank = assertThrows(InvalidRequestException.class,
                () -> mapper.toMyOrdersFilter("   ", null, null, null, 1, 20));
        assertEquals("technician_id", blank.getField());
        assertEquals("CAMPO_REQUERIDO", blank.getCode());

        InvalidRequestException blankAlias = assertThrows(InvalidRequestException.class,
                () -> mapper.toMyOrdersFilter(null, "  ", null, null, 1, 20));
        assertEquals("tecnico_id", blankAlias.getField());
        assertEquals("CAMPO_REQUERIDO", blankAlias.getCode());
    }

    @Test
    @DisplayName("toMyOrdersFilter rechaza conflicto entre alias español e inglés")
    void shouldRejectConflictingAliases() {
        String uuid1 = UUID.randomUUID().toString();
        String uuid2 = UUID.randomUUID().toString();

        InvalidRequestException techConflict = assertThrows(InvalidRequestException.class,
                () -> mapper.toMyOrdersFilter(uuid1, uuid2, null, null, 1, 20));
        assertEquals("CONFLICTO_PARAMETROS", techConflict.getCode());

        InvalidRequestException statusConflict = assertThrows(InvalidRequestException.class,
                () -> mapper.toMyOrdersFilter(uuid1, null, "EN_PROCESO", "PROGRAMADO_PENDIENTE", 1, 20));
        assertEquals("CONFLICTO_PARAMETROS", statusConflict.getCode());
    }

    @ParameterizedTest
    @ValueSource(strings = {"COMPLETADO", "COMPLETED", "CANCELADO", "CANCELLED", "OTRO", "   "})
    @DisplayName("toMyOrdersFilter rechaza estados fuera del catálogo permitido del técnico")
    void shouldRejectDisallowedStatuses(String invalidStatus) {
        String techId = UUID.randomUUID().toString();
        InvalidRequestException ex = assertThrows(InvalidRequestException.class,
                () -> mapper.toMyOrdersFilter(techId, null, invalidStatus, null, 1, 20));

        assertEquals("status", ex.getField());
        assertEquals("VALOR_NO_PERMITIDO", ex.getCode());
    }

    @Test
    @DisplayName("toMyOrdersFilter valida rangos de page (>=1) y size (1..100)")
    void shouldValidatePageAndSizeRanges() {
        String techId = UUID.randomUUID().toString();

        InvalidRequestException badPage = assertThrows(InvalidRequestException.class,
                () -> mapper.toMyOrdersFilter(techId, null, null, null, 0, 20));
        assertEquals("page", badPage.getField());
        assertEquals("RANGO_INVALIDO", badPage.getCode());

        InvalidRequestException smallSize = assertThrows(InvalidRequestException.class,
                () -> mapper.toMyOrdersFilter(techId, null, null, null, 1, 0));
        assertEquals("size", smallSize.getField());
        assertEquals("RANGO_INVALIDO", smallSize.getCode());

        InvalidRequestException largeSize = assertThrows(InvalidRequestException.class,
                () -> mapper.toMyOrdersFilter(techId, null, null, null, 1, 101));
        assertEquals("size", largeSize.getField());
        assertEquals("RANGO_INVALIDO", largeSize.getCode());
    }

    @Test
    @DisplayName("toPagedResponse mapea resultados completos y normaliza defaults cuando result o summary son null")
    void shouldMapPagedResultAndDefaults() {
        PagedOrdersResponse nullResponse = mapper.toPagedResponse(null);
        assertTrue(nullResponse.contenido().isEmpty());
        assertEquals(0L, nullResponse.total());
        assertNotNull(nullResponse.resumen().get("by_status"));
        assertNotNull(nullResponse.resumen().get("by_type"));

        UUID orderId = UUID.randomUUID();
        UUID vehicleId = UUID.randomUUID();
        UUID techId = UUID.randomUUID();
        LocalDateTime now = LocalDateTime.now();

        MaintenanceOrder order = MaintenanceOrder.builder()
                .id(orderId)
                .vehicleId(vehicleId)
                .vehiclePlate("ABC123")
                .technicianId(techId)
                .maintenanceType(MaintenanceType.PREVENTIVE)
                .status(MaintenanceStatus.IN_PROGRESS)
                .origin(MaintenanceOrigin.SCHEDULER)
                .currentMileage(15000)
                .description("Revisión")
                .assignedWorkshop("Taller Central")
                .totalCost(BigDecimal.TEN)
                .createdAt(now)
                .updatedAt(now)
                .build();

        PagedOrdersResult resultWithNullSummary = new PagedOrdersResult(List.of(order), 1, 20, 1L, 1, null);
        PagedOrdersResponse mapped = mapper.toPagedResponse(resultWithNullSummary);

        assertEquals(1, mapped.contenido().size());
        assertEquals(orderId, mapped.contenido().get(0).id());
        assertEquals("ABC123", mapped.contenido().get(0).vehiclePlate());
        assertEquals("PREVENTIVE", mapped.contenido().get(0).maintenanceType());
        assertEquals("IN_PROGRESS", mapped.contenido().get(0).status());
        assertEquals("SCHEDULER", mapped.contenido().get(0).origin());
        assertNotNull(mapped.resumen().get("by_status"));

        PagedOrdersResult resultWithNullContent = new PagedOrdersResult(
                null, 1, 20, 0L, 0, Map.of("avg_repair_hours", 2.5));
        PagedOrdersResponse mappedNullContent = mapper.toPagedResponse(resultWithNullContent);
        assertTrue(mappedNullContent.contenido().isEmpty());
        assertEquals(2.5, mappedNullContent.resumen().get("avg_repair_hours"));
    }
}
