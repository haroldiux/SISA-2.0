package bo.edu.unitepc.sisa;

import bo.edu.unitepc.sisa.api.dto.AsistenciaCarreraReporteDto;
import bo.edu.unitepc.sisa.api.dto.AsistenciaCarreraReporteDto.AlertaEstudianteRiesgoDto;
import bo.edu.unitepc.sisa.api.dto.ParametroConfiguracionDto;
import bo.edu.unitepc.sisa.api.dto.ResumenMateriaSeguimientoResponse;
import bo.edu.unitepc.sisa.api.dto.SeguimientoAccionCarreraDto;
import bo.edu.unitepc.sisa.api.dto.SemaforoCarreraResponse;
import bo.edu.unitepc.sisa.api.dto.SemaforoCarreraResponse.SemaforoMateriaDto;
import bo.edu.unitepc.sisa.api.request.GuardarAccionCarreraRequest;
import bo.edu.unitepc.sisa.domain.enums.EstadoAsistencia;
import bo.edu.unitepc.sisa.domain.enums.EstadoCumplimientoTema;
import bo.edu.unitepc.sisa.domain.enums.RolUsuario;
import bo.edu.unitepc.sisa.domain.enums.TipoSesion;
import bo.edu.unitepc.sisa.domain.model.Asignatura;
import bo.edu.unitepc.sisa.domain.model.AsistenciaEstudiante;
import bo.edu.unitepc.sisa.domain.model.AsistenciaSesion;
import bo.edu.unitepc.sisa.domain.model.Carrera;
import bo.edu.unitepc.sisa.domain.model.Sede;
import bo.edu.unitepc.sisa.domain.model.SeguimientoAccionCarrera;
import bo.edu.unitepc.sisa.domain.model.SeguimientoAccionEstudiante;
import bo.edu.unitepc.sisa.domain.model.SeguimientoClase;
import bo.edu.unitepc.sisa.domain.model.Usuario;
import bo.edu.unitepc.sisa.domain.repository.AsignaturaRepository;
import bo.edu.unitepc.sisa.domain.repository.AsistenciaEstudianteRepository;
import bo.edu.unitepc.sisa.domain.repository.AsistenciaSesionRepository;
import bo.edu.unitepc.sisa.domain.repository.CarreraRepository;
import bo.edu.unitepc.sisa.domain.repository.PlanDeClaseRepository;
import bo.edu.unitepc.sisa.domain.repository.SeaCarreraRepository;
import bo.edu.unitepc.sisa.domain.repository.SeaMateriaRepository;
import bo.edu.unitepc.sisa.domain.repository.SeguimientoAccionCarreraRepository;
import bo.edu.unitepc.sisa.domain.repository.SeguimientoAccionEstudianteRepository;
import bo.edu.unitepc.sisa.domain.repository.SeguimientoClaseRepository;
import bo.edu.unitepc.sisa.domain.repository.UsuarioRepository;
import bo.edu.unitepc.sisa.domain.repository.projection.MateriaSeguimientoAggregation;
import bo.edu.unitepc.sisa.infrastructure.security.TenantContext;
import bo.edu.unitepc.sisa.infrastructure.security.TenantInfo;
import bo.edu.unitepc.sisa.service.ParametroConfiguracionService;
import bo.edu.unitepc.sisa.service.ScuAccionCarreraService;
import bo.edu.unitepc.sisa.service.command.ScuGetAsistenciaCarreraCmd;
import bo.edu.unitepc.sisa.service.command.ScuGetMateriaAuditoriaCmd;
import bo.edu.unitepc.sisa.service.command.ScuGetSemaforoCarreraCmd;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ScuPart2CarreraAccionesYAletrasTest {

    @Mock
    private SeguimientoAccionCarreraRepository accionCarreraRepository;
    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private SeguimientoClaseRepository seguimientoClaseRepository;
    @Mock
    private PlanDeClaseRepository planDeClaseRepository;
    @Mock
    private CarreraRepository carreraRepository;
    @Mock
    private AsignaturaRepository asignaturaRepository;
    @Mock
    private SeaMateriaRepository seaMateriaRepository;
    @Mock
    private SeaCarreraRepository seaCarreraRepository;
    @Mock
    private ParametroConfiguracionService parametroService;
    @Mock
    private AsistenciaSesionRepository sesionRepository;
    @Mock
    private AsistenciaEstudianteRepository estudianteRepository;
    @Mock
    private SeguimientoAccionEstudianteRepository accionEstudianteRepository;

    @BeforeEach
    void setup() {
        TenantContext.clear();
    }

    @AfterEach
    void teardown() {
        TenantContext.clear();
    }

    @Test
    void accionCarreraServiceRegistersPreventiveAndEscalationFlows() {
        Sede cbb = new Sede();
        cbb.setId(1L);
        Usuario dir = new Usuario();
        dir.setUsername("dir.camacho");
        dir.setNombres("Manuel");
        dir.setApellidos("Camacho");
        dir.setSede(cbb);

        TenantContext.setTenantInfo(TenantInfo.builder()
                .userId(20L)
                .username("dir.camacho")
                .rol(RolUsuario.ROLE_DIR_CARRERA)
                .sedeId(1L)
                .build());

        when(this.usuarioRepository.findByUsername("dir.camacho")).thenReturn(Optional.of(dir));
        when(this.accionCarreraRepository.save(any(SeguimientoAccionCarrera.class))).thenAnswer(inv -> {
            SeguimientoAccionCarrera e = inv.getArgument(0);
            if (e.getId() == null) e.setId(101L);
            return e;
        });

        ScuAccionCarreraService service = new ScuAccionCarreraService(this.accionCarreraRepository, this.usuarioRepository);

        SeguimientoAccionCarreraDto preventive = service.registrarAccion(new GuardarAccionCarreraRequest(
                "CARSIS", "MAT-101", "Cálculo I", "5291038", "Ing. Jaime Villarroel",
                "2-2026", "REUNION_COORDINACION", null,
                "Retraso moderado en avance", "Programar taller de nivelación.", false, LocalDate.now().plusDays(5)
        ));
        assertFalse(preventive.escaladoDirAcademica());
        assertEquals("PENDIENTE", preventive.estado());
        assertEquals("PREVENTIVA", preventive.severidad());
        assertEquals(1L, preventive.sedeId());
        assertEquals("Manuel Camacho", preventive.registradoPorNombre());

        SeguimientoAccionCarreraDto escalated = service.registrarAccion(new GuardarAccionCarreraRequest(
                "CARSIS", "SIS-412", "Sistemas Operativos", "6102941", "Ing. Fernando Morales",
                "2-2026", "ESCALAR_REINCIDENCIA", null,
                "Incumplimiento reiterado de plan de clase", "Sin plan y 3 sesiones sin registro.", null, null
        ));
        assertTrue(escalated.escaladoDirAcademica());
        assertEquals("ESCALADO", escalated.estado());
        assertEquals("REINCIDENCIA_GRAVE", escalated.severidad());

        SeguimientoAccionCarrera existing = new SeguimientoAccionCarrera();
        existing.setId(101L);
        existing.setCarreraCodigo("CARSIS");
        existing.setMateriaCodigo("MAT-101");
        existing.setEstado("PENDIENTE");
        when(this.accionCarreraRepository.findById(101L)).thenReturn(Optional.of(existing));

        SeguimientoAccionCarreraDto updated = service.actualizarEstado(101L, "CUMPLIDO", "Docente actualizó cronograma", false);
        assertEquals("CUMPLIDO", updated.estado());
        assertTrue(updated.respuestaSeguimiento().contains("Docente actualizó cronograma"));
    }

    @Test
    void semaforoAndMateriaAuditoriaExposeSaberesInstrumentosDificultadAndEscalationFlags() {
        when(this.parametroService.resolveEffectiveConfig(any(), any())).thenReturn(
                ParametroConfiguracionDto.builder()
                        .semaforoVerdePct(new BigDecimal("-10.00"))
                        .semaforoAmarilloPct(new BigDecimal("-25.00"))
                        .build()
        );
        when(this.carreraRepository.findByCodigo(anyString())).thenReturn(Optional.empty());
        when(this.seaCarreraRepository.findByCodigo(anyString())).thenReturn(Collections.emptyList());
        when(this.seaCarreraRepository.findFirstByCodigo(anyString())).thenReturn(Optional.empty());

        MateriaSeguimientoAggregation aggMat = new MateriaSeguimientoAggregation() {
            @Override public String getMateriaCodigo() { return "MAT-101"; }
            @Override public Long getTotalSesionesRegistradas() { return 10L; }
            @Override public Double getPuntajeTotal() { return 8.5; }
            @Override public Long getCountInicio() { return 10L; }
            @Override public Long getCountDesarrollo() { return 8L; }
            @Override public Long getCountCierre() { return 7L; }
            @Override public Long getCountSaberes() { return 9L; }
            @Override public Long getCountInstrumentos() { return 6L; }
            @Override public Long getCountConDificultad() { return 3L; }
        };
        when(this.seguimientoClaseRepository.aggregateByCarrera("CARSIS")).thenReturn(List.of(aggMat));
        when(this.planDeClaseRepository.countPlanesGroupedByCodigos(any())).thenReturn(Collections.emptyList());

        SeguimientoAccionCarrera esc = new SeguimientoAccionCarrera();
        esc.setMateriaCodigo("MAT-101");
        esc.setEscaladoDirAcademica(true);
        when(this.accionCarreraRepository.findByCarreraCodigoInAndGestionCodigoOrderByCreadoEnDesc(anyList(), eq("2-2026")))
                .thenReturn(List.of(esc));

        ScuGetSemaforoCarreraCmd semaforoCmd = new ScuGetSemaforoCarreraCmd(
                this.seguimientoClaseRepository, this.planDeClaseRepository, this.carreraRepository,
                this.asignaturaRepository, this.seaMateriaRepository, this.seaCarreraRepository,
                this.parametroService, this.accionCarreraRepository
        );
        SemaforoCarreraResponse resp = semaforoCmd.execute("CARSIS", "2-2026", 13);
        SemaforoMateriaDto mat = resp.materias().stream()
                .filter(m -> "MAT-101".equals(m.materiaCodigo()))
                .findFirst()
                .orElseThrow();

        assertEquals(new BigDecimal("90.00"), mat.momentosCumplimiento().saberesPorcentaje());
        assertEquals(new BigDecimal("60.00"), mat.momentosCumplimiento().instrumentosPorcentaje());
        assertEquals(3, mat.sesionesConDificultadCount());
        assertEquals(1, mat.accionesCarreraCount());
        assertTrue(Boolean.TRUE.equals(mat.escaladoReincidencia()));

        // Verify MateriaAuditoria exposes new fields cleanly
        SeguimientoClase seg = new SeguimientoClase();
        seg.setId(5L);
        seg.setMateriaCodigo("MAT-101");
        seg.setFechaEjecucion(LocalDate.now());
        seg.setTipoClase(TipoSesion.TEORICA);
        seg.setComision("TA-01");
        seg.setEstadoCumplimiento(EstadoCumplimientoTema.PARCIALMENTE_CUMPLIDO);
        seg.setCumplimientoScore(new BigDecimal("0.50"));
        seg.setSaberesCumplidos(true);
        seg.setInstrumentosCumplidos(false);
        seg.setMotivoDificultad("Falta de tiempo en sesión");

        when(this.seguimientoClaseRepository.findByMateriaCodigoOrderByFechaEjecucionAsc("MAT-101")).thenReturn(List.of(seg));
        when(this.asignaturaRepository.findByCodigo("MAT-101")).thenReturn(Optional.of(new Asignatura()));
        when(this.seguimientoClaseRepository.getRecursosHistogramaByMateria("MAT-101")).thenReturn(Collections.emptyList());

        ScuGetMateriaAuditoriaCmd auditoriaCmd = new ScuGetMateriaAuditoriaCmd(
                this.seguimientoClaseRepository, this.asignaturaRepository, this.usuarioRepository);
        ResumenMateriaSeguimientoResponse aud = auditoriaCmd.execute("MAT-101", "2-2026");

        assertEquals(new BigDecimal("100.00"), aud.momentos().saberesPorcentaje());
        assertEquals(new BigDecimal("0.00"), aud.momentos().instrumentosPorcentaje());
        assertTrue(aud.sesiones().get(0).saberesCumplidos());
        assertFalse(aud.sesiones().get(0).instrumentosCumplidos());
        assertEquals("Falta de tiempo en sesión", aud.sesiones().get(0).motivoDificultad());
    }

    @Test
    void asistenciaCarreraDetectsPreventiveAlertsRecurringTardinessAndActionCounts() {
        Carrera c = new Carrera();
        c.setId(1L);
        c.setCodigo("CARSIS");
        c.setNombre("Ingeniería de Sistemas");

        when(this.parametroService.resolveEffectiveConfig(eq("CARSIS"), isNull())).thenReturn(
                ParametroConfiguracionDto.builder()
                        .asistenciaMinimaPct(new BigDecimal("80.00"))
                        .asistenciaAlertaPct(new BigDecimal("85.00"))
                        .faltasConsecutivasAlerta(3)
                        .horasGraciaRegistroDocente(24)
                        .sesionesSinAsentarAlerta(2)
                        .build()
        );
        when(this.carreraRepository.findByCodigo(anyString())).thenReturn(Optional.of(c));
        when(this.asignaturaRepository.findByCarreraId(any())).thenReturn(Collections.emptyList());
        when(this.seaCarreraRepository.findByCodigo(anyString())).thenReturn(Collections.emptyList());

        // Create 8 sessions for SIS-213 so we can test 3 atrasos -> 6.5/8 = 81.25% (ATENCION & atrasosRecurrentes)
        LocalDate base = LocalDate.now().minusDays(8);
        List<AsistenciaSesion> sesionesDesc = new java.util.ArrayList<>();
        for (int i = 7; i >= 0; i--) {
            AsistenciaSesion s = new AsistenciaSesion();
            s.setId((long) (i + 1));
            s.setMateriaCodigo("SIS-213");
            s.setMateriaNombre("Programación III");
            s.setFecha(base.plusDays(i));
            AsistenciaEstudiante m1 = new AsistenciaEstudiante();
            m1.setEstudianteCodigo("EST-TARDY");
            m1.setEstudianteNombre("Pérez Lucía");
            m1.setEstado(i < 3 ? EstadoAsistencia.ATRASO : EstadoAsistencia.PRESENTE);
            s.setEstudiantes(List.of(m1));
            sesionesDesc.add(s);
        }

        when(this.sesionRepository.findAllWithEstudiantesByGestionCodigo("2-2026")).thenReturn(sesionesDesc);

        SeguimientoAccionEstudiante acc = new SeguimientoAccionEstudiante();
        acc.setEstudianteCodigo("EST-TARDY");
        acc.setMateriaCodigo("SIS-213");
        when(this.accionEstudianteRepository.findByCarreraCodigoInAndGestionCodigoOrderByCreadoEnDesc(anyList(), eq("2-2026")))
                .thenReturn(List.of(acc));

        ScuGetAsistenciaCarreraCmd cmd = new ScuGetAsistenciaCarreraCmd(
                this.sesionRepository, this.estudianteRepository, this.carreraRepository,
                this.asignaturaRepository, this.seaCarreraRepository, this.seaMateriaRepository,
                this.parametroService, this.accionEstudianteRepository
        );

        AsistenciaCarreraReporteDto reporte = cmd.execute("CARSIS", "2-2026");

        assertTrue(reporte.kpis().atrasosRecurrentesCount() >= 1);
        assertTrue(reporte.kpis().alertasPreventivasCount() >= 1);

        AlertaEstudianteRiesgoDto lucia = reporte.alertasEstudiantes().stream()
                .filter(a -> "EST-TARDY".equals(a.estudianteCodigo()))
                .findFirst()
                .orElseThrow();
        assertEquals("ATRASOS_RECURRENTES", lucia.tipoRiesgo());
        assertEquals("ATENCION", lucia.nivelAlerta());
        assertEquals(3, lucia.atrasos());
        assertEquals(1, lucia.accionesCount());
    }
}
