package bo.edu.unitepc.sisa;

import bo.edu.unitepc.sisa.api.response.ScuPacResponse;
import bo.edu.unitepc.sisa.domain.enums.EstadoGestion;
import bo.edu.unitepc.sisa.domain.enums.EstadoPlanificacion;
import bo.edu.unitepc.sisa.domain.enums.RolUsuario;
import bo.edu.unitepc.sisa.domain.model.AsignacionDocente;
import bo.edu.unitepc.sisa.domain.model.Asignatura;
import bo.edu.unitepc.sisa.domain.model.Campus;
import bo.edu.unitepc.sisa.domain.model.Carrera;
import bo.edu.unitepc.sisa.domain.model.Gestion;
import bo.edu.unitepc.sisa.domain.model.Pac;
import bo.edu.unitepc.sisa.domain.model.SesionMatriz7;
import bo.edu.unitepc.sisa.domain.model.Usuario;
import bo.edu.unitepc.sisa.domain.repository.AsignacionDocenteRepository;
import bo.edu.unitepc.sisa.domain.repository.AsignaturaRepository;
import bo.edu.unitepc.sisa.domain.repository.CampusRepository;
import bo.edu.unitepc.sisa.domain.repository.CarreraRepository;
import bo.edu.unitepc.sisa.domain.repository.GestionRepository;
import bo.edu.unitepc.sisa.domain.repository.PacRepository;
import bo.edu.unitepc.sisa.domain.repository.SeaMateriaRepository;
import bo.edu.unitepc.sisa.domain.repository.UsuarioRepository;
import bo.edu.unitepc.sisa.service.command.ScuGetPacByCarreraCmd;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for ScuGetPacByCarreraCmd career-scoped PAC retrieval, code resolution,
 * and resilient auto-provisioning fallback.
 *
 * @author GentleAI SISA Architecture Team
 */
@ExtendWith(MockitoExtension.class)
public class ScuGetPacByCarreraCmdTest {

    @Mock
    private PacRepository pacRepository;
    @Mock
    private CarreraRepository carreraRepository;
    @Mock
    private GestionRepository gestionRepository;
    @Mock
    private AsignacionDocenteRepository asignacionDocenteRepository;
    @Mock
    private AsignaturaRepository asignaturaRepository;
    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private CampusRepository campusRepository;
    @Mock
    private SeaMateriaRepository seaMateriaRepository;

    private ScuGetPacByCarreraCmd getPacByCarreraCmd;

    @BeforeEach
    void setUp() {
        this.getPacByCarreraCmd = new ScuGetPacByCarreraCmd(
                this.pacRepository,
                this.carreraRepository,
                this.gestionRepository,
                this.asignacionDocenteRepository,
                this.asignaturaRepository,
                this.usuarioRepository,
                this.campusRepository,
                this.seaMateriaRepository
        );
    }

    @Test
    @DisplayName("Should query PAC entities and map audit metadata and course info to ScuPacResponse")
    void shouldQueryPacsAndMapResponse() {
        Carrera carrera = new Carrera("SIS", "Ingeniería de Sistemas", "Facultad de Ingeniería");
        carrera.setId(2L);

        Asignatura asignatura = new Asignatura();
        asignatura.setId(101L);
        asignatura.setCodigo("SIS-213");
        asignatura.setNombre("Programación III");
        asignatura.setSemestre(3);

        Usuario docente = new Usuario();
        docente.setId(5L);
        docente.setNombres("Carlos");
        docente.setApellidos("Mendoza");
        docente.setCi("4859201");

        Usuario reviewer = new Usuario();
        reviewer.setId(2L);
        reviewer.setNombres("Mariana");
        reviewer.setApellidos("Rios Vargas");

        AsignacionDocente asig = new AsignacionDocente();
        asig.setId(50L);
        asig.setCarrera(carrera);
        asig.setAsignatura(asignatura);
        asig.setDocente(docente);

        Pac pac = new Pac();
        pac.setId(142L);
        pac.setAsignacion(asig);
        pac.setEstado(EstadoPlanificacion.ENVIADO_REVISION);
        pac.setObservacionesRevision("Revisión preliminar conforme");
        pac.setRevisadoPor(reviewer);
        pac.setRevisadoEn(OffsetDateTime.now());

        SesionMatriz7 s1 = new SesionMatriz7();
        s1.setId(1L);
        s1.setSemana(1);
        s1.setNroSesion(1);
        pac.addSesion(s1);

        when(this.pacRepository.findByCarreraAndGestion(2L, 1L))
                .thenReturn(List.of(pac));

        List<ScuPacResponse> responses = this.getPacByCarreraCmd.execute(2L, 1L);

        assertNotNull(responses);
        assertEquals(1, responses.size());
        ScuPacResponse resp = responses.get(0);
        assertEquals(142L, resp.getId());
        assertEquals(50L, resp.getAsignacionId());
        assertEquals("SIS-213", resp.getCodigoAsignatura());
        assertEquals("Programación III", resp.getNombreAsignatura());
        assertEquals(3, resp.getSemestre());
        assertEquals(5L, resp.getDocenteId());
        assertEquals("Carlos Mendoza", resp.getDocenteNombre());
        assertEquals("4859201", resp.getDocenteCi());
        assertEquals(EstadoPlanificacion.ENVIADO_REVISION, resp.getEstado());
        assertEquals(2L, resp.getRevisadoPorId());
        assertEquals("Mariana Rios Vargas", resp.getRevisadoPorNombre());
        assertNotNull(resp.getRevisadoEn());
        assertEquals("Revisión preliminar conforme", resp.getObservacionesRevision());
        assertEquals(1, resp.getMatriz7Count());
    }

