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

    @Autowired(required = false)
    private ProgramaAnaliticoRepository programaAnaliticoRepository;

    @Autowired(required = false)
    private PlanDeClaseRepository planDeClaseRepository;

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

            Set<String> normCodes = new HashSet<>();
            Set<String> normCareerNames = new HashSet<>();
            Set<String> subjectPrefixes = new HashSet<>();
            for (String code : codes) {
                String nk = normKey(code);
                if (!nk.isEmpty()) normCodes.add(nk);
                String up = code.trim().toUpperCase();
                if (up.startsWith("CAR") && up.length() > 3) {
                    subjectPrefixes.add(up.substring(3));
                }
            }
            if (carreraId != null) {
                this.carreraRepository.findById(carreraId).ifPresent(car -> {
                    String cn = normKey(car.getNombre());
                    if (cn.length() >= 5) normCareerNames.add(cn);
                });
            }
            if (this.seaCarreraRepository != null) {
                for (String code : codes) {
                    for (SeaCarrera sc : this.seaCarreraRepository.findByCodigo(code)) {
                        String scn = normKey(sc.getNombre());
                        if (scn.length() >= 5) normCareerNames.add(scn);
                    }
                }
            }

            for (Pac p : this.pacRepository.findAll()) {
                if (p.getId() == null || uniquePacs.containsKey(p.getId())) continue;
                String pacCarNorm = normKey(p.getCarreraCodigo());
                boolean matchCareerName = pacCarNorm.length() >= 5 && (normCodes.contains(pacCarNorm)
                        || normCareerNames.stream().anyMatch(cn -> cn.contains(pacCarNorm) || pacCarNorm.contains(cn)));
                String rawMatCod = p.getMateriaCodigo() != null ? p.getMateriaCodigo().trim().toUpperCase() : "";
                boolean matchSubjectPrefix = !rawMatCod.isEmpty()
                        && subjectPrefixes.stream().anyMatch(pref -> rawMatCod.startsWith(pref + "-"));
                if (matchCareerName || matchSubjectPrefix) {
                    uniquePacs.put(p.getId(), p);
                }
            }
        }

        DocCountsIndex countsIndex = buildDocCountsIndex();
        return uniquePacs.values().stream()
                .map(p -> mapToResponse(p, countsIndex))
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

        DocCountsIndex countsIndex = buildDocCountsIndex();
        return uniquePacs.values().stream()
                .map(p -> mapToResponse(p, countsIndex))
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
        return mapToResponse(p, buildDocCountsIndex());
    }

    private ScuPacResponse mapToResponse(Pac p, DocCountsIndex countsIndex) {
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
                        .resultadoAprendizaje(s.getEvidenciaAprendizaje())
                        .evidenciaAprendizaje(s.getEvidenciaAprendizaje())
                        .instrumentoEvaluacion(s.getInstrumentoEvaluacion())
                        .hitoEvaluativo(s.getHitoEvaluativo())
                        .build())
                .collect(Collectors.toList())
                : Collections.emptyList();

        int progUnidades = resolveProgramaUnidadesCount(countsIndex, asig, codigoAsig, nombreAsig);
        int planesTeo = resolvePlanesCount(countsIndex, true, p.getId(), codigoAsig, nombreAsig);
        int planesPra = resolvePlanesCount(countsIndex, false, p.getId(), codigoAsig, nombreAsig);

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
                .programaUnidadesCount(progUnidades)
                .planesTeoricosCount(planesTeo)
                .planesPracticosCount(planesPra)
                .creadoEn(p.getCreadoEn())
                .actualizadoEn(p.getActualizadoEn())
                .build();
    }

    private DocCountsIndex buildDocCountsIndex() {
        DocCountsIndex idx = new DocCountsIndex();
        if (this.programaAnaliticoRepository != null) {
            try {
                for (ProgramaAnalitico prog : this.programaAnaliticoRepository.findAll()) {
                    int units = prog.getUnidades() != null ? prog.getUnidades().size() : 0;
                    String directCodKey = normKey(prog.getMateriaCodigo());
                    if (!directCodKey.isEmpty()) idx.progByCodigo.merge(directCodKey, units, Math::max);
                    String directNomKey = normKey(prog.getMateriaNombre());
                    if (!directNomKey.isEmpty()) idx.progByNombre.merge(directNomKey, units, Math::max);
                    AsignacionDocente paAsig = prog.getAsignacion();
                    if (paAsig != null) {
                        if (paAsig.getId() != null) {
                            idx.progByAsignacion.merge(paAsig.getId(), units, Math::max);
                        }
                        Asignatura paMat = paAsig.getAsignatura();
                        if (paMat != null) {
                            String cKey = normKey(paMat.getCodigo());
                            if (!cKey.isEmpty()) idx.progByCodigo.merge(cKey, units, Math::max);
                            String nKey = normKey(paMat.getNombre());
                            if (!nKey.isEmpty()) idx.progByNombre.merge(nKey, units, Math::max);
                        }
                    }
                }
            } catch (Exception ex) {
                log.debug("No se pudieron indexar unidades de ProgramaAnalitico: {}", ex.getMessage());
            }
        }
        if (this.planDeClaseRepository != null) {
            try {
                for (PlanDeClase pc : this.planDeClaseRepository.findAll()) {
                    SesionMatriz7 ses = pc.getSesion();
                    if (ses == null || ses.getPac() == null) continue;
                    Pac parentPac = ses.getPac();
                    boolean isPractico = "PRACTICO".equalsIgnoreCase(pc.getPlanType())
                            || "PRACTICO".equalsIgnoreCase(parentPac.getPacType())
                            || ses.getTipoSesion() == TipoSesion.PRACTICA;

                    Map<Long, Integer> byPac = isPractico ? idx.planesPraByPac : idx.planesTeoByPac;
                    if (parentPac.getId() != null) {
                        byPac.merge(parentPac.getId(), 1, Integer::sum);
                    }

                    AsignacionDocente pAsig = parentPac.getAsignacion();
                    Asignatura pMat = pAsig != null ? pAsig.getAsignatura() : null;
                    String cRaw = pMat != null && pMat.getCodigo() != null ? pMat.getCodigo() : parentPac.getMateriaCodigo();
                    String nRaw = pMat != null ? pMat.getNombre() : null;
                    if ((nRaw == null || nRaw.isBlank()) && parentPac.getSeccionesIdentificacion() != null) {
                        Object rawN = parentPac.getSeccionesIdentificacion().get("asignatura");
                        if (rawN != null) nRaw = String.valueOf(rawN);
                    }
                    String cKey = normKey(cRaw);
                    String nKey = normKey(nRaw);
                    Map<String, Integer> byCod = isPractico ? idx.planesPraByCodigo : idx.planesTeoByCodigo;
                    Map<String, Integer> byNom = isPractico ? idx.planesPraByNombre : idx.planesTeoByNombre;
                    if (!cKey.isEmpty()) byCod.merge(cKey, 1, Integer::sum);
                    if (!nKey.isEmpty()) byNom.merge(nKey, 1, Integer::sum);
                }
            } catch (Exception ex) {
                log.debug("No se pudieron indexar planes de clase: {}", ex.getMessage());
            }
        }
        return idx;
    }

    private int resolveProgramaUnidadesCount(DocCountsIndex idx, AsignacionDocente asig, String codigoAsig, String nombreAsig) {
        if (asig != null && asig.getId() != null && idx.progByAsignacion.containsKey(asig.getId())) {
            return idx.progByAsignacion.get(asig.getId());
        }
        String cKey = normKey(codigoAsig);
        if (!cKey.isEmpty() && idx.progByCodigo.containsKey(cKey)) {
            return idx.progByCodigo.get(cKey);
        }
        String nKey = normKey(nombreAsig);
        if (!nKey.isEmpty() && idx.progByNombre.containsKey(nKey)) {
            return idx.progByNombre.get(nKey);
        }
        return 0;
    }

    private int resolvePlanesCount(DocCountsIndex idx, boolean teorico, Long pacId, String codigoAsig, String nombreAsig) {
        Map<Long, Integer> byPac = teorico ? idx.planesTeoByPac : idx.planesPraByPac;
        Map<String, Integer> byCod = teorico ? idx.planesTeoByCodigo : idx.planesPraByCodigo;
        Map<String, Integer> byNom = teorico ? idx.planesTeoByNombre : idx.planesPraByNombre;

        int byPacCount = pacId != null ? byPac.getOrDefault(pacId, 0) : 0;
        if (byPacCount > 0) return byPacCount;
        String cKey = normKey(codigoAsig);
        if (!cKey.isEmpty() && byCod.containsKey(cKey)) {
            return byCod.get(cKey);
        }
        String nKey = normKey(nombreAsig);
        if (!nKey.isEmpty() && byNom.containsKey(nKey)) {
            return byNom.get(nKey);
        }
        return 0;
    }

    private static String normKey(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String decomposed = java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        return decomposed.toUpperCase().replaceAll("[^A-Z0-9]", "");
    }

    private static final class DocCountsIndex {
        final Map<Long, Integer> progByAsignacion = new HashMap<>();
        final Map<String, Integer> progByCodigo = new HashMap<>();
        final Map<String, Integer> progByNombre = new HashMap<>();
        final Map<Long, Integer> planesTeoByPac = new HashMap<>();
        final Map<Long, Integer> planesPraByPac = new HashMap<>();
        final Map<String, Integer> planesTeoByCodigo = new HashMap<>();
        final Map<String, Integer> planesPraByCodigo = new HashMap<>();
        final Map<String, Integer> planesTeoByNombre = new HashMap<>();
        final Map<String, Integer> planesPraByNombre = new HashMap<>();
    }
}
