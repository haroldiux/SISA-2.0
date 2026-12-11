package bo.edu.unitepc.sisa.service.command;

import bo.edu.unitepc.sisa.api.dto.SemaforoCarreraResponse;
import bo.edu.unitepc.sisa.api.dto.SemaforoCarreraResponse.SemaforoKpisDto;
import bo.edu.unitepc.sisa.api.dto.SemaforoCarreraResponse.SemaforoMateriaDto;
import bo.edu.unitepc.sisa.domain.enums.ColorSemaforo;
import bo.edu.unitepc.sisa.domain.model.Asignatura;
import bo.edu.unitepc.sisa.domain.model.Carrera;
import bo.edu.unitepc.sisa.domain.model.SeaCarrera;
import bo.edu.unitepc.sisa.domain.model.SeaMateria;
import bo.edu.unitepc.sisa.domain.repository.AsignaturaRepository;
import bo.edu.unitepc.sisa.domain.repository.CarreraRepository;
import bo.edu.unitepc.sisa.domain.repository.PlanDeClaseRepository;
import bo.edu.unitepc.sisa.domain.repository.SeaCarreraRepository;
import bo.edu.unitepc.sisa.domain.repository.SeaMateriaRepository;
import bo.edu.unitepc.sisa.domain.repository.SeguimientoClaseRepository;
import bo.edu.unitepc.sisa.domain.repository.projection.MateriaSeguimientoAggregation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Unit test suite for {@link ScuGetSemaforoCarreraCmd} using real repository mocks (zero hardcoded demo fallbacks).
 */
@ExtendWith(MockitoExtension.class)
class ScuGetSemaforoCarreraCmdTest {

    @Mock
    private SeguimientoClaseRepository seguimientoRepository;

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
    private bo.edu.unitepc.sisa.service.ParametroConfiguracionService parametroService;

    @InjectMocks
    private ScuGetSemaforoCarreraCmd cmd;

    private MateriaSeguimientoAggregation agg(String cod, long total, double pts, long ini, long des, long cie) {
        return new MateriaSeguimientoAggregation() {
            @Override public String getMateriaCodigo() { return cod; }
            @Override public Long getTotalSesionesRegistradas() { return total; }
            @Override public Double getPuntajeTotal() { return pts; }
            @Override public Long getCountInicio() { return ini; }
            @Override public Long getCountDesarrollo() { return des; }
            @Override public Long getCountCierre() { return cie; }
            @Override public Long getCountSaberes() { return total; }
            @Override public Long getCountInstrumentos() { return cie; }
            @Override public Long getCountConDificultad() { return 0L; }
        };
    }

    @BeforeEach
    void setUp() {
        Carrera mockCarrera = new Carrera();
        mockCarrera.setId(1L);
        mockCarrera.setCodigo("CARSIS");
        mockCarrera.setNombre("Ingeniería de Sistemas");

        Asignatura sis213 = new Asignatura(); sis213.setCodigo("SIS-213"); sis213.setNombre("Programación III"); sis213.setSemestre(3);
        Asignatura sis311 = new Asignatura(); sis311.setCodigo("SIS-311"); sis311.setNombre("Base de Datos I"); sis311.setSemestre(4);
        Asignatura mat101 = new Asignatura(); mat101.setCodigo("MAT-101"); mat101.setNombre("Cálculo I"); mat101.setSemestre(1);
        Asignatura sis412 = new Asignatura(); sis412.setCodigo("SIS-412"); sis412.setNombre("Sistemas Operativos"); sis412.setSemestre(5);

        lenient().when(parametroService.resolveEffectiveConfig(any(), any())).thenReturn(
                bo.edu.unitepc.sisa.api.dto.ParametroConfiguracionDto.builder()
                        .asistenciaMinimaPct(new BigDecimal("80.00"))
                        .semaforoVerdePct(new BigDecimal("-10.00"))
                        .semaforoAmarilloPct(new BigDecimal("-25.00"))
                        .build()
        );

        lenient().when(carreraRepository.findByCodigo("CARSIS")).thenReturn(Optional.of(mockCarrera));
        lenient().when(carreraRepository.findByCodigo("SIS")).thenReturn(Optional.empty());
        lenient().when(asignaturaRepository.findByCarreraId(1L)).thenReturn(List.of(sis213, sis311, mat101, sis412));
        lenient().when(seaCarreraRepository.findByCodigo(anyString())).thenReturn(Collections.emptyList());
        lenient().when(seaCarreraRepository.findFirstByCodigo(anyString())).thenReturn(Optional.empty());
        lenient().when(seaMateriaRepository.findByCarreraId(anyString())).thenReturn(Collections.emptyList());
        lenient().when(seguimientoRepository.findByCarreraCodigoIgnoreCaseOrderByFechaEjecucionDesc(anyString()))
                .thenReturn(Collections.emptyList());
        lenient().when(seguimientoRepository.aggregateByCarrera("CARSIS")).thenReturn(List.of(
                agg("SIS-213", 22L, 21.5, 22L, 21L, 20L),
                agg("SIS-311", 18L, 17.0, 18L, 17L, 15L),
                agg("MAT-101", 12L, 11.0, 11L, 10L, 8L)
        ));
        lenient().when(planDeClaseRepository.countPlanesGroupedByCodigos(any())).thenReturn(List.of(
                new Object[]{"SIS-213", 22L},
                new Object[]{"SIS-311", 18L},
                new Object[]{"MAT-101", 12L}
        ));
    }

