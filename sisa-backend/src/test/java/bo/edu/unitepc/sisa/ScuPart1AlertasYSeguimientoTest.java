package bo.edu.unitepc.sisa;

import bo.edu.unitepc.sisa.api.dto.AsistenciaEstudianteResumenDto;
import bo.edu.unitepc.sisa.api.dto.AsistenciaResumenDto;
import bo.edu.unitepc.sisa.api.dto.ParametroConfiguracionDto;
import bo.edu.unitepc.sisa.api.dto.ResumenMateriaSeguimientoResponse;
import bo.edu.unitepc.sisa.api.dto.SeguimientoAccionEstudianteDto;
import bo.edu.unitepc.sisa.api.dto.SeguimientoClaseDto;
import bo.edu.unitepc.sisa.api.request.GuardarAccionEstudiantilRequest;
import bo.edu.unitepc.sisa.api.request.GuardarSeguimientoClaseRequest;
import bo.edu.unitepc.sisa.domain.enums.EstadoAsistencia;
import bo.edu.unitepc.sisa.domain.enums.EstadoCumplimientoTema;
import bo.edu.unitepc.sisa.domain.enums.RolUsuario;
import bo.edu.unitepc.sisa.domain.enums.TipoSesion;
import bo.edu.unitepc.sisa.domain.model.AsistenciaEstudiante;
import bo.edu.unitepc.sisa.domain.model.AsistenciaSesion;
import bo.edu.unitepc.sisa.domain.model.SeguimientoAccionEstudiante;
import bo.edu.unitepc.sisa.domain.model.SeguimientoClase;
import bo.edu.unitepc.sisa.domain.model.Usuario;
import bo.edu.unitepc.sisa.domain.repository.AsignaturaRepository;
import bo.edu.unitepc.sisa.domain.repository.AsistenciaEstudianteRepository;
import bo.edu.unitepc.sisa.domain.repository.AsistenciaSesionRepository;
import bo.edu.unitepc.sisa.domain.repository.PlanDeClaseRepository;
import bo.edu.unitepc.sisa.domain.repository.SeguimientoAccionEstudianteRepository;
import bo.edu.unitepc.sisa.domain.repository.SeguimientoClaseRepository;
import bo.edu.unitepc.sisa.domain.repository.SesionMatriz7Repository;
import bo.edu.unitepc.sisa.domain.repository.UsuarioRepository;
import bo.edu.unitepc.sisa.exception.ScuException;
import bo.edu.unitepc.sisa.infrastructure.security.TenantContext;
import bo.edu.unitepc.sisa.infrastructure.security.TenantInfo;
import bo.edu.unitepc.sisa.service.ParametroConfiguracionService;
import bo.edu.unitepc.sisa.service.ScuAccionEstudiantilService;
import bo.edu.unitepc.sisa.service.command.ScuExportAsistenciaXlsxCmd;
import bo.edu.unitepc.sisa.service.command.ScuGetAsistenciaResumenCmd;
import bo.edu.unitepc.sisa.service.command.ScuGetMateriaAuditoriaCmd;
import bo.edu.unitepc.sisa.service.command.ScuSaveSeguimientoClaseCmd;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ScuPart1AlertasYSeguimientoTest {

    @Mock
    private AsistenciaSesionRepository sesionRepository;
    @Mock
    private AsistenciaEstudianteRepository estudianteRepository;
    @Mock
    private ParametroConfiguracionService parametroService;
    @Mock
    private SeguimientoAccionEstudianteRepository accionRepository;
    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private SeguimientoClaseRepository seguimientoClaseRepository;
    @Mock
    private SesionMatriz7Repository sesionMatriz7Repository;
    @Mock
    private PlanDeClaseRepository planDeClaseRepository;

    @BeforeEach
    void setUpTenant() {
        TenantContext.clear();
    }

    @AfterEach
    void tearDownTenant() {
        TenantContext.clear();
    }

    @Test
    void seguimientoSavePersistsApartadosYMotivoDificultad() {
        ScuSaveSeguimientoClaseCmd cmd = new ScuSaveSeguimientoClaseCmd(
                this.seguimientoClaseRepository, this.sesionMatriz7Repository, this.planDeClaseRepository);

        when(this.seguimientoClaseRepository.findByMateriaCodigoAndFechaEjecucionAndTipoClaseAndComision(
                eq("SIS-213"), any(LocalDate.class), eq(TipoSesion.TEORICA), eq("TA-01")))
                .thenReturn(Optional.empty());
        when(this.seguimientoClaseRepository.save(any(SeguimientoClase.class)))
                .thenAnswer(inv -> {
                    SeguimientoClase e = inv.getArgument(0);
                    e.setId(99L);
                    return e;
                });

        GuardarSeguimientoClaseRequest req = new GuardarSeguimientoClaseRequest(
                null, "SIS-213", "CARSIS", "123456",
                LocalDate.now(), TipoSesion.TEORICA, "TA-01",
                "Patrones de Diseño", "Patrones Creacionales",
                List.of("DataShow", "Pizarra"), List.of("DataShow"),
                true, true, false,
                true, true, true, false, false,
                EstadoCumplimientoTema.PARCIALMENTE_CUMPLIDO,
                "Se reforzó práctica guiada.",
                true,
                false,
                "Falta de tiempo por nivelación"
        );

        SeguimientoClaseDto dto = cmd.execute(req);

        assertNotNull(dto);
        assertTrue(dto.saberesCumplidos());
        assertFalse(dto.instrumentosCumplidos());
        assertFalse(dto.interaccionSocial());
        assertFalse(dto.internacionalizacion());
        assertFalse(dto.investigacion());
        assertEquals("Falta de tiempo por nivelación", dto.motivoDificultad());
        assertEquals(EstadoCumplimientoTema.PARCIALMENTE_CUMPLIDO, dto.estadoCumplimiento());
    }

    @Test
    void seguimientoSaveAndMateriaAuditoriaPersistCrossCuttingFocusAxes() {
        ScuSaveSeguimientoClaseCmd saveCmd = new ScuSaveSeguimientoClaseCmd(
                this.seguimientoClaseRepository, this.sesionMatriz7Repository, this.planDeClaseRepository);

        when(this.seguimientoClaseRepository.findByMateriaCodigoAndFechaEjecucionAndTipoClaseAndComision(
                eq("SIS-310"), any(LocalDate.class), eq(TipoSesion.TEORICA), eq("TA-01")))
                .thenReturn(Optional.empty());
        when(this.seguimientoClaseRepository.save(any(SeguimientoClase.class)))
                .thenAnswer(inv -> {
                    SeguimientoClase e = inv.getArgument(0);
                    e.setId(105L);
                    return e;
                });

        GuardarSeguimientoClaseRequest req = new GuardarSeguimientoClaseRequest(
                null, "SIS-310", "CARSIS", "5188558",
                LocalDate.now(), TipoSesion.TEORICA, "TA-01",
                "Proyecto Integrador", "Proyecto con Comunidad",
                List.of("Pizarra"), List.of("Pizarra"),
                true, true, true,
                true, true, true, true, true,
                EstadoCumplimientoTema.TOTALMENTE_CUMPLIDO,
                "Articulación con investigación aplicada",
                true, true, null,
                true, false, true
        );

        SeguimientoClaseDto saved = saveCmd.execute(req);
        assertTrue(saved.interaccionSocial());
        assertFalse(saved.internacionalizacion());
        assertTrue(saved.investigacion());

        SeguimientoClase persisted = new SeguimientoClase();
        persisted.setId(105L);
        persisted.setMateriaCodigo("SIS-310");
        persisted.setCarreraCodigo("CARSIS");
        persisted.setDocenteCi("5188558");
        persisted.setFechaEjecucion(LocalDate.now());
        persisted.setTipoClase(TipoSesion.TEORICA);
        persisted.setComision("TA-01");
        persisted.setInteraccionSocial(true);
        persisted.setInternacionalizacion(false);
        persisted.setInvestigacion(true);

        AsignaturaRepository asignaturaRepository = org.mockito.Mockito.mock(AsignaturaRepository.class);
        when(asignaturaRepository.findByCodigo("SIS-310")).thenReturn(Optional.empty());
        when(this.seguimientoClaseRepository.findByMateriaCodigoOrderByFechaEjecucionAsc("SIS-310"))
                .thenReturn(List.of(persisted));
        when(this.seguimientoClaseRepository.getRecursosHistogramaByMateria("SIS-310"))
                .thenReturn(List.of());

        ScuGetMateriaAuditoriaCmd auditoriaCmd = new ScuGetMateriaAuditoriaCmd(
                this.seguimientoClaseRepository, asignaturaRepository, this.usuarioRepository);
        ResumenMateriaSeguimientoResponse auditRes = auditoriaCmd.execute("SIS-310", "2-2026");

        assertEquals(1, auditRes.sesiones().size());
        assertTrue(auditRes.sesiones().get(0).interaccionSocial());
        assertFalse(auditRes.sesiones().get(0).internacionalizacion());
        assertTrue(auditRes.sesiones().get(0).investigacion());
    }

    @Test
    void resumenAsistenciaDetectsConsecutiveAbsencesAndRecurringTardiness() {
        ScuGetAsistenciaResumenCmd cmd = new ScuGetAsistenciaResumenCmd(
                this.sesionRepository, this.estudianteRepository, this.parametroService, this.accionRepository);

        when(this.parametroService.resolveEffectiveConfig(any(), any())).thenReturn(
                ParametroConfiguracionDto.builder()
                        .asistenciaMinimaPct(new BigDecimal("80.00"))
                        .asistenciaAlertaPct(new BigDecimal("85.00"))
                        .faltasConsecutivasAlerta(3)
                        .build()
        );

        AsistenciaSesion s1 = sesion(1L, LocalDate.of(2026, 3, 2));
        AsistenciaSesion s2 = sesion(2L, LocalDate.of(2026, 3, 4));
        AsistenciaSesion s3 = sesion(3L, LocalDate.of(2026, 3, 6));
        AsistenciaSesion s4 = sesion(4L, LocalDate.of(2026, 3, 9));
        AsistenciaSesion s5 = sesion(5L, LocalDate.of(2026, 3, 11));
        AsistenciaSesion s6 = sesion(6L, LocalDate.of(2026, 3, 13));
        List<AsistenciaSesion> sesiones = List.of(s6, s5, s4, s3, s2, s1);

        when(this.sesionRepository.findByMateriaCodigoAndGestionCodigoOrderByFechaDesc("SIS-213", "2-2026"))
                .thenReturn(sesiones);

        // Est 1: P, P, P, F, F, F -> 3 trailing consecutive absences -> CRITICO
        List<AsistenciaEstudiante> marks = List.of(
                mark(1L, s1, "EST-01", "Alvarez Ana", EstadoAsistencia.PRESENTE),
                mark(2L, s2, "EST-01", "Alvarez Ana", EstadoAsistencia.PRESENTE),
                mark(3L, s3, "EST-01", "Alvarez Ana", EstadoAsistencia.PRESENTE),
                mark(4L, s4, "EST-01", "Alvarez Ana", EstadoAsistencia.FALTA),
                mark(5L, s5, "EST-01", "Alvarez Ana", EstadoAsistencia.FALTA),
                mark(6L, s6, "EST-01", "Alvarez Ana", EstadoAsistencia.FALTA),
                // Est 2: P, P, P, A, A, A -> 4.5 / 6 = 75% (<80% -> CRITICO) or let's check EST-03 for pure ATENCION:
                // Let's do EST-02: 6 marks, 3 A and 3 P? 4.5/6 = 75% CRITICO; wait for pure ATENCION we want pct >= 80%:
                //Wait 3 P + 3 A -> 75%. Let's add Est 2: A, A, A, P, P, P (same), or test Est 2 vs Est 3:
                // Wait in 6 sessions max, 3 atrasos + 3 presentes = 4.5/6 = 75%. Let's do Est 2 with 4 P + 2 F? No, Est 2: P,P,F,F,P,P -> 66.7%.
                // What about 80%+ with 3 atrasos? Needs at least 9 sessions, OR we put 10 sessions? Or test trailing=2 absences -> P,P,P,P,F,F? 4/6=66.7%.
                // Wait: P, P, A, A, A, P = 4.5/6 = 75% -> atrasosRecurrentes=true & CRITICO. What about ATENCION without <80%? 5 P + 1 F -> 5/6 = 83.33% (<85% alert!) -> ATENCION!
                mark(7L, s1, "EST-02", "Benitez Bruno", EstadoAsistencia.ATRASO),
                mark(8L, s2, "EST-02", "Benitez Bruno", EstadoAsistencia.ATRASO),
                mark(9L, s3, "EST-02", "Benitez Bruno", EstadoAsistencia.ATRASO),
                mark(10L, s4, "EST-02", "Benitez Bruno", EstadoAsistencia.PRESENTE),
                mark(11L, s5, "EST-02", "Benitez Bruno", EstadoAsistencia.PRESENTE),
                mark(12L, s6, "EST-02", "Benitez Bruno", EstadoAsistencia.PRESENTE),
                // Est 3: 5 P + 1 F -> 83.33% (cumple 80%, < 85% alerta -> ATENCION)
                mark(13L, s1, "EST-03", "Castro Carla", EstadoAsistencia.PRESENTE),
                mark(14L, s2, "EST-03", "Castro Carla", EstadoAsistencia.PRESENTE),
                mark(15L, s3, "EST-03", "Castro Carla", EstadoAsistencia.FALTA),
                mark(16L, s4, "EST-03", "Castro Carla", EstadoAsistencia.PRESENTE),
                mark(17L, s5, "EST-03", "Castro Carla", EstadoAsistencia.PRESENTE),
                mark(18L, s6, "EST-03", "Castro Carla", EstadoAsistencia.PRESENTE),
                // Est 4: all PRESENTE -> NORMAL
                mark(19L, s1, "EST-04", "Diaz Diego", EstadoAsistencia.PRESENTE),
                mark(20L, s2, "EST-04", "Diaz Diego", EstadoAsistencia.PRESENTE),
                mark(21L, s3, "EST-04", "Diaz Diego", EstadoAsistencia.PRESENTE),
                mark(22L, s4, "EST-04", "Diaz Diego", EstadoAsistencia.PRESENTE),
                mark(23L, s5, "EST-04", "Diaz Diego", EstadoAsistencia.PRESENTE),
                mark(24L, s6, "EST-04", "Diaz Diego", EstadoAsistencia.PRESENTE)
        );
        when(this.estudianteRepository.findByMateriaAndGestion("SIS-213", "2-2026")).thenReturn(marks);

        SeguimientoAccionEstudiante acc = new SeguimientoAccionEstudiante();
        acc.setEstudianteCodigo("EST-01");
        when(this.accionRepository.findByMateriaCodigoAndGestionCodigoOrderByCreadoEnDesc("SIS-213", "2-2026"))
                .thenReturn(List.of(acc));

        AsistenciaResumenDto resumen = cmd.execute("SIS-213", "2-2026");

        assertEquals(4, resumen.totalEstudiantesInscritos());
        assertEquals(3, resumen.estudiantesEnAlertaTempranaCount());
        assertEquals(1, resumen.estudiantesAtrasosRecurrentesCount());

        AsistenciaEstudianteResumenDto est1 = findStudent(resumen, "EST-01");
        assertEquals(3, est1.faltasConsecutivas());
        assertEquals("CRITICO", est1.nivelAlerta());
        assertEquals(1, est1.accionesCount());
        assertTrue(est1.motivoAlerta().contains("faltas consecutivas"));

        AsistenciaEstudianteResumenDto est2 = findStudent(resumen, "EST-02");
        assertTrue(est2.atrasosRecurrentes());
        assertEquals("CRITICO", est2.nivelAlerta());
        assertTrue(est2.motivoAlerta().contains("atrasos acumulados"));

        AsistenciaEstudianteResumenDto est3 = findStudent(resumen, "EST-03");
        assertTrue(est3.cumpleNormativa80Pct());
        assertEquals("ATENCION", est3.nivelAlerta());

        AsistenciaEstudianteResumenDto est4 = findStudent(resumen, "EST-04");
        assertEquals("NORMAL", est4.nivelAlerta());
        assertEquals("", est4.motivoAlerta());
    }

    @Test
    void accionEstudiantilServiceCreatesAndUpdatesStatus() {
        TenantContext.setTenantInfo(TenantInfo.builder()
                .userId(10L)
                .username("doc.101")
                .rol(RolUsuario.ROLE_DOCENTE)
                .build());

        Usuario doc = new Usuario();
        doc.setUsername("doc.101");
        doc.setNombres("Carlos");
        doc.setApellidos("Morales");
        when(this.usuarioRepository.findByUsername("doc.101")).thenReturn(Optional.of(doc));
        when(this.accionRepository.save(any(SeguimientoAccionEstudiante.class))).thenAnswer(inv -> {
            SeguimientoAccionEstudiante entity = inv.getArgument(0);
            if (entity.getId() == null) {
                entity.setId(55L);
            }
            return entity;
        });

        ScuAccionEstudiantilService service = new ScuAccionEstudiantilService(this.accionRepository, this.usuarioRepository);

        SeguimientoAccionEstudianteDto created = service.registrarAccion(new GuardarAccionEstudiantilRequest(
                "SIS-213", "Programación II", "CARSIS", "2-2026",
                "EST-01", "Ana Alvarez", "FALTAS_CONSECUTIVAS", "ENTREVISTA_APOYO",
                "Se conversó tras la tercera falta.", "ABIERTO"
        ));

        assertEquals(55L, created.id());
        assertEquals("Carlos Morales", created.registradoPorNombre());
        assertEquals("ROLE_DOCENTE", created.registradoPorRol());
        assertEquals("ABIERTO", created.estado());

        SeguimientoAccionEstudiante stored = new SeguimientoAccionEstudiante();
        stored.setId(55L);
        stored.setMateriaCodigo("SIS-213");
        stored.setEstudianteCodigo("EST-01");
        stored.setEstudianteNombre("Ana Alvarez");
        stored.setDetalle("Se conversó tras la tercera falta.");
        stored.setEstado("ABIERTO");
        when(this.accionRepository.findById(55L)).thenReturn(Optional.of(stored));

        SeguimientoAccionEstudianteDto updated = service.actualizarEstado(55L, "RESUELTO", "Retomó asistencia");
        assertEquals("RESUELTO", updated.estado());
        assertTrue(updated.detalle().contains("Retomó asistencia"));

        assertThrows(ScuException.class, () -> service.actualizarEstado(55L, "INVALIDO", null));
    }

    @Test
    void excelExportIncludesAlertasYSeguimientoSheet() throws Exception {
        ScuExportAsistenciaXlsxCmd exportCmd = new ScuExportAsistenciaXlsxCmd(
                this.sesionRepository, this.estudianteRepository, this.accionRepository);

        AsistenciaSesion s1 = sesion(1L, LocalDate.of(2026, 3, 2));
        AsistenciaSesion s2 = sesion(2L, LocalDate.of(2026, 3, 4));
        when(this.sesionRepository.findByMateriaCodigoAndGestionCodigoOrderByFechaDesc("SIS-213", "2-2026"))
                .thenReturn(new java.util.ArrayList<>(List.of(s2, s1)));
        when(this.estudianteRepository.findByMateriaAndGestion("SIS-213", "2-2026"))
                .thenReturn(List.of(
                        mark(1L, s1, "EST-01", "Ana Alvarez", EstadoAsistencia.FALTA),
                        mark(2L, s2, "EST-01", "Ana Alvarez", EstadoAsistencia.FALTA)
                ));
        when(this.accionRepository.findByMateriaCodigoAndGestionCodigoOrderByCreadoEnDesc("SIS-213", "2-2026"))
                .thenReturn(List.of());

        byte[] bytes = exportCmd.execute("SIS-213", "2-2026", "Ing. Carlos Morales");
        assertNotNull(bytes);
        assertTrue(bytes.length > 0);

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            assertEquals(2, wb.getNumberOfSheets());
            assertEquals("Asistencia Oficial", wb.getSheetName(0));
            assertEquals("Alertas y Seguimiento", wb.getSheetName(1));
        }
    }

    private static AsistenciaSesion sesion(Long id, LocalDate fecha) {
        AsistenciaSesion s = new AsistenciaSesion();
        s.setId(id);
        s.setMateriaCodigo("SIS-213");
        s.setMateriaNombre("Programación II");
        s.setGestionCodigo("2-2026");
        s.setFecha(fecha);
        s.setTipoClase("TEORICA");
        s.setComision("TA-01");
        return s;
    }

    private static AsistenciaEstudiante mark(
            Long id, AsistenciaSesion sesion, String cod, String nom, EstadoAsistencia estado) {
        AsistenciaEstudiante ae = new AsistenciaEstudiante();
        ae.setId(id);
        ae.setSesion(sesion);
        ae.setEstudianteCodigo(cod);
        ae.setEstudianteNombre(nom);
        ae.setCarreraCodigo("CARSIS");
        ae.setCarreraNombre("Ingeniería de Sistemas");
        ae.setEstado(estado);
        return ae;
    }

    private static AsistenciaEstudianteResumenDto findStudent(AsistenciaResumenDto resumen, String code) {
        return resumen.estudiantesResumen().stream()
                .filter(e -> code.equals(e.estudianteCodigo()))
                .findFirst()
                .orElseThrow();
    }
}
