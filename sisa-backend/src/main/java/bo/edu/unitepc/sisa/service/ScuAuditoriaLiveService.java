package bo.edu.unitepc.sisa.service;

import bo.edu.unitepc.sisa.api.dto.AuditoriaInSituSeaDto;
import bo.edu.unitepc.sisa.api.dto.gateway.BranchOfficeDto;
import bo.edu.unitepc.sisa.api.dto.gateway.CampusDto;
import bo.edu.unitepc.sisa.api.dto.gateway.CareerDto;
import bo.edu.unitepc.sisa.api.dto.gateway.CourseDto;
import bo.edu.unitepc.sisa.api.dto.gateway.GroupItemDto;
import bo.edu.unitepc.sisa.api.dto.gateway.ScheduleSlotDto;
import bo.edu.unitepc.sisa.api.request.GuardarAuditoriaSeaRequest;
import bo.edu.unitepc.sisa.domain.model.*;
import bo.edu.unitepc.sisa.domain.repository.*;
import bo.edu.unitepc.sisa.infrastructure.gateway.UnitepcGatewayClient;
import bo.edu.unitepc.sisa.infrastructure.security.TenantContext;
import bo.edu.unitepc.sisa.infrastructure.security.TenantInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Service powering Academic Directorate (Dirección Académica) live In-Situ Audits:
 * - Sede-scoped real-time class detection from SEA schedules (by current day & Bolivia time)
 * - Physical Campus filtering (so only careers/courses active in that campus are shown)
 * - Detailed planned-session context ("what the teacher should be executing")
 * - Escalated recurrence queue from Career Directors
 */
@Service
public class ScuAuditoriaLiveService {

    private static final Logger log = LoggerFactory.getLogger(ScuAuditoriaLiveService.class);
    private static final ZoneId BOLIVIA_ZONE = ZoneId.of("America/La_Paz");
    private static final long COURSE_LOOKUP_TTL_MS = 10 * 60 * 1000L;
    private static final Pattern TEXT_SCHEDULE_TIME = Pattern.compile("(\\d{1,2}:\\d{2})\\s*-\\s*(\\d{1,2}:\\d{2})");

    private final ConcurrentHashMap<String, CachedCourseLookup> courseLookupCache = new ConcurrentHashMap<>();

    private static final Map<String, String> BRANCH_UUID_BY_SEDE_CODE = Map.ofEntries(
            Map.entry("CBB", "ea4fb26e-11a9-452f-9bae-4962de2dd931"),
            Map.entry("CBA", "ea4fb26e-11a9-452f-9bae-4962de2dd931"),
            Map.entry("CBBA", "ea4fb26e-11a9-452f-9bae-4962de2dd931"),
            Map.entry("LPZ", "035656e1-140b-4221-aa8d-84541d4e6608"),
            Map.entry("EAL", "ccd014b4-3ad5-4385-b281-27f711562d38"),
            Map.entry("CBJ", "f355b875-7c6b-4bed-95d8-b3aa4651b6ab"),
            Map.entry("IVI", "bd45cf85-6dbc-4f1a-b8d6-e32188e524b5"),
            Map.entry("STC", "303e75e6-74c3-40b6-adad-ecea9a1a778f"),
            Map.entry("CVI", "e1498385-a339-4645-b580-0e09007dc7ed"),
            Map.entry("GUA", "279bf4e7-f87b-44f2-a221-548cec0d6a8d"),
            Map.entry("PTO", "fe4054d0-4594-4453-9efc-4fb9cd5824ef")
    );

    private final UnitepcGatewayClient gatewayClient;
    private final SedeRepository sedeRepository;
    private final UsuarioRepository usuarioRepository;
    private final SeaMateriaRepository seaMateriaRepository;
    private final SeaCarreraRepository seaCarreraRepository;
    private final SeaGrupoRepository seaGrupoRepository;
    private final PacRepository pacRepository;
    private final SesionMatriz7Repository sesionMatriz7Repository;
    private final SeguimientoClaseRepository seguimientoClaseRepository;
    private final SeguimientoAccionCarreraRepository accionCarreraRepository;
    private final AuditoriaInSituSeaRepository auditoriaSeaRepository;

    public ScuAuditoriaLiveService(
            UnitepcGatewayClient gatewayClient,
            SedeRepository sedeRepository,
            UsuarioRepository usuarioRepository,
            SeaMateriaRepository seaMateriaRepository,
            SeaGrupoRepository seaGrupoRepository,
            PacRepository pacRepository,
            SesionMatriz7Repository sesionMatriz7Repository,
            SeguimientoClaseRepository seguimientoClaseRepository,
            SeguimientoAccionCarreraRepository accionCarreraRepository,
            AuditoriaInSituSeaRepository auditoriaSeaRepository) {
        this(gatewayClient, sedeRepository, usuarioRepository, seaMateriaRepository, null,
                seaGrupoRepository, pacRepository, sesionMatriz7Repository,
                seguimientoClaseRepository, accionCarreraRepository, auditoriaSeaRepository);
    }

