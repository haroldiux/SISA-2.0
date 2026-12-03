package bo.edu.unitepc.sisa;

import bo.edu.unitepc.sisa.api.dto.AsistenciaCarreraReporteDto;
import bo.edu.unitepc.sisa.api.dto.AsistenciaCarreraReporteDto.AsistenciaMateriaSupervisionDto;
import bo.edu.unitepc.sisa.api.dto.ParametroConfiguracionDto;
import bo.edu.unitepc.sisa.domain.enums.EstadoAsistencia;
import bo.edu.unitepc.sisa.domain.enums.EstadoPlanificacion;
import bo.edu.unitepc.sisa.domain.enums.HitoEvaluativo;
import bo.edu.unitepc.sisa.domain.enums.InstrumentoEvaluacion;
import bo.edu.unitepc.sisa.domain.enums.RolUsuario;
import bo.edu.unitepc.sisa.domain.enums.TipoMomentoPedagogico;
import bo.edu.unitepc.sisa.domain.enums.TipoSesion;
import bo.edu.unitepc.sisa.domain.model.*;
import bo.edu.unitepc.sisa.domain.repository.*;
import bo.edu.unitepc.sisa.infrastructure.gateway.UnitepcGatewayClient;
import bo.edu.unitepc.sisa.infrastructure.security.TenantContext;
import bo.edu.unitepc.sisa.infrastructure.security.TenantInfo;
import bo.edu.unitepc.sisa.service.ParametroConfiguracionService;
import bo.edu.unitepc.sisa.service.ScuGrupoCatalogService;
import bo.edu.unitepc.sisa.service.ScuReportesService;
import bo.edu.unitepc.sisa.service.command.ScuGetAsistenciaCarreraCmd;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ScuReportesMultiDocenteYAlcanceTest {

    @Mock private UnitepcGatewayClient gatewayClient;
    @Mock private SedeRepository sedeRepository;
    @Mock private CarreraRepository carreraRepository;
    @Mock private AsignaturaRepository asignaturaRepository;
    @Mock private SeaCarreraRepository seaCarreraRepository;
    @Mock private SeaMateriaRepository seaMateriaRepository;
    @Mock private SeaGrupoRepository seaGrupoRepository;
    @Mock private UsuarioRepository usuarioRepository;
    @Mock private AsistenciaSesionRepository asistenciaSesionRepository;
    @Mock private AsistenciaEstudianteRepository asistenciaEstudianteRepository;
    @Mock private SeguimientoClaseRepository seguimientoClaseRepository;
    @Mock private PacRepository pacRepository;
    @Mock private SesionMatriz7Repository sesionMatriz7Repository;
    @Mock private SeguimientoAccionCarreraRepository accionCarreraRepository;
    @Mock private SeguimientoAccionEstudianteRepository accionEstudianteRepository;
    @Mock private ParametroConfiguracionService parametroService;

    private ScuGrupoCatalogService grupoCatalogService;
    private ScuGetAsistenciaCarreraCmd asistenciaCarreraCmd;
    private ScuReportesService reportesService;

    @BeforeEach
    void setup() {
        TenantContext.clear();
        lenient().when(this.parametroService.resolveEffectiveConfig(any(), any())).thenReturn(
                ParametroConfiguracionDto.builder()
                        .asistenciaMinimaPct(new BigDecimal("80.00"))
                        .asistenciaAlertaPct(new BigDecimal("85.00"))
                        .faltasConsecutivasAlerta(3)
                        .horasGraciaRegistroDocente(24)
                        .build()
        );
        lenient().when(this.gatewayClient.getGroups(any(), any(), any(), any())).thenReturn(Collections.emptyList());

        this.grupoCatalogService = new ScuGrupoCatalogService(
                this.gatewayClient, this.sedeRepository, this.carreraRepository, this.asignaturaRepository,
                this.seaCarreraRepository, this.seaMateriaRepository, this.seaGrupoRepository, this.usuarioRepository
        );
        this.asistenciaCarreraCmd = new ScuGetAsistenciaCarreraCmd(
                this.asistenciaSesionRepository, this.asistenciaEstudianteRepository,
                this.carreraRepository, this.asignaturaRepository, this.seaCarreraRepository,
                this.seaMateriaRepository, this.parametroService, this.accionEstudianteRepository,
                this.grupoCatalogService
        );
        this.reportesService = new ScuReportesService(
                this.grupoCatalogService, this.asistenciaSesionRepository, this.asistenciaEstudianteRepository,
                this.seguimientoClaseRepository, this.pacRepository, this.sesionMatriz7Repository,
                this.accionCarreraRepository, this.accionEstudianteRepository, this.parametroService, this.usuarioRepository
        );
    }

    @AfterEach
    void teardown() {
        TenantContext.clear();
    }

    @Test
    void multiDocenteTeoriaYPracticaSeSeparanPorDocenteYNoInventanDatosVacios() {
        Sede cbb = new Sede("CBB", "Sede Central Cochabamba", "Cochabamba");
        cbb.setId(1L);
        when(this.sedeRepository.findById(1L)).thenReturn(Optional.of(cbb));

        Carrera carMed = new Carrera(); carMed.setId(5L); carMed.setCodigo("CARMED"); carMed.setNombre("Medicina Humana");
        Usuario dirMed = new Usuario(); dirMed.setUsername("dir.med"); dirMed.setRol(RolUsuario.ROLE_DIR_CARRERA); dirMed.setSede(cbb);
        UsuarioAsignacionAcademica asigMed = new UsuarioAsignacionAcademica(); asigMed.setCarrera(carMed); asigMed.setSede(cbb);
        dirMed.setAsignacionesAcademicas(List.of(asigMed));

        TenantContext.setTenantInfo(TenantInfo.builder()
                .userId(30L).username("dir.med").rol(RolUsuario.ROLE_DIR_CARRERA).sedeId(1L).build());
        when(this.usuarioRepository.findByUsername("dir.med")).thenReturn(Optional.of(dirMed));

        SeaCarrera seaMed = new SeaCarrera("sc-med", "CARMED", "Medicina Humana", "CBB");
        when(this.seaCarreraRepository.findAll()).thenReturn(List.of(seaMed));
        when(this.seaCarreraRepository.findFirstByCodigo("CARMED")).thenReturn(Optional.of(seaMed));

        SeaMateria cirugia = new SeaMateria("m-cir", "MED-301", "CIRUGIA I", (short) 5, "syl-cir", "sc-med");
        SeaMateria fisio = new SeaMateria("m-fis", "MED-201", "FISIOLOGIA", (short) 3, "syl-fis", "sc-med");
        when(this.seaMateriaRepository.findAll()).thenReturn(List.of(cirugia, fisio));

        // Cirugía tiene 2 docentes distintos: José (TA-01) y Christian (P-01). Fisiología tiene 1 docente sin asistencias.
        SeaGrupo gTa = new SeaGrupo("g1", "TA-01", "TA", "Dr. Jose Orellana", "6554204", "LU 08:00-10:00", "A1", "FLORIDA", "m-cir");
        SeaGrupo gPr = new SeaGrupo("g2", "P-01", "PR", "Dr. Christian Ramirez", "5559505", "MI 14:00-16:00", "LAB1", "FLORIDA", "m-cir");
        SeaGrupo gFis = new SeaGrupo("g3", "TA-01", "TA", "Dra. Ana Torrico", "7001122", "MA 09:00-11:00", "A2", "FLORIDA", "m-fis");
        when(this.seaGrupoRepository.findAll()).thenReturn(List.of(gTa, gPr, gFis));

        // Solo se registró 1 sesión de asistencia en Teoría TA-01 de MED-301
        AsistenciaSesion sesTeo = new AsistenciaSesion();
        sesTeo.setId(10L);
        sesTeo.setMateriaCodigo("MED-301");
        sesTeo.setMateriaNombre("CIRUGIA I");
        sesTeo.setCarreraCodigo("CARMED");
        sesTeo.setFecha(LocalDate.now());
        sesTeo.setTipoClase("TEORICA");
        sesTeo.setComision("TA-01");
        sesTeo.setDocenteCi("6554204");
        sesTeo.setDocenteNombre("Dr. Jose Orellana");
        AsistenciaEstudiante est = new AsistenciaEstudiante();
        est.setEstudianteCodigo("EST-1");
        est.setEstudianteNombre("Alumno Test");
        est.setEstado(EstadoAsistencia.PRESENTE);
        sesTeo.addEstudiante(est);

        when(this.asistenciaSesionRepository.findAllWithEstudiantesByGestionCodigo("2-2026")).thenReturn(List.of(sesTeo));

        AsistenciaCarreraReporteDto rep = this.asistenciaCarreraCmd.execute("CARMED", "2-2026", 1L);

        assertEquals(2, rep.kpis().totalMaterias()); // MED-301 and MED-201
        assertEquals(1, rep.kpis().totalSesionesRegistradas()); // Exact count (no fake 15 sessions!)

        AsistenciaMateriaSupervisionDto filaTeo = rep.materias().stream()
                .filter(m -> "MED-301".equals(m.materiaCodigo()) && "TA-01".equals(m.comision()))
                .findFirst().orElseThrow();
        AsistenciaMateriaSupervisionDto filaPra = rep.materias().stream()
                .filter(m -> "MED-301".equals(m.materiaCodigo()) && "P-01".equals(m.comision()))
                .findFirst().orElseThrow();
        AsistenciaMateriaSupervisionDto filaFis = rep.materias().stream()
                .filter(m -> "MED-201".equals(m.materiaCodigo()))
                .findFirst().orElseThrow();

        assertTrue(filaTeo.multiDocenteMateria());
        assertEquals("MULTI_DOCENTE_TEO_PRAC", filaTeo.modoDocenciaMateria());
        assertEquals("Dr. Jose Orellana", filaTeo.docenteNombre());
        assertEquals(1, filaTeo.totalSesionesRegistradas());
        assertEquals(100.0, filaTeo.porcentajeAsistencia());

        assertEquals("Dr. Christian Ramirez", filaPra.docenteNombre());
        assertEquals(0, filaPra.totalSesionesRegistradas()); // Practice must NOT inherit Theory session!
        assertEquals("SIN_REGISTRO", filaPra.estadoPlazo());

        assertFalse(filaFis.multiDocenteMateria());
        assertEquals("UNICO_DOCENTE", filaFis.modoDocenciaMateria());
        assertEquals(0, filaFis.totalSesionesRegistradas());
        assertEquals(0.0, filaFis.porcentajeAsistencia());
    }

    @Test
    void sesionDetalleJalaPlanificacionTeoricaParaTaYPlanificacionPracticaParaP() {
        Sede cbb = new Sede("CBB", "Cochabamba", "Cochabamba");
        cbb.setId(1L);
        when(this.sedeRepository.findById(1L)).thenReturn(Optional.of(cbb));

        TenantContext.setTenantInfo(TenantInfo.builder()
                .userId(50L).username("dir.acad").rol(RolUsuario.ROLE_DIR_ACADEMICA).sedeId(1L).build());

        Pac pacTeo = new Pac();
        pacTeo.setId(1L);
        pacTeo.setPacType("TEORICO");
        pacTeo.setEstado(EstadoPlanificacion.APROBADO);
        pacTeo.setMateriaCodigo("SIS-213");

        SesionMatriz7 sesMatTeo = new SesionMatriz7();
        sesMatTeo.setId(11L);
        sesMatTeo.setPac(pacTeo);
        sesMatTeo.setSemana(3);
        sesMatTeo.setNroSesion(5);
        sesMatTeo.setFechaProgramada(LocalDate.of(2026, 9, 10));
        sesMatTeo.setTipoSesion(TipoSesion.TEORICA);
        sesMatTeo.setUnidadTematica("Unidad 2: Herencia y Polimorfismo");
        sesMatTeo.setContenidoEspecifico("Clases abstractas e interfaces");
        sesMatTeo.setSaberConceptual("Polimorfismo dinámico");
        sesMatTeo.setSaberProcedimental("Modelado UML");
        sesMatTeo.setSaberActitudinal("Claridad de diseño");
        sesMatTeo.setCriterioDesempeno("Aplica interfaces");
        sesMatTeo.setEvidenciaAprendizaje("Diagrama");
        sesMatTeo.setInstrumentoEvaluacion(InstrumentoEvaluacion.RUBRICA);
        sesMatTeo.setHitoEvaluativo(HitoEvaluativo.REGULAR);

        Pac pacPra = new Pac();
        pacPra.setId(2L);
        pacPra.setPacType("PRACTICO");
        pacPra.setEstado(EstadoPlanificacion.APROBADO);
        pacPra.setMateriaCodigo("SIS-213");

        SesionMatriz7 sesMatPra = new SesionMatriz7();
        sesMatPra.setId(22L);
        sesMatPra.setPac(pacPra);
        sesMatPra.setSemana(3);
        sesMatPra.setNroSesion(6);
        sesMatPra.setFechaProgramada(LocalDate.of(2026, 9, 11));
        sesMatPra.setTipoSesion(TipoSesion.PRACTICA);
        sesMatPra.setUnidadTematica("Práctica Lab 2: Polimorfismo en Java");
        sesMatPra.setContenidoEspecifico("Implementación de interfaces de pago en laboratorio");
        sesMatPra.setSaberConceptual("Sintaxis interfaces");
        sesMatPra.setSaberProcedimental("Codifica e integra pruebas");
        sesMatPra.setSaberActitudinal("Trabajo colaborativo");
        sesMatPra.setCriterioDesempeno("Ejecuta suite sin errores");
        sesMatPra.setEvidenciaAprendizaje("Repositorio compilado");
        sesMatPra.setInstrumentoEvaluacion(InstrumentoEvaluacion.LISTA_COTEJO);
        sesMatPra.setHitoEvaluativo(HitoEvaluativo.REGULAR);

        PlanDeClase planPra = new PlanDeClase();
        planPra.setObjetivoSesion("Implementar sistema polimórfico en laboratorio");
        planPra.setDuracionTotalMin(180);
        MomentoPedagogico mp = new MomentoPedagogico();
        mp.setTipoMomento(TipoMomentoPedagogico.DESARROLLO);
        mp.setDuracionMin(120);
        mp.setActividadesDocente("Guía ejercicio práctico");
        planPra.setMomentos(List.of(mp));
        sesMatPra.setPlanDeClase(planPra);

        when(this.pacRepository.findByAsignaturaCodigoIgnoreCase("SIS-213")).thenReturn(List.of(pacTeo, pacPra));
        when(this.sesionMatriz7Repository.findByPacIdOrderByNroSesionAsc(1L)).thenReturn(List.of(sesMatTeo));
        when(this.sesionMatriz7Repository.findByPacIdOrderByNroSesionAsc(2L)).thenReturn(List.of(sesMatPra));

        // 1. Consultar sesión TA-01 -> debe jalar Planificación Teórica
        Map<String, Object> detTeo = this.reportesService.getSesionDetalle(
                "SIS-213", null, null, null, LocalDate.of(2026, 9, 10),
                "TEORICA", "TA-01", null, "2-2026", 1L, null);
        assertEquals("PLANIFICACION_TEORICA", detTeo.get("planificacionTipoAplicado"));
        @SuppressWarnings("unchecked")
        Map<String, Object> spTeo = (Map<String, Object>) detTeo.get("sesionPlanificada");
        assertEquals("Unidad 2: Herencia y Polimorfismo", spTeo.get("unidadTematica"));

        // 2. Consultar sesión P-01 -> debe jalar Planificación Práctica + su PlanDeClase
        Map<String, Object> detPra = this.reportesService.getSesionDetalle(
                "SIS-213", null, null, null, LocalDate.of(2026, 9, 11),
                "PRACTICA", "P-01", null, "2-2026", 1L, null);
        assertEquals("PLANIFICACION_PRACTICA", detPra.get("planificacionTipoAplicado"));
        @SuppressWarnings("unchecked")
        Map<String, Object> spPra = (Map<String, Object>) detPra.get("sesionPlanificada");
        assertEquals("Práctica Lab 2: Polimorfismo en Java", spPra.get("unidadTematica"));
        assertEquals("Implementar sistema polimórfico en laboratorio", spPra.get("objetivoSesion"));
    }

    @Test
    void alcanceEstudiantePorRolLimitaADirCarreraYPermiteTodoADirAcademica() {
        Sede cbb = new Sede("CBB", "Sede Central Cochabamba", "Cochabamba");
        cbb.setId(1L);
        when(this.sedeRepository.findById(1L)).thenReturn(Optional.of(cbb));

        Carrera carSis = new Carrera(); carSis.setId(2L); carSis.setCodigo("CARSIS"); carSis.setNombre("Sistemas");
        Usuario dirSis = new Usuario(); dirSis.setUsername("dir.sis"); dirSis.setRol(RolUsuario.ROLE_DIR_CARRERA); dirSis.setSede(cbb);
        UsuarioAsignacionAcademica asigSis = new UsuarioAsignacionAcademica(); asigSis.setCarrera(carSis); asigSis.setSede(cbb);
        dirSis.setAsignacionesAcademicas(List.of(asigSis));

        AsistenciaSesion sSis = new AsistenciaSesion();
        sSis.setId(1L); sSis.setMateriaCodigo("SIS-213"); sSis.setMateriaNombre("Prog III");
        sSis.setCarreraCodigo("CARSIS"); sSis.setFecha(LocalDate.now()); sSis.setTipoClase("TEORICA"); sSis.setComision("TA-01");
        AsistenciaEstudiante aeSis = new AsistenciaEstudiante();
        aeSis.setEstudianteCodigo("EST-99"); aeSis.setEstudianteNombre("Laura Gomez"); aeSis.setCarreraCodigo("CARSIS");
        aeSis.setEstado(EstadoAsistencia.PRESENTE); aeSis.setSesion(sSis);

        AsistenciaSesion sMed = new AsistenciaSesion();
        sMed.setId(2L); sMed.setMateriaCodigo("MED-101"); sMed.setMateriaNombre("Anatomía");
        sMed.setCarreraCodigo("CARMED"); sMed.setFecha(LocalDate.now()); sMed.setTipoClase("PRACTICA"); sMed.setComision("P-01");
        AsistenciaEstudiante aeMed = new AsistenciaEstudiante();
        aeMed.setEstudianteCodigo("EST-99"); aeMed.setEstudianteNombre("Laura Gomez"); aeMed.setCarreraCodigo("CARMED");
        aeMed.setEstado(EstadoAsistencia.FALTA); aeMed.setSesion(sMed);

        when(this.asistenciaEstudianteRepository.findByEstudianteCodigoAndGestion("EST-99", "2-2026"))
                .thenReturn(List.of(aeSis, aeMed));

        // 1. Director de Sistemas solo ve SIS-213 y es bloqueado si pide CARMED explícitamente
        TenantContext.setTenantInfo(TenantInfo.builder()
                .userId(20L).username("dir.sis").rol(RolUsuario.ROLE_DIR_CARRERA).sedeId(1L).build());
        when(this.usuarioRepository.findByUsername("dir.sis")).thenReturn(Optional.of(dirSis));

        Map<String, Object> repDirSis = this.reportesService.getReporteEstudiante("EST-99", 1L, null, "2-2026");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> matsSis = (List<Map<String, Object>>) repDirSis.get("materias");
        assertEquals(1, matsSis.size());
        assertEquals("SIS-213", matsSis.get(0).get("materiaCodigo"));

        assertThrows(AccessDeniedException.class, () ->
                this.reportesService.getReporteEstudiante("EST-99", 1L, "CARMED", "2-2026"));

        // 2. Director Académico de Sede ve AMBAS materias (SIS-213 y MED-101)
        TenantContext.setTenantInfo(TenantInfo.builder()
                .userId(50L).username("dir.acad").rol(RolUsuario.ROLE_DIR_ACADEMICA).sedeId(1L).build());
        when(this.usuarioRepository.findByUsername("dir.acad")).thenReturn(Optional.empty());

        Map<String, Object> repDirAcad = this.reportesService.getReporteEstudiante("EST-99", 999L, null, "2-2026");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> matsAcad = (List<Map<String, Object>>) repDirAcad.get("materias");
        assertEquals(2, matsAcad.size());
    }
}