    @Test
    @DisplayName("Caso 1: SIS-213 con seguimiento real debe clasificarse como VERDE")
    void testExecute_Verde_MateriaAlDia() {
        SemaforoCarreraResponse response = cmd.execute("CARSIS", "2-2026", 13);

        assertNotNull(response);
        assertEquals("CARSIS", response.carreraCodigo());
        assertEquals("Ingeniería de Sistemas", response.carreraNombre());
        assertEquals(13, response.semanaCorte());
        assertEquals(new BigDecimal("65.00"), response.avancePlaneadoGlobal());

        SemaforoMateriaDto sis213 = response.materias().stream()
                .filter(m -> "SIS-213".equalsIgnoreCase(m.materiaCodigo()))
                .findFirst()
                .orElse(null);

        assertNotNull(sis213);
        assertTrue(sis213.tienePlanClase());
        assertEquals(ColorSemaforo.VERDE, sis213.colorSemaforo());
        assertEquals(new BigDecimal("59.72"), sis213.avanceRealPorcentaje());
        assertEquals(new BigDecimal("-5.28"), sis213.diferenciaPorcentaje());
    }

    @Test
    @DisplayName("Caso 2: SIS-311 debe clasificarse como AMARILLO (-25% <= delta < -10%)")
    void testExecute_Amarillo_MateriaRiesgoModerado() {
        SemaforoCarreraResponse response = cmd.execute("CARSIS", "2-2026", 13);

        SemaforoMateriaDto sis311 = response.materias().stream()
                .filter(m -> "SIS-311".equalsIgnoreCase(m.materiaCodigo()))
                .findFirst()
                .orElseThrow();

        assertTrue(sis311.tienePlanClase());
        assertEquals(ColorSemaforo.AMARILLO, sis311.colorSemaforo());
        assertEquals(new BigDecimal("47.22"), sis311.avanceRealPorcentaje());
        assertEquals(new BigDecimal("-17.78"), sis311.diferenciaPorcentaje());
    }

    @Test
    @DisplayName("Caso 3: MAT-101 debe clasificarse como ROJO por desfase grave")
    void testExecute_Rojo_DesfaseGrave() {
        SemaforoCarreraResponse response = cmd.execute("CARSIS", "2-2026", 13);

        SemaforoMateriaDto mat101 = response.materias().stream()
                .filter(m -> "MAT-101".equalsIgnoreCase(m.materiaCodigo()))
                .findFirst()
                .orElseThrow();

        assertTrue(mat101.tienePlanClase());
        assertEquals(ColorSemaforo.ROJO, mat101.colorSemaforo());
        assertEquals(new BigDecimal("30.56"), mat101.avanceRealPorcentaje());
        assertEquals(new BigDecimal("-34.44"), mat101.diferenciaPorcentaje());
    }

    @Test
    @DisplayName("Caso 4: SIS-412 sin planes ni seguimientos debe clasificarse como ROJO (0% real, sin datos inventados)")
    void testExecute_Rojo_PenalizacionSinPlanDeClase() {
        SemaforoCarreraResponse response = cmd.execute("CARSIS", "2-2026", 13);

        SemaforoMateriaDto sis412 = response.materias().stream()
                .filter(m -> "SIS-412".equalsIgnoreCase(m.materiaCodigo()))
                .findFirst()
                .orElseThrow();

        assertFalse(sis412.tienePlanClase());
        assertEquals(0, sis412.totalPlanesRegistrados());
        assertEquals(0, sis412.totalSesionesRegistradas());
        assertEquals(ColorSemaforo.ROJO, sis412.colorSemaforo());
        assertEquals("Penalización crítica: Asignatura sin Plan de Clase registrado", sis412.motivoAlerta());
    }

    @Test
    @DisplayName("Caso 5: KPIs consolidados reales sin datos ficticios")
    void testExecute_KpisConsolidadosCarrera() {
        SemaforoCarreraResponse response = cmd.execute("CARSIS", "2-2026", 13);
        SemaforoKpisDto kpis = response.kpis();

        assertEquals(4, kpis.totalMaterias());
        assertEquals(1, kpis.materiasAlDiaVerde());
        assertEquals(1, kpis.materiasAtencionAmarillo());
        assertEquals(2, kpis.materiasCriticoRojo());
        assertEquals(1, kpis.materiasSinPlanClase());
        assertEquals(new BigDecimal("34.38"), kpis.avanceRealPromedioPorcentaje());
    }

