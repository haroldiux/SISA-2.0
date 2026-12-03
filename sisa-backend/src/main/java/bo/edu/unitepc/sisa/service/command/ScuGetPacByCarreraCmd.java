package bo.edu.unitepc.sisa.service.command;

import bo.edu.unitepc.sisa.api.request.ScuSesionMatriz7Dto;
import bo.edu.unitepc.sisa.api.response.ScuPacResponse;
import bo.edu.unitepc.sisa.domain.enums.EstadoGestion;
import bo.edu.unitepc.sisa.domain.enums.EstadoPlanificacion;
import bo.edu.unitepc.sisa.domain.enums.HitoEvaluativo;
import bo.edu.unitepc.sisa.domain.enums.InstrumentoEvaluacion;
import bo.edu.unitepc.sisa.domain.enums.RolUsuario;
import bo.edu.unitepc.sisa.domain.enums.TipoPeriodo;
import bo.edu.unitepc.sisa.domain.enums.TipoSesion;
import bo.edu.unitepc.sisa.domain.enums.TurnoClase;
import bo.edu.unitepc.sisa.domain.model.*;
import bo.edu.unitepc.sisa.domain.repository.*;
import bo.edu.unitepc.sisa.service.ScuAccionCarreraService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Command for querying real persisted PAC planning status across a career and academic term.
 * Never mutates the database or generates fake provisional PACs on read.
 *
 * @author GentleAI SISA Architecture Team
 */
@Service
public class ScuGetPacByCarreraCmd {

    private static final Logger log = LoggerFactory.getLogger(ScuGetPacByCarreraCmd.class);

    private final PacRepository pacRepository;
    private final CarreraRepository carreraRepository;
    private final GestionRepository gestionRepository;
    private final AsignacionDocenteRepository asignacionDocenteRepository;
    private final AsignaturaRepository asignaturaRepository;
    private final UsuarioRepository usuarioRepository;
    private final CampusRepository campusRepository;
    private final SeaMateriaRepository seaMateriaRepository;

    @Autowired(required = false)
    private SeaGrupoRepository seaGrupoRepository;

    @Autowired(required = false)
    private SeaCarreraRepository seaCarreraRepository;

    public ScuGetPacByCarreraCmd(
            PacRepository pacRepository,
            CarreraRepository carreraRepository,
            GestionRepository gestionRepository,
            AsignacionDocenteRepository asignacionDocenteRepository,
            AsignaturaRepository asignaturaRepository,
            UsuarioRepository usuarioRepository,
            CampusRepository campusRepository,
            SeaMateriaRepository seaMateriaRepository) {
        this.pacRepository = pacRepository;
        this.carreraRepository = carreraRepository;
        this.gestionRepository = gestionRepository;
        this.asignacionDocenteRepository = asignacionDocenteRepository;
        this.asignaturaRepository = asignaturaRepository;
        this.usuarioRepository = usuarioRepository;
        this.campusRepository = campusRepository;
        this.seaMateriaRepository = seaMateriaRepository;
    }

