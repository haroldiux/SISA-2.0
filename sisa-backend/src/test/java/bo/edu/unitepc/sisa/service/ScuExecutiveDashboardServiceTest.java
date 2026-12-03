package bo.edu.unitepc.sisa.service;

import bo.edu.unitepc.sisa.domain.enums.EstadoGestion;
import bo.edu.unitepc.sisa.domain.enums.EstadoPlanificacion;
import bo.edu.unitepc.sisa.domain.enums.RolUsuario;
import bo.edu.unitepc.sisa.domain.model.*;
import bo.edu.unitepc.sisa.domain.repository.*;
import bo.edu.unitepc.sisa.infrastructure.gateway.UnitepcGatewayClient;
import bo.edu.unitepc.sisa.service.ScuGrupoCatalogService.ReportScope;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ScuExecutiveDashboardServiceTest {

    @Mock private ScuGrupoCatalogService grupoCatalogService;
    @Mock private SedeRepository sedeRepository;
    @Mock private CampusRepository campusRepository;
    @Mock private CarreraRepository carreraRepository;
    @Mock private GestionRepository gestionRepository;
    @Mock private UsuarioRepository usuarioRepository;
    @Mock private SeaCarreraRepository seaCarreraRepository;
    @Mock private SeaMateriaRepository seaMateriaRepository;
    @Mock private SeaGrupoRepository seaGrupoRepository;
    @Mock private PacRepository pacRepository;
    @Mock private PlanDeClaseRepository planDeClaseRepository;
    @Mock private SeguimientoClaseRepository seguimientoClaseRepository;
    @Mock private AsistenciaSesionRepository asistenciaSesionRepository;
    @Mock private SeguimientoAccionCarreraRepository accionCarreraRepository;
    @Mock private AuditoriaInSituSeaRepository auditoriaInSituSeaRepository;
    @Mock private SeaSyncAuditLogRepository syncAuditLogRepository;
    @Mock private UnitepcGatewayClient gatewayClient;

    private ScuExecutiveDashboardService service;
    private Sede sedeCbb;
    private Sede sedeLpz;

    @BeforeEach
    void setUp() {
        this.service = new ScuExecutiveDashboardService(
                grupoCatalogService, sedeRepository, campusRepository, carreraRepository,
                gestionRepository, usuarioRepository, seaCarreraRepository, seaMateriaRepository,
                seaGrupoRepository, pacRepository, planDeClaseRepository, seguimientoClaseRepository,
                asistenciaSesionRepository, accionCarreraRepository, auditoriaInSituSeaRepository,
                syncAuditLogRepository, gatewayClient
        );

        sedeCbb = new Sede("CBB", "Sede Central Cochabamba", "Cochabamba");
        sedeCbb.setId(1L);
        sedeLpz = new Sede("LPZ", "Sede Regional La Paz", "La Paz");
        sedeLpz.setId(2L);

        Gestion g = new Gestion();
        g.setId(2L);
        g.setCodigo("2-2026");
        g.setEstado(EstadoGestion.EN_CURSO);
        org.mockito.Mockito.lenient().when(gestionRepository.findByEstado(EstadoGestion.EN_CURSO)).thenReturn(List.of(g));
        org.mockito.Mockito.lenient().when(sedeRepository.findAll()).thenReturn(List.of(sedeCbb, sedeLpz));
        org.mockito.Mockito.lenient().when(sedeRepository.findById(1L)).thenReturn(Optional.of(sedeCbb));
        org.mockito.Mockito.lenient().when(sedeRepository.findById(2L)).thenReturn(Optional.of(sedeLpz));
        org.mockito.Mockito.lenient().when(sedeRepository.findByCodigo("CBB")).thenReturn(Optional.of(sedeCbb));
        org.mockito.Mockito.lenient().when(syncAuditLogRepository.findTop50ByOrderByCreadoEnDesc()).thenReturn(Collections.emptyList());
        org.mockito.Mockito.lenient().when(pacRepository.findAll()).thenReturn(Collections.emptyList());
        org.mockito.Mockito.lenient().when(seguimientoClaseRepository.findAll()).thenReturn(Collections.emptyList());
        org.mockito.Mockito.lenient().when(accionCarreraRepository.findAll()).thenReturn(Collections.emptyList());
        org.mockito.Mockito.lenient().when(auditoriaInSituSeaRepository.findAllByOrderByFechaHoraAuditoriaDesc()).thenReturn(Collections.emptyList());
        org.mockito.Mockito.lenient().when(asistenciaSesionRepository.findByGestionCodigoOrderByFechaDesc("2-2026")).thenReturn(Collections.emptyList());
        org.mockito.Mockito.lenient().when(seaCarreraRepository.findAll()).thenReturn(Collections.emptyList());
        org.mockito.Mockito.lenient().when(seaMateriaRepository.findAll()).thenReturn(Collections.emptyList());
        org.mockito.Mockito.lenient().when(seaGrupoRepository.findAll()).thenReturn(Collections.emptyList());
        org.mockito.Mockito.lenient().when(usuarioRepository.findAll()).thenReturn(Collections.emptyList());
    }

    @Test
    @DisplayName("Dashboard returns exact zero metrics when DB is empty (no hardcoded demo counts)")
    void shouldReturnZeroMetricsWhenDatabaseEmpty() {
        Usuario admin = new Usuario();
        admin.setId(1L);
        admin.setUsername("admin");
        admin.syncRoles(RolUsuario.ROLE_ADMIN, null);
        when(grupoCatalogService.resolveCurrentUserEntity()).thenReturn(admin);
        when(grupoCatalogService.resolveReportScope(null, null)).thenReturn(
                new ReportScope(RolUsuario.ROLE_ADMIN, "NACIONAL", false, false, null, null, "Nacional", null, null, null, "Nacional"));

        Map<String, Object> resumen = service.getDashboardResumen(null, "2-2026");

        assertEquals("INSTITUCIONAL", resumen.get("modo"));
        assertEquals(0L, ((Number) resumen.get("pacsAprobados")).longValue());
        assertEquals(0L, ((Number) resumen.get("seguimientosRegistrados")).longValue());
        assertEquals(0.0, ((Number) resumen.get("porcentajeCumplimientoPac")).doubleValue());
        assertEquals(0, ((Number) resumen.get("docentesRegistrados")).intValue());
    }

    @Test
    @DisplayName("National board aggregates real audit logs and SEA careers/groups per sede")
    void shouldComputeNationalBoardFromRealDbAndSea() {
        Usuario vicenac = new Usuario();
        vicenac.setId(5L);
        vicenac.syncRoles(RolUsuario.ROLE_VICERRECTOR_NACIONAL, null);
        when(grupoCatalogService.resolveCurrentUserEntity()).thenReturn(vicenac);
        when(grupoCatalogService.resolveReportScope(null, null)).thenReturn(
                new ReportScope(RolUsuario.ROLE_VICERRECTOR_NACIONAL, "NACIONAL", false, false, null, null, "Nacional", null, null, null, "Nacional"));

        SeaCarrera cSis = new SeaCarrera("car-1", "CARSIS", "Ingeniería de Sistemas", "CBA");
        SeaCarrera cMed = new SeaCarrera("car-2", "CARMED", "Medicina Humana", "LPZ");
        when(seaCarreraRepository.findAll()).thenReturn(List.of(cSis, cMed));

        SeaMateria m1 = new SeaMateria("mat-1", "SIS-301", "Prog III", (short) 3, "mat-1", "car-1");
        SeaMateria m2 = new SeaMateria("mat-2", "MED-201", "Anatomía", (short) 2, "mat-2", "car-2");
        when(seaMateriaRepository.findAll()).thenReturn(List.of(m1, m2));

        SeaGrupo g1 = new SeaGrupo("g-1", "TA-01", "TEORICA", "Docente Uno", "111", "08:00", "A1", "Juan Pablo II", "mat-1");
        when(seaGrupoRepository.findAll()).thenReturn(List.of(g1));

        Pac p1 = new Pac();
        p1.setCarreraCodigo("CARSIS");
        p1.setMateriaCodigo("SIS-301");
        p1.setEstado(EstadoPlanificacion.APROBADO);
        when(pacRepository.findAll()).thenReturn(List.of(p1));

        SeguimientoClase seg = new SeguimientoClase();
        seg.setCarreraCodigo("CARSIS");
        seg.setMateriaCodigo("SIS-301");
        seg.setCumplimientoScore(BigDecimal.ONE);
        when(seguimientoClaseRepository.findAll()).thenReturn(List.of(seg));

        AuditoriaInSituSea aud = new AuditoriaInSituSea();
        aud.setId(10L);
        aud.setSedeId(1L);
        aud.setSedeCodigo("CBB");
        aud.setCampus("Juan Pablo II");
        aud.setMateriaCodigo("SIS-301");
        aud.setMateriaNombre("Prog III");
        aud.setDocenteNombre("Docente Uno");
        aud.setResultado("CONFORME");
        aud.setFechaHoraAuditoria(OffsetDateTime.now());
        when(auditoriaInSituSeaRepository.findAllByOrderByFechaHoraAuditoriaDesc()).thenReturn(List.of(aud));

        Map<String, Object> national = service.getNationalBoard(null, "2-2026");

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> ranking = (List<Map<String, Object>>) national.get("rankingSedes");
        assertEquals(2, ranking.size());
        assertEquals("CBB", ranking.get(0).get("sedeCodigo"));
        assertEquals(100.0, ((Number) ranking.get(0).get("cumplimientoPct")).doubleValue());
        assertEquals("LPZ", ranking.get(1).get("sedeCodigo"));
        assertEquals(0.0, ((Number) ranking.get(1).get("cumplimientoPct")).doubleValue());

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> feed = (List<Map<String, Object>>) national.get("auditoriasEnVivo");
        assertEquals(1, feed.size());
        assertEquals("Docente Uno", feed.get(0).get("docenteNombre"));
    }

    @Test
    @DisplayName("Director de Carrera cannot access Regional or National executive panels")
    void shouldRejectDirCarreraOnExecutivePanels() {
        Usuario dirCar = new Usuario();
        dirCar.setId(2L);
        dirCar.syncRoles(RolUsuario.ROLE_DIR_CARRERA, null);
        when(grupoCatalogService.resolveCurrentUserEntity()).thenReturn(dirCar);
        when(grupoCatalogService.resolveReportScope(null, null)).thenReturn(
                new ReportScope(RolUsuario.ROLE_DIR_CARRERA, "CARRERA", true, true, 1L, "CBB", "CBB", null, null, null, "CBB"));

        assertThrows(AccessDeniedException.class, () -> service.getRegionalPanel(1L, "2-2026"));
        assertThrows(AccessDeniedException.class, () -> service.getNationalBoard(null, "2-2026"));
    }
}