    @Test
    @DisplayName("Caso 6: Semana de corte personalizada")
    void testExecute_SemanaCortePersonalizada() {
        SemaforoCarreraResponse response = cmd.execute("CARSIS", "2-2026", 10);
        assertEquals(10, response.semanaCorte());
        assertEquals(new BigDecimal("50.00"), response.avancePlaneadoGlobal());
    }

    @Test
    @DisplayName("Caso 7: Materia sin seguimiento real reporta cero en BD vacía")
    void testExecute_MateriaSinSeguimientoReportaCeroReal() {
        when(seguimientoRepository.aggregateByCarrera("CARSIS")).thenReturn(Collections.emptyList());
        when(planDeClaseRepository.countPlanesGroupedByCodigos(any())).thenReturn(Collections.emptyList());

        SemaforoCarreraResponse response = cmd.execute("CARSIS", "2-2026", 13);
        assertEquals(new BigDecimal("0.00"), response.kpis().avanceRealPromedioPorcentaje());
        assertTrue(response.materias().stream().allMatch(m -> m.totalSesionesRegistradas() == 0));
    }

    @Test
    @DisplayName("Caso 8: Filtro estricto por carrera SEA")
    void testExecute_FiltroEstrictoPorCarreraSea() {
        Carrera mockMed = new Carrera();
        mockMed.setCodigo("CARMED");
        mockMed.setNombre("Medicina Humana");
        when(carreraRepository.findByCodigo("CARMED")).thenReturn(Optional.of(mockMed));
        when(seguimientoRepository.aggregateByCarrera("CARMED")).thenReturn(Collections.emptyList());

        SeaCarrera seaMed = new SeaCarrera("sea-med-1", "CARMED", "Medicina Humana", "CBA");
        when(seaCarreraRepository.findByCodigo("CARMED")).thenReturn(List.of(seaMed));

        SeaMateria med101 = new SeaMateria("m-1", "MED-101", "Anatomía Humana I", (short) 1, "syl-med-1", "sea-med-1");
        when(seaMateriaRepository.findByCarreraId("sea-med-1")).thenReturn(List.of(med101));

        SemaforoCarreraResponse response = cmd.execute("CARMED", "2-2026", 13);

        verify(seaMateriaRepository, never()).findAll();
        verify(seaMateriaRepository).findByCarreraId("sea-med-1");
        assertEquals(1, response.materias().size());
        assertEquals("MED-101", response.materias().get(0).materiaCodigo());
    }

    @Test
    @DisplayName("Caso 9: Conteo de temas finalizados vs temas con banco de preguntas cargado en Semáforo")
    void testExecute_ConteoTemasFinalizadosYPreguntas() {
        bo.edu.unitepc.sisa.domain.model.SeguimientoClase segConPreg = new bo.edu.unitepc.sisa.domain.model.SeguimientoClase();
        segConPreg.setMateriaCodigo("SIS-213");
        segConPreg.setCarreraCodigo("CARSIS");
        segConPreg.setDocenteCi("4892104");
        segConPreg.setTipoClase(bo.edu.unitepc.sisa.domain.enums.TipoSesion.TEORICA);
        segConPreg.setComision("TA-01");
        segConPreg.setTemaFinalizado(true);
        segConPreg.setPreguntasArchivoNombre("preguntas_u1.pdf");

        bo.edu.unitepc.sisa.domain.model.SeguimientoClase segSinPreg = new bo.edu.unitepc.sisa.domain.model.SeguimientoClase();
        segSinPreg.setMateriaCodigo("SIS-213");
        segSinPreg.setCarreraCodigo("CARSIS");
        segSinPreg.setDocenteCi("4892104");
        segSinPreg.setTipoClase(bo.edu.unitepc.sisa.domain.enums.TipoSesion.TEORICA);
        segSinPreg.setComision("TA-01");
        segSinPreg.setTemaFinalizado(true);

        when(seguimientoRepository.findByCarreraCodigoIgnoreCaseOrderByFechaEjecucionDesc("CARSIS"))
                .thenReturn(List.of(segConPreg, segSinPreg));

        SemaforoCarreraResponse response = cmd.execute("CARSIS", "2-2026", 13);
        SemaforoMateriaDto sis213 = response.materias().stream()
                .filter(m -> "SIS-213".equalsIgnoreCase(m.materiaCodigo()))
                .findFirst()
                .orElseThrow();

        assertEquals(2, sis213.temasFinalizadosCount());
        assertEquals(1, sis213.temasConPreguntasCount());
    }
}
