package co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.in.web.controller;

import co.edu.univalle.fleetops.mantenimiento.domain.exception.ResourceConflictException;
import co.edu.univalle.fleetops.mantenimiento.domain.exception.ServiceUnavailableException;
import co.edu.univalle.fleetops.mantenimiento.domain.port.in.ExecutePreventiveInspectionUseCase;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.config.SecurityConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(InspectionController.class)
@Import(SecurityConfig.class)
@WithMockUser(roles = "FLEET_ADMIN")
class InspectionControllerTest {

    private static final String URL = "/maintenance/inspections";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ExecutePreventiveInspectionUseCase inspectionUseCase;

    @Test
    @DisplayName("POST /maintenance/inspections ejecuta la inspección preventiva y responde 204")
    void shouldRunInspection() throws Exception {
        mockMvc.perform(post(URL))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(inspectionUseCase).executeInspection();
    }

    @Test
    @DisplayName("POST /maintenance/inspections responde 409 si ya hay una inspección en ejecución")
    void shouldRespondConflictWhenInspectionIsRunning() throws Exception {
        doThrow(new ResourceConflictException("INSPECTION_IN_PROGRESS",
                "Ya hay una inspección preventiva en ejecución"))
                .when(inspectionUseCase).executeInspection();

        mockMvc.perform(post(URL))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("INSPECTION_IN_PROGRESS"));
    }

    @Test
    @DisplayName("POST /maintenance/inspections responde 503 si MS Vehículos no está disponible")
    void shouldRespondServiceUnavailableWhenVehiclesIsDown() throws Exception {
        doThrow(new ServiceUnavailableException("VEHICLE_FLEET_UNAVAILABLE",
                "No fue posible consultar la flota activa en MS Vehículos"))
                .when(inspectionUseCase).executeInspection();

        mockMvc.perform(post(URL))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.codigo").value("VEHICLE_FLEET_UNAVAILABLE"));
    }
}
