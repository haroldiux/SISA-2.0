package bo.edu.unitepc.sisa.service;

import bo.edu.unitepc.sisa.domain.enums.EstadoGestion;
import bo.edu.unitepc.sisa.domain.enums.RolUsuario;
import bo.edu.unitepc.sisa.domain.model.*;
import bo.edu.unitepc.sisa.domain.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ScuTestDataSeederServiceTest {

    @Mock private SedeRepository sedeRepository;
    @Mock private CampusRepository campusRepository;
    @Mock private CarreraRepository carreraRepository;
    @Mock private AsignaturaRepository asignaturaRepository;
    @Mock private GestionRepository gestionRepository;
    @Mock private UsuarioRepository usuarioRepository;
    @Mock private AsignacionDocenteRepository asignacionDocenteRepository;
    @Mock private ProgramaAnaliticoRepository programaAnaliticoRepository;
    @Mock private PacRepository pacRepository;
    @Mock private PlanDeClaseRepository planDeClaseRepository;
    @Mock private SeguimientoClaseRepository seguimientoClaseRepository;
    @Mock private AsistenciaSesionRepository asistenciaSesionRepository;
    @Mock private SeguimientoAccionCarreraRepository accionCarreraRepository;
    @Mock private SeguimientoAccionEstudianteRepository accionEstudianteRepository;
    @Mock private AuditoriaInSituSeaRepository auditoriaInSituSeaRepository;
    @Mock private SeaCarreraRepository seaCarreraRepository;
    @Mock private SeaMateriaRepository seaMateriaRepository;
    @Mock private SeaGrupoRepository seaGrupoRepository;

    private ScuTestDataSeederService seederService;

    @BeforeEach
    void setUp() {
        this.seederService = new ScuTestDataSeederService(
                sedeRepository, campusRepository, carreraRepository, asignaturaRepository,
                gestionRepository, usuarioRepository, asignacionDocenteRepository,
                programaAnaliticoRepository, pacRepository, planDeClaseRepository,
                seguimientoClaseRepository, asistenciaSesionRepository, accionCarreraRepository,
                accionEstudianteRepository, auditoriaInSituSeaRepository,
                seaCarreraRepository, seaMateriaRepository, seaGrupoRepository
        );
    }

    @Test
    @DisplayName("Seeder uses real SEA subjects/groups and tags every generated entity with SEED_TAG")
    void shouldSeedRealSeaTargetsAndTagAllEntities() {
        Gestion g = new Gestion();
        g.setId(2L);
        g.setCodigo("2-2026");
        g.setEstado(EstadoGestion.EN_CURSO);
        when(gestionRepository.findByEstado(EstadoGestion.EN_CURSO)).thenReturn(List.of(g));

        Sede cbb = new Sede("CBB", "Sede Central Cochabamba", "Cochabamba");
        cbb.setId(1L);
        when(sedeRepository.findByCodigo("CBB")).thenReturn(Optional.of(cbb));

        Campus campus = new Campus();
        campus.setId(1L);
        campus.setSede(cbb);
        campus.setNombre("Juan Pablo II");
        when(campusRepository.findBySedeId(1L)).thenReturn(List.of(campus));

        Carrera car = new Carrera("CARSIS", "Ingeniería de Sistemas", "Ingeniería");
        car.setId(2L);
        when(carreraRepository.findByCodigo("CARSIS")).thenReturn(Optional.of(car));

        Usuario doc = new Usuario();
        doc.setId(10L);
        doc.setCi("3065087");
        doc.setNombres("Rosmery");
        doc.setApellidos("Luizaga");
        doc.syncRoles(RolUsuario.ROLE_DOCENTE, null);
        when(usuarioRepository.findByCi("3065087")).thenReturn(Optional.of(doc));

        SeaCarrera sc = new SeaCarrera("car-sis", "CARSIS", "Ingeniería de Sistemas", "CBA");
        SeaMateria sm = new SeaMateria("mat-1", "SIS-301", "Programación III", (short) 3, "mat-1", "car-sis");
        SeaGrupo sg = new SeaGrupo("grp-1", "TA-01", "TEORICA", "Rosmery Luizaga", "3065087", "Lun 08:00", "Aula 201", "Juan Pablo II", "mat-1");

        when(seaCarreraRepository.findAll()).thenReturn(List.of(sc));
        when(seaMateriaRepository.findAll()).thenReturn(List.of(sm));
        when(seaGrupoRepository.findAll()).thenReturn(List.of(sg));
        when(asignaturaRepository.findByCodigo(any())).thenReturn(Optional.empty());
        when(asignaturaRepository.save(any())).thenAnswer(inv -> {
            Asignatura a = inv.getArgument(0);
            a.setId(50L);
            return a;
        });
        when(asignacionDocenteRepository.save(any())).thenAnswer(inv -> {
            AsignacionDocente ad = inv.getArgument(0);
            assertEquals(ScuTestDataSeederService.SEED_TAG, ad.getSeedTag());
            ad.setId(60L);
            return ad;
        });
        when(pacRepository.save(any())).thenAnswer(inv -> {
            Pac p = inv.getArgument(0);
            assertEquals(ScuTestDataSeederService.SEED_TAG, p.getSeedTag());
            p.setId(70L);
            return p;
        });
        when(planDeClaseRepository.save(any())).thenAnswer(inv -> {
            PlanDeClase pc = inv.getArgument(0);
            assertEquals(ScuTestDataSeederService.SEED_TAG, pc.getSeedTag());
            return pc;
        });
        when(seguimientoClaseRepository.save(any())).thenAnswer(inv -> {
            SeguimientoClase seg = inv.getArgument(0);
            assertEquals(ScuTestDataSeederService.SEED_TAG, seg.getSeedTag());
            return seg;
        });
        when(asistenciaSesionRepository.save(any())).thenAnswer(inv -> {
            AsistenciaSesion as = inv.getArgument(0);
            assertEquals(ScuTestDataSeederService.SEED_TAG, as.getSeedTag());
            return as;
        });
        when(accionEstudianteRepository.save(any())).thenAnswer(inv -> {
            SeguimientoAccionEstudiante ae = inv.getArgument(0);
            assertEquals(ScuTestDataSeederService.SEED_TAG, ae.getSeedTag());
            return ae;
        });
        when(auditoriaInSituSeaRepository.save(any())).thenAnswer(inv -> {
            AuditoriaInSituSea aud = inv.getArgument(0);
            assertEquals(ScuTestDataSeederService.SEED_TAG, aud.getSeedTag());
            return aud;
        });

        Map<String, Object> result = seederService.ejecutar();

        assertEquals("seeded", result.get("status"));
        assertEquals(1, ((Number) result.get("materiasSembradas")).intValue());
        assertTrue(((Number) result.get("pacsCreados")).intValue() >= 1);
        assertTrue(((Number) result.get("seguimientosCreados")).intValue() >= 10);
        assertTrue(((Number) result.get("sesionesAsistenciaCreadas")).intValue() >= 1);
        assertTrue(((Number) result.get("accionesEstudiantilesCreadas")).intValue() >= 1);
        assertTrue(((Number) result.get("auditoriasInSituCreadas")).intValue() >= 1);
    }
}