    /**
     * Resolves career ID/code and queries real persisted PACs for the specified career and term.
     */
    @Transactional(readOnly = true)
    public List<ScuPacResponse> execute(String carreraParam, Long gestionId) {
        Long carreraId = resolveCarreraId(carreraParam);
        Long effectiveGestionId = resolveEffectiveGestionId(gestionId);

        Map<Long, Pac> uniquePacs = new LinkedHashMap<>();
        if (carreraId != null && effectiveGestionId != null) {
            List<Pac> byAsig = this.pacRepository.findByCarreraAndGestion(carreraId, effectiveGestionId);
            if (byAsig != null) {
                for (Pac p : byAsig) {
                    if (p.getId() != null) uniquePacs.put(p.getId(), p);
                }
            }
        }

        if (carreraParam != null && !carreraParam.isBlank()) {
            List<String> codes = ScuAccionCarreraService.resolveCarreraCodes(carreraParam);
            List<Pac> byCareerCode = this.pacRepository.findByCarreraCodigoInIgnoreCase(codes);
            if (byCareerCode != null) {
                for (Pac p : byCareerCode) {
                    if (p.getId() != null) uniquePacs.putIfAbsent(p.getId(), p);
                }
            }
        }

        return uniquePacs.values().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    /**
     * Queries real persisted PAC records for the specified career ID and academic term.
     */
    @Transactional(readOnly = true)
    public List<ScuPacResponse> execute(Long carreraId, Long gestionId) {
        Long effectiveGestionId = resolveEffectiveGestionId(gestionId);
        if (carreraId == null || effectiveGestionId == null) {
            return Collections.emptyList();
        }

        Map<Long, Pac> uniquePacs = new LinkedHashMap<>();
        List<Pac> pacList = this.pacRepository.findByCarreraAndGestion(carreraId, effectiveGestionId);
        if (pacList != null) {
            for (Pac p : pacList) {
                if (p.getId() != null) uniquePacs.put(p.getId(), p);
            }
        }

        this.carreraRepository.findById(carreraId).ifPresent(car -> {
            if (car.getCodigo() != null) {
                List<String> aliases = ScuAccionCarreraService.resolveCarreraCodes(car.getCodigo());
                List<Pac> byCode = this.pacRepository.findByCarreraCodigoInIgnoreCase(aliases);
                if (byCode != null) {
                    for (Pac p : byCode) {
                        if (p.getId() != null) uniquePacs.putIfAbsent(p.getId(), p);
                    }
                }
            }
        });

        return uniquePacs.values().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    /**
     * Resolves career ID from String representation (code or numeric ID), or returns null if unknown.
     */
    public Long resolveCarreraId(String carreraParam) {
        if (carreraParam == null || carreraParam.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(carreraParam.trim());
        } catch (NumberFormatException ignored) {
        }

        String normalized = carreraParam.trim().toUpperCase();
        for (String alias : ScuAccionCarreraService.resolveCarreraCodes(normalized)) {
            Optional<Carrera> found = this.carreraRepository.findByCodigo(alias);
            if (found.isPresent()) {
                return found.get().getId();
            }
        }
        if (normalized.startsWith("CAR") && normalized.length() > 3) {
            Optional<Carrera> stripped = this.carreraRepository.findByCodigo(normalized.substring(3));
            if (stripped.isPresent()) {
                return stripped.get().getId();
            }
        }
        return null;
    }

    /**
     * Resolves effective gestion ID, preferring EN_CURSO, then PLANIFICACION, then latest term.
     */
    public Long resolveEffectiveGestionId(Long gestionId) {
        if (gestionId != null) {
            return gestionId;
        }
        List<Gestion> enCurso = this.gestionRepository.findByEstado(EstadoGestion.EN_CURSO);
        if (enCurso != null && !enCurso.isEmpty()) {
            return enCurso.get(0).getId();
        }
        List<Gestion> planificando = this.gestionRepository.findByEstado(EstadoGestion.PLANIFICACION);
        if (planificando != null && !planificando.isEmpty()) {
            return planificando.get(0).getId();
        }
        List<Gestion> all = this.gestionRepository.findAll();
        return (all != null && !all.isEmpty()) ? all.get(0).getId() : null;
    }

    public ScuPacResponse mapToResponse(Pac p) {
        AsignacionDocente asig = p.getAsignacion();
        Asignatura materia = (asig != null) ? asig.getAsignatura() : null;
        Usuario docente = (asig != null) ? asig.getDocente() : null;

        String codigoAsig = materia != null ? materia.getCodigo() : p.getMateriaCodigo();
        String nombreAsig = materia != null ? materia.getNombre() : null;
        if ((nombreAsig == null || nombreAsig.isBlank()) && p.getSeccionesIdentificacion() != null) {
            Object rawNombre = p.getSeccionesIdentificacion().get("asignatura");
            if (rawNombre != null) nombreAsig = String.valueOf(rawNombre);
        }

        String docenteCi = (docente != null && docente.getCi() != null) ? docente.getCi() : p.getDocenteCi();
        String docenteNombre = (docente != null) ? docente.getNombreCompleto() : null;
        if ((docenteNombre == null || docenteNombre.isBlank()) && p.getSeccionesIdentificacion() != null) {
            Object rawDoc = p.getSeccionesIdentificacion().get("docente");
            if (rawDoc != null) docenteNombre = String.valueOf(rawDoc);
        }
        if ((docenteNombre == null || docenteNombre.isBlank()) && docenteCi != null && !docenteCi.isBlank()) {
            docenteNombre = this.usuarioRepository.findByCi(docenteCi)
                    .map(Usuario::getNombreCompleto)
                    .orElse(null);
        }

        String carreraCodigo = (asig != null && asig.getCarrera() != null)
                ? asig.getCarrera().getCodigo()
                : p.getCarreraCodigo();

        List<ScuSesionMatriz7Dto> sDtos = (p.getSesiones() != null)
                ? p.getSesiones().stream()
                .map(s -> ScuSesionMatriz7Dto.builder()
                        .id(s.getId())
                        .semana(s.getSemana())
                        .nroSesion(s.getNroSesion())
                        .fechaProgramada(s.getFechaProgramada())
                        .tipoSesion(s.getTipoSesion())
                        .unidadTematica(s.getUnidadTematica())
                        .contenidoEspecifico(s.getContenidoEspecifico())
                        .saberConceptual(s.getSaberConceptual())
                        .saberProcedimental(s.getSaberProcedimental())
                        .saberActitudinal(s.getSaberActitudinal())
                        .criterioDesempeno(s.getCriterioDesempeno())
                        .evidenciaAprendizaje(s.getEvidenciaAprendizaje())
                        .instrumentoEvaluacion(s.getInstrumentoEvaluacion())
                        .hitoEvaluativo(s.getHitoEvaluativo())
                        .build())
                .collect(Collectors.toList())
                : Collections.emptyList();

        return ScuPacResponse.builder()
                .id(p.getId())
                .asignacionId(asig != null ? asig.getId() : null)
                .codigoAsignatura(codigoAsig)
                .nombreAsignatura(nombreAsig)
                .semestre(materia != null ? materia.getSemestre() : null)
                .pacType(p.getPacType())
                .carreraCodigo(carreraCodigo)
                .docenteId(docente != null ? docente.getId() : null)
                .docenteNombre(docenteNombre)
                .docenteCi(docenteCi)
                .estado(p.getEstado())
                .seccionesIdentificacion(p.getSeccionesIdentificacion())
                .estrategiasMetodologicas(p.getEstrategiasMetodologicas())
                .recursosDidacticos(p.getRecursosDidacticos())
                .normasCurso(p.getNormasCurso())
                .observacionesRevision(p.getObservacionesRevision())
                .revisadoPorId(p.getRevisadoPor() != null ? p.getRevisadoPor().getId() : null)
                .revisadoPorNombre(p.getRevisadoPor() != null ? p.getRevisadoPor().getNombreCompleto() : null)
                .revisadoEn(p.getRevisadoEn())
                .matriz7Count(p.getSesiones() != null ? p.getSesiones().size() : 0)
                .matriz7(sDtos)
                .creadoEn(p.getCreadoEn())
                .actualizadoEn(p.getActualizadoEn())
                .build();
    }
}