    @Test
    @DisplayName("Should resolve string career code CARSIS and default null gestion to active term")
    void shouldResolveStringCareerAndDefaultGestion() {
        Carrera carrera = new Carrera("SIS", "Ingeniería de Sistemas", "Facultad de Ingeniería");
        carrera.setId(2L);
        when(this.carreraRepository.findByCodigo(anyString()))
                .thenAnswer(inv -> "SIS".equals(inv.getArgument(0)) ? Optional.of(carrera) : Optional.empty());

        Gestion gestionActiva = new Gestion();
        gestionActiva.setId(1L);
        gestionActiva.setCodigo("2-2026");
        gestionActiva.setEstado(EstadoGestion.EN_CURSO);
        when(this.gestionRepository.findByEstado(EstadoGestion.EN_CURSO))
                .thenReturn(List.of(gestionActiva));

        when(this.pacRepository.findByCarreraAndGestion(2L, 1L))
                .thenReturn(Collections.emptyList());
        when(this.pacRepository.findByCarreraCodigoInIgnoreCase(anyList()))
                .thenReturn(Collections.emptyList());

        List<ScuPacResponse> responses = this.getPacByCarreraCmd.execute("CARSIS", null);

        assertNotNull(responses);
        assertTrue(responses.isEmpty());
        verify(this.pacRepository).findByCarreraAndGestion(2L, 1L);
        verify(this.pacRepository, never()).save(any(Pac.class));
    }

    @Test
    @DisplayName("Should NEVER auto-provision synthetic PACs when career assignments have no PAC")
    void shouldReturnEmptyWithoutSyntheticAutoProvisionWhenNoPacExists() {
        when(this.pacRepository.findByCarreraAndGestion(2L, 1L))
                .thenReturn(Collections.emptyList());
        when(this.carreraRepository.findById(2L)).thenReturn(Optional.empty());

        List<ScuPacResponse> responses = this.getPacByCarreraCmd.execute(2L, 1L);

        assertNotNull(responses);
        assertTrue(responses.isEmpty());
        verify(this.pacRepository, never()).save(any(Pac.class));
        verify(this.asignacionDocenteRepository, never()).save(any(AsignacionDocente.class));
    }

    @Test
    @DisplayName("Should include V18 SEA standalone PACs mapped by carreraCodigo and materiaCodigo")
    void shouldIncludeStandaloneSeaPacsByCarreraCodigo() {
        Carrera carrera = new Carrera("CARSIS", "Ingeniería de Sistemas", "Facultad de Ingeniería");
        carrera.setId(2L);
        when(this.carreraRepository.findByCodigo("CARSIS")).thenReturn(Optional.of(carrera));

        Pac seaPac = new Pac();
        seaPac.setId(901L);
        seaPac.setCarreraCodigo("CARSIS");
        seaPac.setMateriaCodigo("SIS-301");
        seaPac.setDocenteCi("3065087");
        seaPac.setPacType("PRACTICO");
        seaPac.setEstado(EstadoPlanificacion.APROBADO);
        seaPac.getSeccionesIdentificacion().put("asignatura", "Programación III");
        seaPac.getSeccionesIdentificacion().put("docente", "Rosmery Luizaga");

        when(this.pacRepository.findByCarreraAndGestion(2L, 1L)).thenReturn(Collections.emptyList());
        when(this.pacRepository.findByCarreraCodigoInIgnoreCase(List.of("CARSIS", "SIS")))
                .thenReturn(List.of(seaPac));

        List<ScuPacResponse> responses = this.getPacByCarreraCmd.execute("CARSIS", 1L);

        assertEquals(1, responses.size());
        ScuPacResponse resp = responses.get(0);
        assertEquals("SIS-301", resp.getCodigoAsignatura());
        assertEquals("Programación III", resp.getNombreAsignatura());
        assertEquals("PRACTICO", resp.getPacType());
        assertEquals("3065087", resp.getDocenteCi());
        assertEquals("Rosmery Luizaga", resp.getDocenteNombre());
        assertEquals(EstadoPlanificacion.APROBADO, resp.getEstado());
    }
}