    @Autowired
    public ScuAuditoriaLiveService(
            UnitepcGatewayClient gatewayClient,
            SedeRepository sedeRepository,
            UsuarioRepository usuarioRepository,
            SeaMateriaRepository seaMateriaRepository,
            SeaCarreraRepository seaCarreraRepository,
            SeaGrupoRepository seaGrupoRepository,
            PacRepository pacRepository,
            SesionMatriz7Repository sesionMatriz7Repository,
            SeguimientoClaseRepository seguimientoClaseRepository,
            SeguimientoAccionCarreraRepository accionCarreraRepository,
            AuditoriaInSituSeaRepository auditoriaSeaRepository) {
        this.gatewayClient = gatewayClient;
        this.sedeRepository = sedeRepository;
        this.usuarioRepository = usuarioRepository;
        this.seaMateriaRepository = seaMateriaRepository;
        this.seaCarreraRepository = seaCarreraRepository;
        this.seaGrupoRepository = seaGrupoRepository;
        this.pacRepository = pacRepository;
        this.sesionMatriz7Repository = sesionMatriz7Repository;
        this.seguimientoClaseRepository = seguimientoClaseRepository;
        this.accionCarreraRepository = accionCarreraRepository;
        this.auditoriaSeaRepository = auditoriaSeaRepository;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getLiveClasses(
            Long requestedSedeId,
            String campusFilter,
            String carreraFilter,
            String diaParam,
            String horaParam,
            boolean soloEnCurso,
            String searchQuery) {

        SedeScope scope = resolveSedeScope(requestedSedeId);
        ZonedDateTime nowBo = ZonedDateTime.now(BOLIVIA_ZONE);
        String targetDay = hasText(diaParam) ? normalizeDayToken(diaParam) : toSpanishDayToken(nowBo.getDayOfWeek());
        LocalTime targetTime = parseTimeOrDefault(horaParam, nowBo.toLocalTime());

        List<GroupItemDto> groups = loadGroupsForBranch(scope.branchUuid());
        List<String> campuses = loadCampusesForBranch(scope.branchUuid(), groups);

        CourseLookup courseLookup = buildCourseLookup(scope.sedeCodigo());
        Map<String, SeguimientoAccionCarrera> escalatedByMateria = new HashMap<>();
        Map<String, SeguimientoAccionCarrera> escalatedByDocenteCi = new HashMap<>();
        loadEscalationIndexes(scope.sedeId(), escalatedByMateria, escalatedByDocenteCi);

        Map<String, Long> auditCountByMateria = new HashMap<>();
        if (this.auditoriaSeaRepository != null) {
            List<AuditoriaInSituSea> audits = scope.sedeId() != null
                    ? this.auditoriaSeaRepository.findBySedeIdOrderByFechaHoraAuditoriaDesc(scope.sedeId())
                    : this.auditoriaSeaRepository.findAllByOrderByFechaHoraAuditoriaDesc();
            for (AuditoriaInSituSea a : audits) {
                if (hasText(a.getMateriaCodigo())) {
                    auditCountByMateria.merge(a.getMateriaCodigo().trim().toUpperCase(), 1L, Long::sum);
                }
            }
        }

        String cleanCampus = hasText(campusFilter) ? campusFilter.trim() : null;
        String cleanCarrera = hasText(carreraFilter) ? carreraFilter.trim().toUpperCase() : null;
        String cleanSearch = hasText(searchQuery) ? searchQuery.trim().toLowerCase() : null;

        Set<String> carrerasInSelectedCampus = new TreeSet<>();
        List<Map<String, Object>> matchingClasses = new ArrayList<>();
        int totalDiaMatchingCampus = 0;

        for (GroupItemDto g : groups) {
            List<NormalizedSlot> slots = extractNormalizedSlots(g);
            if (slots.isEmpty()) {
                continue;
            }
            String resolvedMateriaCode = resolveMateriaCode(g, courseLookup);
            String careerCode = resolveCareerCode(g, resolvedMateriaCode, courseLookup);

            for (NormalizedSlot slot : slots) {
                String slotCampus = hasText(slot.campus()) ? slot.campus().trim() : (hasText(g.campus()) ? g.campus().trim() : "Sede Central");
                if (cleanCampus != null && !"ALL".equalsIgnoreCase(cleanCampus) && !slotCampus.equalsIgnoreCase(cleanCampus)) {
                    continue;
                }

                // Only careers actually scheduled at the selected campus appear in carrerasDisponibles!
                if (!"GENERAL".equals(careerCode)) {
                    carrerasInSelectedCampus.add(careerCode);
                }

                if (!slot.day().equalsIgnoreCase(targetDay)) {
                    continue;
                }

                if (cleanCarrera != null && !"ALL".equals(cleanCarrera) && !careerCode.equalsIgnoreCase(cleanCarrera)) {
                    continue;
                }

                totalDiaMatchingCampus++;
                boolean enCursoAhora = !targetTime.isBefore(slot.startTime()) && targetTime.isBefore(slot.endTime());
                if (soloEnCurso && !enCursoAhora) {
                    continue;
                }

                if (cleanSearch != null) {
                    String haystack = (
                            safeStr(g.courseName()) + " " + safeStr(resolvedMateriaCode) + " "
                            + safeStr(g.teacherName()) + " " + safeStr(g.teacherCi()) + " "
                            + safeStr(slot.classroom()) + " " + safeStr(g.name()) + " " + careerCode
                    ).toLowerCase();
                    if (!haystack.contains(cleanSearch)) {
                        continue;
                    }
                }

                SeguimientoAccionCarrera esc = findEscalationMatch(resolvedMateriaCode, g.teacherCi(), escalatedByMateria, escalatedByDocenteCi);
                long prevAudits = hasText(resolvedMateriaCode)
                        ? auditCountByMateria.getOrDefault(resolvedMateriaCode.toUpperCase(), 0L)
                        : 0L;

                Map<String, Object> row = new LinkedHashMap<>();
                row.put("seaGrupoId", g.id());
                row.put("codigoGrupo", g.name());
                row.put("tipoClase", g.classType());
                row.put("careerCode", careerCode);
                row.put("materiaCodigo", resolvedMateriaCode);
                row.put("materiaNombre", safeStr(g.courseName()));
                row.put("syllabusCourseId", g.syllabusCourseId());
                row.put("teacherCi", safeStr(g.teacherCi()));
                row.put("teacherName", sanitizeTeacherName(g.teacherName()));
                row.put("campus", slotCampus);
                row.put("classroom", hasText(slot.classroom()) ? slot.classroom().trim() : safeStr(g.classroom()));
                row.put("day", slot.day());
                row.put("startTime", slot.startTime().toString());
                row.put("endTime", slot.endTime().toString());
                row.put("horario", slot.day() + " " + slot.startTime() + "-" + slot.endTime());
                row.put("enCursoAhora", enCursoAhora);
                row.put("esReincidencia", esc != null);
                row.put("escalamientoId", esc != null ? esc.getId() : null);
                row.put("escalamientoMotivo", esc != null ? esc.getMotivoResumen() : null);
                row.put("auditoriasPreviasCount", prevAudits);
                matchingClasses.add(row);
            }
        }

        // Priority sort: escalated recurrences first, then currently live, then start time, then classroom
        matchingClasses.sort((a, b) -> {
            int escCmp = Boolean.compare(Boolean.TRUE.equals(b.get("esReincidencia")), Boolean.TRUE.equals(a.get("esReincidencia")));
            if (escCmp != 0) return escCmp;
            int liveCmp = Boolean.compare(Boolean.TRUE.equals(b.get("enCursoAhora")), Boolean.TRUE.equals(a.get("enCursoAhora")));
            if (liveCmp != 0) return liveCmp;
            int timeCmp = String.valueOf(a.get("startTime")).compareTo(String.valueOf(b.get("startTime")));
            if (timeCmp != 0) return timeCmp;
            return String.valueOf(a.get("classroom")).compareToIgnoreCase(String.valueOf(b.get("classroom")));
        });

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("sedeId", scope.sedeId());
        response.put("sedeCodigo", scope.sedeCodigo());
        response.put("sedeNombre", scope.sedeNombre());
        response.put("sedeLocked", scope.locked());
        response.put("branchOfficeId", scope.branchUuid());
        response.put("diaEvaluado", targetDay);
        response.put("horaEvaluada", String.format("%02d:%02d", targetTime.getHour(), targetTime.getMinute()));
        response.put("soloEnCurso", soloEnCurso);
        response.put("campusesDisponibles", campuses);
        response.put("carrerasDisponibles", new ArrayList<>(carrerasInSelectedCampus));
        response.put("totalEnCurso", (int) matchingClasses.stream().filter(m -> Boolean.TRUE.equals(m.get("enCursoAhora"))).count());
        response.put("totalMostradas", matchingClasses.size());
        response.put("totalDiaCampus", totalDiaMatchingCampus);
        response.put("clases", matchingClasses);
        return response;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getClaseDetalle(
            String materiaCodigoParam,
            String syllabusCourseId,
            String courseName,
            String careerCode,
            String docenteCi) {

        CourseLookup lookup = buildCourseLookup();
        String materiaCodigo = hasText(materiaCodigoParam) ? materiaCodigoParam.trim().toUpperCase() : null;
        if (!hasText(materiaCodigo)) {
            if (hasText(syllabusCourseId) && lookup.bySyllabus().containsKey(syllabusCourseId.trim())) {
                materiaCodigo = lookup.bySyllabus().get(syllabusCourseId.trim());
            } else if (hasText(courseName)) {
                String normName = normalizeText(courseName);
                String cKey = hasText(careerCode) ? (careerCode.trim().toUpperCase() + "::" + normName) : "";
                materiaCodigo = lookup.byCareerAndName().getOrDefault(cKey, lookup.byName().get(normName));
            }
        }

        Pac matchedPac = null;
        SesionMatriz7 sesionObjetivo = null;
        PlanDeClase planClase = null;

        if (hasText(materiaCodigo) && this.pacRepository != null) {
            List<Pac> pacs = this.pacRepository.findByAsignaturaCodigoIgnoreCase(materiaCodigo);
            if (pacs != null && !pacs.isEmpty()) {
                List<Pac> prioritized = new ArrayList<>();
                if (hasText(docenteCi)) {
                    for (Pac p : pacs) {
                        String pDocCi = hasText(p.getDocenteCi()) ? p.getDocenteCi()
                                : (p.getAsignacion() != null && p.getAsignacion().getDocente() != null
                                        ? p.getAsignacion().getDocente().getCi() : null);
                        if (hasText(pDocCi) && docenteCi.trim().equalsIgnoreCase(pDocCi.trim())) {
                            prioritized.add(p);
                        }
                    }
                }
                for (Pac p : pacs) {
                    if (!prioritized.contains(p)) prioritized.add(p);
                }
                matchedPac = prioritized.get(0);
                if (this.sesionMatriz7Repository != null) {
                    LocalDate today = LocalDate.now(BOLIVIA_ZONE);
                    for (Pac candidatePac : prioritized) {
                        Optional<SesionMatriz7> exactToday = this.sesionMatriz7Repository.findByPacIdAndFechaProgramada(candidatePac.getId(), today);
                        if (exactToday.isPresent()) {
                            matchedPac = candidatePac;
                            sesionObjetivo = exactToday.get();
                            break;
                        }
                        List<SesionMatriz7> allSes = this.sesionMatriz7Repository.findByPacIdOrderByNroSesionAsc(candidatePac.getId());
                        if (allSes != null && !allSes.isEmpty()) {
                            matchedPac = candidatePac;
                            for (SesionMatriz7 s : allSes) {
                                if (s.getFechaProgramada() != null && !s.getFechaProgramada().isBefore(today)) {
                                    sesionObjetivo = s;
                                    break;
                                }
                            }
                            if (sesionObjetivo == null) {
                                sesionObjetivo = allSes.get(allSes.size() - 1);
                            }
                            break;
                        }
                    }
                }
            }
        }
        if (sesionObjetivo != null) {
            planClase = sesionObjetivo.getPlanDeClase();
        }

        Map<String, Object> sessionPlanMap = null;
        if (sesionObjetivo != null) {
            sessionPlanMap = new LinkedHashMap<>();
            sessionPlanMap.put("semana", sesionObjetivo.getSemana());
            sessionPlanMap.put("nroSesion", sesionObjetivo.getNroSesion());
            sessionPlanMap.put("fechaProgramada", sesionObjetivo.getFechaProgramada() != null ? sesionObjetivo.getFechaProgramada().toString() : null);
            sessionPlanMap.put("tipoSesion", sesionObjetivo.getTipoSesion() != null ? sesionObjetivo.getTipoSesion().name() : null);
            sessionPlanMap.put("unidadTematica", sesionObjetivo.getUnidadTematica());
            sessionPlanMap.put("contenidoEspecifico", sesionObjetivo.getContenidoEspecifico());
            sessionPlanMap.put("saberConceptual", sesionObjetivo.getSaberConceptual());
            sessionPlanMap.put("saberProcedimental", sesionObjetivo.getSaberProcedimental());
            sessionPlanMap.put("saberActitudinal", sesionObjetivo.getSaberActitudinal());
            sessionPlanMap.put("criterioDesempeno", sesionObjetivo.getCriterioDesempeno());
            sessionPlanMap.put("evidenciaAprendizaje", sesionObjetivo.getEvidenciaAprendizaje());
            sessionPlanMap.put("instrumentoEvaluacion", sesionObjetivo.getInstrumentoEvaluacion() != null ? sesionObjetivo.getInstrumentoEvaluacion().name() : null);

            if (planClase != null) {
                sessionPlanMap.put("objetivoSesion", planClase.getObjetivoSesion());
                sessionPlanMap.put("recursosDidacticos", planClase.getRecursosDidacticos());
                sessionPlanMap.put("duracionTotalMin", planClase.getDuracionTotalMin());
                List<Map<String, Object>> momentos = new ArrayList<>();
                if (planClase.getMomentos() != null) {
                    for (MomentoPedagogico m : planClase.getMomentos()) {
                        Map<String, Object> mMap = new LinkedHashMap<>();
                        mMap.put("tipoMomento", m.getTipoMomento() != null ? m.getTipoMomento().name() : "");
                        mMap.put("duracionMin", m.getDuracionMin());
                        mMap.put("actividadesDocente", m.getActividadesDocente());
                        mMap.put("actividadesEstudiante", m.getActividadesEstudiante());
                        mMap.put("indicadorEvaluacion", m.getIndicadorEvaluacion());
                        momentos.add(mMap);
                    }
                }
                sessionPlanMap.put("momentos", momentos);
            }
        }

        List<Map<String, Object>> ultimosSeguimientos = new ArrayList<>();
        if (hasText(materiaCodigo) && this.seguimientoClaseRepository != null) {
            List<SeguimientoClase> segs = this.seguimientoClaseRepository.findByMateriaCodigoOrderByFechaEjecucionAsc(materiaCodigo);
            if (segs != null && !segs.isEmpty()) {
                int start = Math.max(0, segs.size() - 5);
                for (int i = segs.size() - 1; i >= start; i--) {
                    SeguimientoClase sc = segs.get(i);
                    Map<String, Object> sm = new LinkedHashMap<>();
                    sm.put("fecha", sc.getFechaEjecucion() != null ? sc.getFechaEjecucion().toString() : null);
                    sm.put("temaEjecutado", sc.getTemaEjecutado());
                    sm.put("estadoCumplimiento", sc.getEstadoCumplimiento() != null ? sc.getEstadoCumplimiento().name() : null);
                    sm.put("saberesCumplidos", sc.getSaberesCumplidos());
                    sm.put("instrumentosCumplidos", sc.getInstrumentosCumplidos());
                    sm.put("motivoDificultad", sc.getMotivoDificultad());
                    ultimosSeguimientos.add(sm);
                }
            }
        }

        List<Map<String, Object>> accionesCarrera = new ArrayList<>();
        if (hasText(materiaCodigo) && this.accionCarreraRepository != null) {
            List<SeguimientoAccionCarrera> accs = this.accionCarreraRepository
                    .findByMateriaCodigoAndGestionCodigoOrderByCreadoEnDesc(materiaCodigo, "2-2026");
            if (accs != null) {
                for (SeguimientoAccionCarrera ac : accs) {
                    Map<String, Object> am = new LinkedHashMap<>();
                    am.put("id", ac.getId());
                    am.put("tipoAccion", ac.getTipoAccion());
                    am.put("severidad", ac.getSeveridad());
                    am.put("motivoResumen", ac.getMotivoResumen());
                    am.put("detalle", ac.getDetalle());
                    am.put("estado", ac.getEstado());
                    am.put("escaladoDirAcademica", Boolean.TRUE.equals(ac.getEscaladoDirAcademica()));
                    am.put("registradoPorNombre", ac.getRegistradoPorNombre());
                    am.put("creadoEn", ac.getCreadoEn());
                    accionesCarrera.add(am);
                }
            }
        }

        List<AuditoriaInSituSeaDto> auditoriasPrevias = hasText(materiaCodigo) && this.auditoriaSeaRepository != null
                ? this.auditoriaSeaRepository.findByMateriaCodigoOrderByFechaHoraAuditoriaDesc(materiaCodigo)
                        .stream().limit(5).map(this::mapToDto).toList()
                : Collections.emptyList();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("materiaCodigo", materiaCodigo);
        result.put("materiaNombre", hasText(courseName) ? courseName : materiaCodigo);
        result.put("pacEstado", matchedPac != null && matchedPac.getEstado() != null ? matchedPac.getEstado().name() : null);
        result.put("tienePlanificacion", sesionObjetivo != null);
        result.put("sesionPlanificada", sessionPlanMap);
        result.put("ultimosSeguimientos", ultimosSeguimientos);
        result.put("accionesCarrera", accionesCarrera);
        result.put("auditoriasPrevias", auditoriasPrevias);
        return result;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getReincidenciasEscaladas(Long requestedSedeId, String campusFilter) {
        SedeScope scope = resolveSedeScope(requestedSedeId);
        ZonedDateTime nowBo = ZonedDateTime.now(BOLIVIA_ZONE);
        String targetDay = toSpanishDayToken(nowBo.getDayOfWeek());
        LocalTime targetTime = nowBo.toLocalTime();

        List<SeguimientoAccionCarrera> escalated = this.accionCarreraRepository != null
                ? this.accionCarreraRepository.findByEscaladoDirAcademicaTrueOrderByCreadoEnDesc()
                : Collections.emptyList();

        List<GroupItemDto> groups = loadGroupsForBranch(scope.branchUuid());
        CourseLookup lookup = buildCourseLookup();
        String cleanCampus = hasText(campusFilter) && !"ALL".equalsIgnoreCase(campusFilter) ? campusFilter.trim() : null;

        List<Map<String, Object>> cases = new ArrayList<>();
        for (SeguimientoAccionCarrera ac : escalated) {
            if (scope.sedeId() != null && ac.getSedeId() != null && !scope.sedeId().equals(ac.getSedeId())) {
                continue;
            }
            GroupItemDto matchedGroup = null;
            NormalizedSlot matchedSlot = null;

            for (GroupItemDto g : groups) {
                String gMatCode = resolveMateriaCode(g, lookup);
                boolean sameMat = hasText(gMatCode) && gMatCode.equalsIgnoreCase(ac.getMateriaCodigo());
                boolean sameName = hasText(ac.getMateriaNombre()) && hasText(g.courseName())
                        && normalizeText(g.courseName()).equals(normalizeText(ac.getMateriaNombre()));
                boolean sameDoc = hasText(ac.getDocenteCi()) && hasText(g.teacherCi())
                        && ac.getDocenteCi().trim().equalsIgnoreCase(g.teacherCi().trim());
                if (sameMat || sameName || (sameDoc && hasText(ac.getCarreraCodigo()) && ac.getCarreraCodigo().equalsIgnoreCase(safeStr(g.careerCode())))) {
                    matchedGroup = g;
                    List<NormalizedSlot> slots = extractNormalizedSlots(g);
                    for (NormalizedSlot s : slots) {
                        if (s.day().equalsIgnoreCase(targetDay) && !targetTime.isBefore(s.startTime()) && targetTime.isBefore(s.endTime())) {
                            matchedSlot = s;
                            break;
                        }
                    }
                    if (matchedSlot == null && !slots.isEmpty()) {
                        matchedSlot = slots.get(0);
                    }
                    break;
                }
            }

            String campus = matchedSlot != null && hasText(matchedSlot.campus())
                    ? matchedSlot.campus().trim()
                    : (matchedGroup != null && hasText(matchedGroup.campus()) ? matchedGroup.campus().trim() : "Por confirmar en Sede");
            if (cleanCampus != null && !campus.equalsIgnoreCase(cleanCampus)) {
                continue;
            }

            boolean enCursoAhora = matchedSlot != null && matchedSlot.day().equalsIgnoreCase(targetDay)
                    && !targetTime.isBefore(matchedSlot.startTime()) && targetTime.isBefore(matchedSlot.endTime());

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", ac.getId());
            item.put("carreraCodigo", ac.getCarreraCodigo());
            item.put("materiaCodigo", ac.getMateriaCodigo());
            item.put("materiaNombre", hasText(ac.getMateriaNombre()) ? ac.getMateriaNombre() : (matchedGroup != null ? matchedGroup.courseName() : ac.getMateriaCodigo()));
            item.put("docenteCi", ac.getDocenteCi());
            item.put("docenteNombre", hasText(ac.getDocenteNombre()) ? ac.getDocenteNombre() : (matchedGroup != null ? matchedGroup.teacherName() : "Docente Titular"));
            item.put("severidad", ac.getSeveridad());
            item.put("estado", ac.getEstado());
            item.put("motivoResumen", ac.getMotivoResumen());
            item.put("detalle", ac.getDetalle());
            item.put("respuestaSeguimiento", ac.getRespuestaSeguimiento());
            item.put("registradoPorNombre", ac.getRegistradoPorNombre());
            item.put("creadoEn", ac.getCreadoEn());
            item.put("campus", campus);
            item.put("classroom", matchedSlot != null ? matchedSlot.classroom() : (matchedGroup != null ? safeStr(matchedGroup.classroom()) : "Aula por confirmar"));
            item.put("codigoGrupo", matchedGroup != null ? matchedGroup.name() : "TA-01");
            item.put("tipoClase", matchedGroup != null ? matchedGroup.classType() : "TEORICA");
            item.put("horario", matchedSlot != null ? (matchedSlot.day() + " " + matchedSlot.startTime() + "-" + matchedSlot.endTime()) : (matchedGroup != null ? safeStr(matchedGroup.schedule()) : ""));
            item.put("seaGrupoId", matchedGroup != null ? matchedGroup.id() : null);
            item.put("syllabusCourseId", matchedGroup != null ? matchedGroup.syllabusCourseId() : null);
            item.put("enCursoAhora", enCursoAhora);
            cases.add(item);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sedeId", scope.sedeId());
        result.put("sedeCodigo", scope.sedeCodigo());
        result.put("sedeNombre", scope.sedeNombre());
        result.put("total", cases.size());
        result.put("casos", cases);
        return result;
    }

    @Transactional
    public AuditoriaInSituSeaDto registrarAuditoria(GuardarAuditoriaSeaRequest req) {
        SedeScope scope = resolveSedeScope(req.sedeId());
        ActorInfo actor = resolveCurrentActor();
        OffsetDateTime now = OffsetDateTime.now();

        String rawSig = String.format("%s|%s|%s|%s|%s|%s",
                safeStr(req.materiaCodigo()), safeStr(req.materiaNombre()),
                safeStr(req.campus()), safeStr(req.aula()),
                actor.username(), now.toString());

        AuditoriaInSituSea entity = new AuditoriaInSituSea();
        entity.setSedeId(scope.sedeId());
        entity.setSedeCodigo(hasText(scope.sedeCodigo()) ? scope.sedeCodigo() : req.sedeCodigo());
        entity.setCampus(req.campus().trim());
        entity.setAula(hasText(req.aula()) ? req.aula().trim() : null);
        entity.setSeaGrupoId(hasText(req.seaGrupoId()) ? req.seaGrupoId().trim() : null);
        entity.setCodigoGrupo(hasText(req.codigoGrupo()) ? req.codigoGrupo().trim() : null);
        entity.setTipoClase(hasText(req.tipoClase()) ? req.tipoClase().trim() : null);
        entity.setCarreraCodigo(hasText(req.carreraCodigo()) ? req.carreraCodigo().trim().toUpperCase() : null);
        entity.setMateriaCodigo(hasText(req.materiaCodigo()) ? req.materiaCodigo().trim().toUpperCase() : null);
        entity.setMateriaNombre(req.materiaNombre().trim());
        entity.setDocenteCi(hasText(req.docenteCi()) ? req.docenteCi().trim() : null);
        entity.setDocenteNombre(req.docenteNombre().trim());
        entity.setHorarioClase(hasText(req.horarioClase()) ? req.horarioClase().trim() : null);
        entity.setAccionCarreraId(req.accionCarreraId());
        entity.setAuditorId(actor.userId());
        entity.setAuditorUsername(actor.username());
        entity.setAuditorNombre(actor.nombreCompleto());
        entity.setFechaHoraAuditoria(now);
        entity.setDocentePresente(req.docentePresente() != null ? req.docentePresente() : Boolean.TRUE);
        entity.setPuntualidad(hasText(req.puntualidad()) ? req.puntualidad().trim().toUpperCase() : "PUNTUAL");
        entity.setCumpleSaberes(req.cumpleSaberes() != null ? req.cumpleSaberes() : Boolean.TRUE);
        entity.setCumpleSecuencia(req.cumpleSecuencia() != null ? req.cumpleSecuencia() : Boolean.TRUE);
        entity.setCumpleInstrumentos(req.cumpleInstrumentos() != null ? req.cumpleInstrumentos() : Boolean.TRUE);
        entity.setConcordanciaTema(hasText(req.concordanciaTema()) ? req.concordanciaTema().trim().toUpperCase() : "CONFORME");
        entity.setMomentoObservado(hasText(req.momentoObservado()) ? req.momentoObservado().trim().toUpperCase() : "DESARROLLO");
        entity.setRecursosVerificados(req.recursosVerificados() != null ? req.recursosVerificados() : Collections.emptyList());
        entity.setEstudiantesPresentes(req.estudiantesPresentes() != null ? req.estudiantesPresentes() : 0);
        entity.setEstudiantesInscritos(req.estudiantesInscritos() != null ? req.estudiantesInscritos() : 0);

        String resolvedResultado = resolveResultado(req);
        entity.setResultado(resolvedResultado);
        entity.setHallazgos(hasText(req.hallazgos()) ? req.hallazgos().trim() : null);
        entity.setHashFirmaDigital(sha256(rawSig));

        AuditoriaInSituSea saved = this.auditoriaSeaRepository.save(entity);

        if (req.accionCarreraId() != null && this.accionCarreraRepository != null) {
            this.accionCarreraRepository.findById(req.accionCarreraId()).ifPresent(ac -> {
                String existing = hasText(ac.getRespuestaSeguimiento()) ? ac.getRespuestaSeguimiento() + "\n" : "";
                String note = "[Auditoría en Aula " + resolvedResultado + " por " + actor.nombreCompleto() + "]: "
                        + (hasText(req.hallazgos()) ? req.hallazgos().trim() : "Inspección registrada en aula.");
                ac.setRespuestaSeguimiento(existing + note);
                if ("CONFORME".equals(resolvedResultado)) {
                    ac.setEstado("CUMPLIDO");
                }
                this.accionCarreraRepository.save(ac);
            });
        }

        return mapToDto(saved);
    }

    @Transactional(readOnly = true)
    public List<AuditoriaInSituSeaDto> listarHistorial(Long requestedSedeId, String campusFilter) {
        SedeScope scope = resolveSedeScope(requestedSedeId);
        List<AuditoriaInSituSea> rows = (scope.sedeId() != null)
                ? this.auditoriaSeaRepository.findBySedeIdOrderByFechaHoraAuditoriaDesc(scope.sedeId())
                : this.auditoriaSeaRepository.findAllByOrderByFechaHoraAuditoriaDesc();

        if (hasText(campusFilter) && !"ALL".equalsIgnoreCase(campusFilter)) {
            String targetCampus = campusFilter.trim();
            rows = rows.stream().filter(r -> targetCampus.equalsIgnoreCase(r.getCampus())).toList();
        }
        return rows.stream().map(this::mapToDto).toList();
    }

    private String resolveResultado(GuardarAuditoriaSeaRequest req) {
        if (hasText(req.resultado())) {
            return req.resultado().trim().toUpperCase();
        }
        if (Boolean.FALSE.equals(req.docentePresente()) || "AUSENTE".equalsIgnoreCase(req.puntualidad())) {
            return "CASO_GRAVE";
        }
        if (Boolean.FALSE.equals(req.cumpleSaberes())
                || Boolean.FALSE.equals(req.cumpleSecuencia())
                || Boolean.FALSE.equals(req.cumpleInstrumentos())
                || "NO_CONFORME".equalsIgnoreCase(req.concordanciaTema())) {
            return "OBSERVADO";
        }
        return "CONFORME";
    }

    private SedeScope resolveSedeScope(Long requestedSedeId) {
        TenantInfo tenant = TenantContext.getTenantInfo();
        boolean isNational = tenant == null || tenant.isNationalScope();
        Long lockedSedeId = (tenant != null) ? tenant.getSedeId() : null;

        if (!isNational && lockedSedeId == null && hasText(tenant.getUsername()) && this.usuarioRepository != null) {
            Usuario u = this.usuarioRepository.findByUsername(tenant.getUsername()).orElse(null);
            if (u != null && u.getSede() != null) {
                lockedSedeId = u.getSede().getId();
            }
        }

        Long effectiveSedeId = isNational
                ? (requestedSedeId != null ? requestedSedeId : lockedSedeId)
                : lockedSedeId;

        Sede sedeEntity = null;
        if (effectiveSedeId != null && this.sedeRepository != null) {
            sedeEntity = this.sedeRepository.findById(effectiveSedeId).orElse(null);
        }
        if (sedeEntity == null && this.sedeRepository != null) {
            sedeEntity = this.sedeRepository.findByCodigo("CBB")
                    .or(() -> this.sedeRepository.findByCodigo("CBA"))
                    .orElse(null);
            if (sedeEntity != null && effectiveSedeId == null) {
                effectiveSedeId = sedeEntity.getId();
            }
        }

        String sedeCode = sedeEntity != null ? sedeEntity.getCodigo().trim().toUpperCase() : "CBB";
        String sedeName = sedeEntity != null ? sedeEntity.getNombre() : "Sede Central Cochabamba";
        String branchUuid = resolveBranchOfficeUuid(sedeCode);

        return new SedeScope(effectiveSedeId, sedeCode, sedeName, branchUuid, !isNational);
    }

    private String resolveBranchOfficeUuid(String sedeCode) {
        if (hasText(sedeCode)) {
            String mapped = BRANCH_UUID_BY_SEDE_CODE.get(sedeCode.trim().toUpperCase());
            if (mapped != null) {
                return mapped;
            }
        }
        try {
            List<BranchOfficeDto> offices = this.gatewayClient.getBranchOffices();
            if (offices != null) {
                for (BranchOfficeDto bo : offices) {
                    if (hasText(bo.code()) && hasText(sedeCode)
                            && (bo.code().equalsIgnoreCase(sedeCode)
                            || ("CBB".equalsIgnoreCase(sedeCode) && "CBA".equalsIgnoreCase(bo.code())))) {
                        return bo.id();
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return BRANCH_UUID_BY_SEDE_CODE.get("CBA");
    }

    private List<GroupItemDto> loadGroupsForBranch(String branchUuid) {
        try {
            List<GroupItemDto> remote = this.gatewayClient.getGroups("2-2026", branchUuid, null, null);
            if (remote != null && !remote.isEmpty()) {
                return remote;
            }
        } catch (Exception ex) {
            log.warn("Gateway /groups unavailable for branch {}: {}", branchUuid, ex.getMessage());
        }
        if (this.seaGrupoRepository == null) {
            return Collections.emptyList();
        }
        Map<String, SeaMateria> matById = new HashMap<>();
        if (this.seaMateriaRepository != null) {
            for (SeaMateria m : this.seaMateriaRepository.findAll()) {
                if (hasText(m.getId())) {
                    matById.put(m.getId().trim(), m);
                }
            }
        }
        Map<String, SeaCarrera> carById = new HashMap<>();
        if (this.seaCarreraRepository != null) {
            for (SeaCarrera c : this.seaCarreraRepository.findAll()) {
                if (hasText(c.getId())) {
                    carById.put(c.getId().trim(), c);
                }
            }
        }
        return this.seaGrupoRepository.findAll().stream()
                .map(g -> {
                    SeaMateria m = hasText(g.getMateriaId()) ? matById.get(g.getMateriaId().trim()) : null;
                    SeaCarrera sc = (m != null && hasText(m.getCarreraId())) ? carById.get(m.getCarreraId().trim()) : null;
                    String courseName = m != null ? m.getNombre() : null;
                    String careerCode = (sc != null && hasText(sc.getCodigo())) ? sc.getCodigo().trim().toUpperCase() : null;
                    String syllabusId = (m != null && hasText(m.getSyllabusCourseId()))
                            ? m.getSyllabusCourseId().trim()
                            : (m != null && hasText(m.getId()) ? m.getId().trim() : g.getMateriaId());
                    String careerId = m != null ? m.getCarreraId() : null;
                    return new GroupItemDto(
                            g.getId(), g.getCodigoGrupo(), g.getTipoClase(),
                            sanitizeTeacherName(g.getDocenteNombre()), g.getDocenteCi(), g.getAula(),
                            g.getHorario(), g.getCampus(), courseName, careerCode, syllabusId,
                            null, Collections.emptyList(), g.getGroupLinkId(), g.getIsLead(),
                            careerId, branchUuid
                    );
                })
                .toList();
    }

    private List<String> loadCampusesForBranch(String branchUuid, List<GroupItemDto> groups) {
        Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        try {
            List<CampusDto> remote = this.gatewayClient.getCampuses(branchUuid);
            if (remote != null) {
                for (CampusDto c : remote) {
                    if (hasText(c.name())) {
                        names.add(c.name().trim());
                    }
                }
            }
        } catch (Exception ignored) {
        }
        for (GroupItemDto g : groups) {
            if (hasText(g.campus())) {
                names.add(g.campus().trim());
            }
            if (g.schedules() != null) {
                for (ScheduleSlotDto s : g.schedules()) {
                    if (hasText(s.campus())) {
                        names.add(s.campus().trim());
                    }
                }
            }
        }
        return new ArrayList<>(names);
    }

    private void loadEscalationIndexes(
            Long sedeId,
            Map<String, SeguimientoAccionCarrera> byMateria,
            Map<String, SeguimientoAccionCarrera> byDocenteCi) {
        if (this.accionCarreraRepository == null) {
            return;
        }
        List<SeguimientoAccionCarrera> list = this.accionCarreraRepository.findByEscaladoDirAcademicaTrueOrderByCreadoEnDesc();
        if (list == null) {
            return;
        }
        for (SeguimientoAccionCarrera ac : list) {
            if (sedeId != null && ac.getSedeId() != null && !sedeId.equals(ac.getSedeId())) {
                continue;
            }
            if (hasText(ac.getMateriaCodigo())) {
                byMateria.putIfAbsent(ac.getMateriaCodigo().trim().toUpperCase(), ac);
            }
            if (hasText(ac.getDocenteCi())) {
                byDocenteCi.putIfAbsent(ac.getDocenteCi().trim().toUpperCase(), ac);
            }
        }
    }

    private SeguimientoAccionCarrera findEscalationMatch(
            String materiaCodigo,
            String docenteCi,
            Map<String, SeguimientoAccionCarrera> byMateria,
            Map<String, SeguimientoAccionCarrera> byDocenteCi) {
        if (hasText(materiaCodigo)) {
            SeguimientoAccionCarrera match = byMateria.get(materiaCodigo.trim().toUpperCase());
            if (match != null) return match;
        }
        if (hasText(docenteCi)) {
            return byDocenteCi.get(docenteCi.trim().toUpperCase());
        }
        return null;
    }

    private CourseLookup buildCourseLookup() {
        return buildCourseLookup("CBA");
    }

    private CourseLookup buildCourseLookup(String sedeCode) {
        String rawSede = hasText(sedeCode) ? sedeCode.trim().toUpperCase() : "CBA";
        String branchCode = ("CBB".equals(rawSede) || "CBBA".equals(rawSede)) ? "CBA" : rawSede;

        long now = System.currentTimeMillis();
        CachedCourseLookup cached = this.courseLookupCache.get(branchCode);
        if (cached != null && (now - cached.cachedAtMs()) < COURSE_LOOKUP_TTL_MS) {
            return cached.lookup();
        }

        Map<String, String> bySyllabus = new ConcurrentHashMap<>();
        Map<String, String> byCareerAndName = new ConcurrentHashMap<>();
        Map<String, String> byName = new ConcurrentHashMap<>();
        Map<String, String> careerBySyllabus = new ConcurrentHashMap<>();
        Map<String, String> careerByMateriaCode = new ConcurrentHashMap<>();
        Map<String, String> careerByName = new ConcurrentHashMap<>();
        Map<String, String> careerCodeById = new HashMap<>();
        if (this.seaCarreraRepository != null) {
            for (SeaCarrera c : this.seaCarreraRepository.findAll()) {
                if (hasText(c.getId()) && hasText(c.getCodigo())) {
                    careerCodeById.put(c.getId().trim(), c.getCodigo().trim().toUpperCase());
                }
            }
        }
        if (this.seaMateriaRepository != null) {
            for (SeaMateria m : this.seaMateriaRepository.findAll()) {
                String careerCod = hasText(m.getCarreraId()) ? careerCodeById.get(m.getCarreraId().trim()) : null;
                if (hasText(careerCod)) {
                    if (hasText(m.getSyllabusCourseId())) {
                        careerBySyllabus.putIfAbsent(m.getSyllabusCourseId().trim(), careerCod);
                    }
                    if (hasText(m.getId())) {
                        careerBySyllabus.putIfAbsent(m.getId().trim(), careerCod);
                    }
                    if (hasText(m.getNombre())) {
                        careerByName.putIfAbsent(normalizeText(m.getNombre()), careerCod);
                    }
                }
                if (!hasText(m.getCodigo())) continue;
                String cod = m.getCodigo().trim().toUpperCase();
                if (hasText(careerCod)) {
                    careerByMateriaCode.putIfAbsent(cod, careerCod);
                }
                if (hasText(m.getSyllabusCourseId())) {
                    bySyllabus.putIfAbsent(m.getSyllabusCourseId().trim(), cod);
                }
                if (hasText(m.getId())) {
                    bySyllabus.putIfAbsent(m.getId().trim(), cod);
                }
                if (hasText(m.getNombre())) {
                    String norm = normalizeText(m.getNombre());
                    byName.putIfAbsent(norm, cod);
                    if (hasText(careerCod)) {
                        byCareerAndName.putIfAbsent(careerCod + "::" + norm, cod);
                    }
                }
            }
        }

        if (this.gatewayClient != null) {
            try {
                List<CareerDto> careers = this.gatewayClient.getCareers(branchCode);
                if (careers != null && !careers.isEmpty()) {
                    careers.parallelStream()
                            .filter(c -> c != null && hasText(c.code()))
                            .forEach(c -> {
                                String fallbackCareer = c.code().trim().toUpperCase();
                                try {
                                    List<CourseDto> courses = this.gatewayClient.getCourses(branchCode, fallbackCareer);
                                    if (courses == null) return;
                                    for (CourseDto course : courses) {
                                        if (course == null) continue;
                                        String careerCod = hasText(course.careerCode())
                                                ? course.careerCode().trim().toUpperCase()
                                                : fallbackCareer;
                                        String matCod = hasText(course.code())
                                                ? course.code().trim().toUpperCase()
                                                : null;
                                        String normName = hasText(course.name())
                                                ? normalizeText(course.name())
                                                : null;

                                        if (hasText(course.syllabusCourseId())) {
                                            String sid = course.syllabusCourseId().trim();
                                            careerBySyllabus.putIfAbsent(sid, careerCod);
                                            if (matCod != null) bySyllabus.putIfAbsent(sid, matCod);
                                        }
                                        if (hasText(course.id())) {
                                            String cid = course.id().trim();
                                            careerBySyllabus.putIfAbsent(cid, careerCod);
                                            if (matCod != null) bySyllabus.putIfAbsent(cid, matCod);
                                        }
                                        if (matCod != null) {
                                            careerByMateriaCode.putIfAbsent(matCod, careerCod);
                                        }
                                        if (normName != null) {
                                            careerByName.putIfAbsent(normName, careerCod);
                                            if (matCod != null) {
                                                byName.putIfAbsent(normName, matCod);
                                                byCareerAndName.putIfAbsent(careerCod + "::" + normName, matCod);
                                            }
                                        }
                                    }
                                } catch (Exception ex) {
                                    log.debug("Gateway courses skipped for {}/{}: {}", branchCode, fallbackCareer, ex.getMessage());
                                }
                            });
                }
            } catch (Exception ex) {
                log.warn("Gateway careers lookup unavailable for branch {}: {}", branchCode, ex.getMessage());
            }
        }

        CourseLookup lookup = new CourseLookup(bySyllabus, byCareerAndName, byName, careerBySyllabus, careerByMateriaCode, careerByName);
        this.courseLookupCache.put(branchCode, new CachedCourseLookup(now, lookup));
        return lookup;
    }

    private String resolveCareerCode(GroupItemDto g, String resolvedMateriaCode, CourseLookup lookup) {
        if (hasText(g.careerCode())) {
            String raw = g.careerCode().trim().toUpperCase();
            if (!"GENERAL".equals(raw)) {
                return raw;
            }
        }
        if (hasText(g.syllabusCourseId()) && lookup.careerBySyllabus().containsKey(g.syllabusCourseId().trim())) {
            return lookup.careerBySyllabus().get(g.syllabusCourseId().trim());
        }
        if (hasText(resolvedMateriaCode) && lookup.careerByMateriaCode().containsKey(resolvedMateriaCode.trim().toUpperCase())) {
            return lookup.careerByMateriaCode().get(resolvedMateriaCode.trim().toUpperCase());
        }
        if (hasText(g.courseName()) && lookup.careerByName().containsKey(normalizeText(g.courseName()))) {
            return lookup.careerByName().get(normalizeText(g.courseName()));
        }
        return "GENERAL";
    }

    private String resolveMateriaCode(GroupItemDto g, CourseLookup lookup) {
        if (hasText(g.syllabusCourseId()) && lookup.bySyllabus().containsKey(g.syllabusCourseId().trim())) {
            return lookup.bySyllabus().get(g.syllabusCourseId().trim());
        }
        if (hasText(g.courseName())) {
            String norm = normalizeText(g.courseName());
            if (hasText(g.careerCode())) {
                String ck = g.careerCode().trim().toUpperCase() + "::" + norm;
                if (lookup.byCareerAndName().containsKey(ck)) {
                    return lookup.byCareerAndName().get(ck);
                }
            }
            if (lookup.byName().containsKey(norm)) {
                return lookup.byName().get(norm);
            }
        }
        return null;
    }

    private List<NormalizedSlot> extractNormalizedSlots(GroupItemDto g) {
        List<NormalizedSlot> out = new ArrayList<>();
        if (g.schedules() != null && !g.schedules().isEmpty()) {
            for (ScheduleSlotDto s : g.schedules()) {
                String day = normalizeDayToken(s.day());
                LocalTime st = parseStrictTime(s.startTime());
                LocalTime et = parseStrictTime(s.endTime());
                if (day != null && st != null && et != null) {
                    out.add(new NormalizedSlot(day, st, et, s.classroom(), s.campus()));
                }
            }
        }
        if (out.isEmpty() && hasText(g.schedule())) {
            Matcher m = TEXT_SCHEDULE_TIME.matcher(g.schedule());
            if (m.find()) {
                LocalTime st = parseStrictTime(m.group(1));
                LocalTime et = parseStrictTime(m.group(2));
                if (st != null && et != null) {
                    String upper = g.schedule().toUpperCase();
                    for (String d : List.of("LU", "MA", "MI", "JU", "VI", "SA", "DO")) {
                        if (upper.contains(d)) {
                            out.add(new NormalizedSlot(d, st, et, g.classroom(), g.campus()));
                        }
                    }
                }
            }
        }
        return out;
    }

    private static String normalizeDayToken(String raw) {
        if (!hasText(raw)) return null;
        String u = raw.trim().toUpperCase();
        if (u.startsWith("LU") || u.equals("MONDAY")) return "LU";
        if (u.startsWith("MA") || u.equals("TUESDAY")) return "MA";
        if (u.startsWith("MI") || u.startsWith("MIÉ") || u.equals("WEDNESDAY")) return "MI";
        if (u.startsWith("JU") || u.equals("THURSDAY")) return "JU";
        if (u.startsWith("VI") || u.equals("FRIDAY")) return "VI";
        if (u.startsWith("SA") || u.startsWith("SÁ") || u.equals("SATURDAY")) return "SA";
        if (u.startsWith("DO") || u.equals("SUNDAY")) return "DO";
        return u.length() >= 2 ? u.substring(0, 2) : null;
    }

    private static String toSpanishDayToken(DayOfWeek dow) {
        return switch (dow) {
            case MONDAY -> "LU";
            case TUESDAY -> "MA";
            case WEDNESDAY -> "MI";
            case THURSDAY -> "JU";
            case FRIDAY -> "VI";
            case SATURDAY -> "SA";
            case SUNDAY -> "DO";
        };
    }

    private static LocalTime parseTimeOrDefault(String raw, LocalTime fallback) {
        LocalTime parsed = parseStrictTime(raw);
        return parsed != null ? parsed : fallback;
    }

    private static LocalTime parseStrictTime(String raw) {
        if (!hasText(raw)) return null;
        try {
            String clean = raw.trim();
            if (clean.length() == 4 && clean.charAt(1) == ':') {
                clean = "0" + clean;
            }
            return LocalTime.parse(clean.substring(0, Math.min(5, clean.length())));
        } catch (Exception e) {
            return null;
        }
    }

    private ActorInfo resolveCurrentActor() {
        Long userId = null;
        String username = "director.academica";
        TenantInfo info = TenantContext.getTenantInfo();
        if (info != null) {
            userId = info.getUserId();
            if (hasText(info.getUsername())) username = info.getUsername().trim();
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && hasText(auth.getName()) && "director.academica".equals(username)) {
            username = auth.getName().trim();
        }
        String fullName = username;
        if (this.usuarioRepository != null) {
            Usuario u = this.usuarioRepository.findByUsername(username).orElse(null);
            if (u != null) {
                if (userId == null) userId = u.getId();
                String n = (safeStr(u.getNombres()) + " " + safeStr(u.getApellidos())).trim();
                if (!n.isEmpty()) fullName = n;
            }
        }
        return new ActorInfo(userId, username, fullName);
    }

    private AuditoriaInSituSeaDto mapToDto(AuditoriaInSituSea e) {
        return new AuditoriaInSituSeaDto(
                e.getId(), e.getSedeId(), e.getSedeCodigo(), e.getCampus(), e.getAula(),
                e.getSeaGrupoId(), e.getCodigoGrupo(), e.getTipoClase(), e.getCarreraCodigo(),
                e.getMateriaCodigo(), e.getMateriaNombre(), e.getDocenteCi(), e.getDocenteNombre(),
                e.getHorarioClase(), e.getAccionCarreraId(), e.getAuditorUsername(), e.getAuditorNombre(),
                e.getFechaHoraAuditoria(), Boolean.TRUE.equals(e.getDocentePresente()), e.getPuntualidad(),
                Boolean.TRUE.equals(e.getCumpleSaberes()), Boolean.TRUE.equals(e.getCumpleSecuencia()),
                Boolean.TRUE.equals(e.getCumpleInstrumentos()), e.getConcordanciaTema(),
                e.getMomentoObservado(), e.getRecursosVerificados(),
                e.getEstudiantesPresentes() != null ? e.getEstudiantesPresentes() : 0,
                e.getEstudiantesInscritos() != null ? e.getEstudiantesInscritos() : 0,
                e.getResultado(), e.getHallazgos(), e.getHashFirmaDigital()
        );
    }

    private static String sha256(String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] dig = md.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : dig) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return UUID.randomUUID().toString().replace("-", "");
        }
    }

    private static String normalizeText(String raw) {
        return raw == null ? "" : raw.trim().toUpperCase().replaceAll("\\s+", " ");
    }

    private static String sanitizeTeacherName(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("(?i)\\s*\\[object\\s+object\\]", "").trim();
    }

    private static String safeStr(String s) {
        return s == null ? "" : s;
    }

    private static boolean hasText(String s) {
        return s != null && !s.trim().isEmpty();
    }

    private record SedeScope(Long sedeId, String sedeCodigo, String sedeNombre, String branchUuid, boolean locked) {}
    private record ActorInfo(Long userId, String username, String nombreCompleto) {}
    private record NormalizedSlot(String day, LocalTime startTime, LocalTime endTime, String classroom, String campus) {}
    private record CourseLookup(
            Map<String, String> bySyllabus,
            Map<String, String> byCareerAndName,
            Map<String, String> byName,
            Map<String, String> careerBySyllabus,
            Map<String, String> careerByMateriaCode,
            Map<String, String> careerByName) {}
    private record CachedCourseLookup(long cachedAtMs, CourseLookup lookup) {}
}
