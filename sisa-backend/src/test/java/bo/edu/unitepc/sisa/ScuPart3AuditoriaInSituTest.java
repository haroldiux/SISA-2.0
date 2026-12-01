package bo.edu.unitepc.sisa;

import bo.edu.unitepc.sisa.api.dto.AuditoriaInSituSeaDto;
import bo.edu.unitepc.sisa.api.dto.gateway.CampusDto;
import bo.edu.unitepc.sisa.api.dto.gateway.GroupItemDto;
import bo.edu.unitepc.sisa.api.dto.gateway.ScheduleSlotDto;
import bo.edu.unitepc.sisa.api.request.GuardarAuditoriaSeaRequest;
import bo.edu.unitepc.sisa.domain.enums.*;
import bo.edu.unitepc.sisa.domain.model.*;
import bo.edu.unitepc.sisa.domain.repository.*;
import bo.edu.unitepc.sisa.infrastructure.gateway.UnitepcGatewayClient;
import bo.edu.unitepc.sisa.infrastructure.security.TenantContext;
import bo.edu.unitepc.sisa.infrastructure.security.TenantInfo;
import bo.edu.unitepc.sisa.service.ScuAuditoriaLiveService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ScuPart3AuditoriaInSituTest {

    @Mock private UnitepcGatewayClient gatewayClient;
    @Mock private SedeRepository sedeRepository;
    @Mock private UsuarioRepository usuarioRepository;
    @Mock private SeaMateriaRepository seaMateriaRepository;
    @Mock private SeaGrupoRepository seaGrupoRepository;
    @Mock private PacRepository pacRepository;
    @Mock private SesionMatriz7Repository sesionMatriz7Repository;
    @Mock private SeguimientoClaseRepository seguimientoClaseRepository;
    @Mock private SeguimientoAccionCarreraRepository accionCarreraRepository;
    @Mock private AuditoriaInSituSeaRepository auditoriaSeaRepository;

    private ScuAuditoriaLiveService service;

    @BeforeEach
    void setup() {
        TenantContext.clear();
        this.service = new ScuAuditoriaLiveService(
                this.gatewayClient,
                this.sedeRepository,
                this.usuarioRepository,
                this.seaMateriaRepository,
                this.seaGrupoRepository,
                this.pacRepository,
                this.sesionMatriz7Repository,
                this.seguimientoClaseRepository,
                this.accionCarreraRepository,
                this.auditoriaSeaRepository
        );
    }

    @AfterEach
    void teardown() {
        TenantContext.clear();
    }

    @Test
    void liveClassesLockSedeFilterByCampusTimeAndPrioritizeEscalations() {
        TenantContext.setTenantInfo(TenantInfo.builder()
                .userId(50L)
                .username("dir.acad.cbb")
                .rol(RolUsuario.ROLE_DIR_ACADEMICA)
                .sedeId(1L)
                .build());

        Sede cbb = new Sede("CBB", "Sede Central Cochabamba", "Cochabamba");
        cbb.setId(1L);
        when(this.sedeRepository.findById(1L)).thenReturn(Optional.of(cbb));

        String cbbUuid = "ea4fb26e-11a9-452f-9bae-4962de2dd931";
        when(this.gatewayClient.getCampuses(cbbUuid)).thenReturn(List.of(
                new CampusDto("1", "JUAN PABLO II", cbbUuid),
                new CampusDto("2", "FLORIDA", cbbUuid)
        ));

        SeaMateria smSis = new SeaMateria("m1", "SIS-213", "PROGRAMACION III", (short) 3, "syl-sis213", null);
        SeaMateria smMed = new SeaMateria("m2", "MED-101", "ANATOMIA", (short) 1, "syl-med101", null);
        when(this.seaMateriaRepository.findAll()).thenReturn(List.of(smSis, smMed));

        GroupItemDto sisLive = new GroupItemDto(
                "grp-sis", "TA-01", "TEORICA", "Ing. Carlos Morales", "4892104",
                "C 103", "LU 08:15-09:45", "JUAN PABLO II",
                "PROGRAMACION III", "CARSIS", "syl-sis213", 30,
                List.of(new ScheduleSlotDto("LU", "08:15", "09:45", "C 103", "JUAN PABLO II")),
                null, null
        );
        GroupItemDto medLiveFlorida = new GroupItemDto(
                "grp-med", "TA-01", "TEORICA", "Dra. Ana Tapia", "5230206",
                "101 A", "LU 08:15-09:45", "FLORIDA",
                "ANATOMIA", "CARMED", "syl-med101", 40,
                List.of(new ScheduleSlotDto("LU", "08:15", "09:45", "101 A", "FLORIDA")),
                null, null
        );
        when(this.gatewayClient.getGroups("2-2026", cbbUuid, null, null)).thenReturn(List.of(sisLive, medLiveFlorida));

        SeguimientoAccionCarrera esc = new SeguimientoAccionCarrera();
        esc.setId(88L);
        esc.setSedeId(1L);
        esc.setMateriaCodigo("SIS-213");
        esc.setMotivoResumen("Reincidencia en atraso de planificación");
        esc.setEscaladoDirAcademica(true);
        when(this.accionCarreraRepository.findByEscaladoDirAcademicaTrueOrderByCreadoEnDesc()).thenReturn(List.of(esc));
        when(this.auditoriaSeaRepository.findBySedeIdOrderByFechaHoraAuditoriaDesc(1L)).thenReturn(Collections.emptyList());

        // Attempted sedeId=2L override should be ignored for locked ROLE_DIR_ACADEMICA; campus=JUAN PABLO II hides CARMED in FLORIDA
        Map<String, Object> result = this.service.getLiveClasses(2L, "JUAN PABLO II", null, "LU", "09:00", true, null);

        assertEquals("CBB", result.get("sedeCodigo"));
        assertEquals(true, result.get("sedeLocked"));

        @SuppressWarnings("unchecked")
        List<String> carreras = (List<String>) result.get("carrerasDisponibles");
        assertTrue(carreras.contains("CARSIS"));
        assertFalse(carreras.contains("CARMED"), "Medicina en FLORIDA no debe aparecer al filtrar campus JUAN PABLO II");

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> clases = (List<Map<String, Object>>) result.get("clases");
        assertEquals(1, clases.size());
        assertEquals("SIS-213", clases.get(0).get("materiaCodigo"));
        assertEquals(true, clases.get(0).get("esReincidencia"));
        assertEquals(88L, clases.get(0).get("escalamientoId"));
    }

    @Test
    void claseDetalleReturnsExpectedSessionActivitiesAndMomentos() {
        Pac pac = new Pac();
        pac.setId(7L);
        pac.setEstado(EstadoPlanificacion.APROBADO);
        when(this.pacRepository.findByAsignaturaCodigoIgnoreCase("SIS-213")).thenReturn(List.of(pac));

        SesionMatriz7 ses = new SesionMatriz7();
        ses.setId(12L);
        ses.setSemana(5);
        ses.setNroSesion(10);
        ses.setFechaProgramada(LocalDate.now());
        ses.setTipoSesion(TipoSesion.TEORICA);
        ses.setUnidadTematica("Patrones de Diseño");
        ses.setContenidoEspecifico("Patrón Strategy en Java");
        ses.setSaberConceptual("Polimorfismo e interfaces");
        ses.setSaberProcedimental("Implementación desacoplada");
        ses.setSaberActitudinal("Código limpio");
        ses.setCriterioDesempeno("Aplica Strategy correctamente");
        ses.setEvidenciaAprendizaje("Repositorio de práctica");
        ses.setInstrumentoEvaluacion(InstrumentoEvaluacion.RUBRICA);

        PlanDeClase plan = new PlanDeClase();
        plan.setObjetivoSesion("Comprender encapsulación de algoritmos");
        plan.setRecursosDidacticos(List.of("Proyector", "IDE"));
        MomentoPedagogico m = new MomentoPedagogico();
        m.setTipoMomento(TipoMomentoPedagogico.DESARROLLO);
        m.setDuracionMin(45);
        m.setActividadesDocente("Demostración en vivo en IDE");
        m.setActividadesEstudiante("Implementación guiada en parejas");
        m.setIndicadorEvaluacion("Compila y ejecuta tests");
        plan.addMomento(m);
        ses.setPlanDeClase(plan);

        when(this.sesionMatriz7Repository.findByPacIdAndFechaProgramada(eq(7L), any(LocalDate.class)))
                .thenReturn(Optional.of(ses));
        when(this.seguimientoClaseRepository.findByMateriaCodigoOrderByFechaEjecucionAsc("SIS-213"))
                .thenReturn(Collections.emptyList());
        when(this.accionCarreraRepository.findByMateriaCodigoAndGestionCodigoOrderByCreadoEnDesc("SIS-213", "2-2026"))
                .thenReturn(Collections.emptyList());
        when(this.auditoriaSeaRepository.findByMateriaCodigoOrderByFechaHoraAuditoriaDesc("SIS-213"))
                .thenReturn(Collections.emptyList());

        Map<String, Object> detalle = this.service.getClaseDetalle("SIS-213", null, "Programación III", "CARSIS", "4892104");

        assertEquals(true, detalle.get("tienePlanificacion"));
        @SuppressWarnings("unchecked")
        Map<String, Object> sesMap = (Map<String, Object>) detalle.get("sesionPlanificada");
        assertEquals("Patrones de Diseño", sesMap.get("unidadTematica"));
        assertEquals("Comprender encapsulación de algoritmos", sesMap.get("objetivoSesion"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> momentos = (List<Map<String, Object>>) sesMap.get("momentos");
        assertEquals(1, momentos.size());
        assertEquals("Demostración en vivo en IDE", momentos.get(0).get("actividadesDocente"));
    }

    @Test
    void registrarAuditoriaPersistsRecordAndUpdatesLinkedCareerEscalation() {
        TenantContext.setTenantInfo(TenantInfo.builder()
                .userId(50L)
                .username("dir.acad.cbb")
                .rol(RolUsuario.ROLE_DIR_ACADEMICA)
                .sedeId(1L)
                .build());

        Sede cbb = new Sede("CBB", "Sede Central Cochabamba", "Cochabamba");
        cbb.setId(1L);
        when(this.sedeRepository.findById(1L)).thenReturn(Optional.of(cbb));

        Usuario auditor = new Usuario();
        auditor.setId(50L);
        auditor.setUsername("dir.acad.cbb");
        auditor.setNombres("Elena");
        auditor.setApellidos("Torrico");
        when(this.usuarioRepository.findByUsername("dir.acad.cbb")).thenReturn(Optional.of(auditor));

        when(this.auditoriaSeaRepository.save(any(AuditoriaInSituSea.class))).thenAnswer(inv -> {
            AuditoriaInSituSea a = inv.getArgument(0);
            a.setId(301L);
            return a;
        });

        SeguimientoAccionCarrera esc = new SeguimientoAccionCarrera();
        esc.setId(88L);
        esc.setEstado("ESCALADO");
        when(this.accionCarreraRepository.findById(88L)).thenReturn(Optional.of(esc));

        AuditoriaInSituSeaDto dto = this.service.registrarAuditoria(new GuardarAuditoriaSeaRequest(
                1L, "CBB", "JUAN PABLO II", "C 103", "grp-sis", "TA-01", "TEORICA",
                "CARSIS", "SIS-213", "Programación III", "4892104", "Ing. Carlos Morales",
                "LU 08:15-09:45", 88L, true, "PUNTUAL", true, false, true,
                "CONFORME", "DESARROLLO", List.of("Proyector", "Pizarra"), 24, 28,
                "OBSERVADO", "Faltó cierre de síntesis al momento de la inspección"
        ));

        assertEquals(301L, dto.id());
        assertEquals("OBSERVADO", dto.resultado());
        assertEquals("Elena Torrico", dto.auditorNombre());
        assertNotNull(dto.hashFirmaDigital());
        assertEquals(64, dto.hashFirmaDigital().length());
        assertTrue(esc.getRespuestaSeguimiento().contains("OBSERVADO"));
    }
}
