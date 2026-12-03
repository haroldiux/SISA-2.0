package bo.edu.unitepc.sisa.api.controller;

import bo.edu.unitepc.sisa.infrastructure.security.JwtTokenProvider;
import bo.edu.unitepc.sisa.infrastructure.security.ScuJwtAuthenticationFilter;
import bo.edu.unitepc.sisa.infrastructure.security.ScuUserDetailsService;
import bo.edu.unitepc.sisa.infrastructure.security.SecurityConfig;
import bo.edu.unitepc.sisa.service.ScuReportesService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {ScuReportesController.class})
@Import({SecurityConfig.class, ScuReportesControllerSecurityTest.JwtFilterTestConfig.class})
class ScuReportesControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private JwtTokenProvider jwtTokenProvider;

    @MockBean
    private ScuUserDetailsService userDetailsService;

    @MockBean
    private ScuReportesService reportesService;

    @Test
    @DisplayName("Reportes transversales rechazan peticiones anónimas")
    void shouldRejectAnonymousRequests() throws Exception {
        this.mockMvc.perform(get("/api/v1/reportes/alcance"))
                .andExpect(result -> {
                    int code = result.getResponse().getStatus();
                    assertTrue(code == 401 || code == 403);
                });
    }

    @Test
    @WithMockUser(roles = "DOCENTE")
    @DisplayName("ROLE_DOCENTE recibe 403 Forbidden en reportes directivos transversales")
    void shouldForbidDocenteFromTransverseReports() throws Exception {
        this.mockMvc.perform(get("/api/v1/reportes/docentes/buscar"))
                .andExpect(status().isForbidden());
        this.mockMvc.perform(get("/api/v1/reportes/estudiantes/buscar"))
                .andExpect(status().isForbidden());
        this.mockMvc.perform(get("/api/v1/reportes/materia/SIS-213/sesion-detalle"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "DIR_CARRERA")
    @DisplayName("ROLE_DIR_CARRERA accede a reportes transversales e inspector de sesiones")
    void shouldAllowDirCarreraAccess() throws Exception {
        when(this.reportesService.getAlcanceUsuario(any(), any())).thenReturn(Map.of("alcance", "CARRERA"));
        when(this.reportesService.getSesionesMateria(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Map.of("materiaCodigo", "SIS-213"));
        this.mockMvc.perform(get("/api/v1/reportes/alcance")).andExpect(status().isOk());
        this.mockMvc.perform(get("/api/v1/reportes/materia/SIS-213/sesiones")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = "DIR_ACADEMICA")
    @DisplayName("ROLE_DIR_ACADEMICA accede a reporte de docente y estudiante")
    void shouldAllowDirAcademicaAccess() throws Exception {
        when(this.reportesService.getReporteDocente(any(), any(), any(), any())).thenReturn(Map.of("docenteCi", "6554204"));
        when(this.reportesService.getReporteEstudiante(any(), any(), any(), any())).thenReturn(Map.of("estudianteCodigo", "EST-1"));
        this.mockMvc.perform(get("/api/v1/reportes/docentes/6554204")).andExpect(status().isOk());
        this.mockMvc.perform(get("/api/v1/reportes/estudiantes/EST-1")).andExpect(status().isOk());
    }

    @TestConfiguration
    static class JwtFilterTestConfig {
        @Bean
        ScuJwtAuthenticationFilter scuJwtAuthenticationFilter(JwtTokenProvider jwtTokenProvider) {
            return new ScuJwtAuthenticationFilter(jwtTokenProvider);
        }
    }
}
