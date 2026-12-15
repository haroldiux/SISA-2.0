package bo.edu.unitepc.sisa.api.controller;

import bo.edu.unitepc.sisa.api.dto.gateway.*;
import bo.edu.unitepc.sisa.domain.model.SeaCarrera;
import bo.edu.unitepc.sisa.domain.model.SeaMateria;
import bo.edu.unitepc.sisa.domain.model.SeaSede;
import bo.edu.unitepc.sisa.domain.model.SeaSyncAuditLog;
import bo.edu.unitepc.sisa.domain.repository.SeaSyncAuditLogRepository;
import org.springframework.security.access.prepost.PreAuthorize;
import java.security.Principal;
import java.time.OffsetDateTime;
import bo.edu.unitepc.sisa.domain.repository.SeaCarreraRepository;
import bo.edu.unitepc.sisa.domain.repository.SeaGrupoRepository;
import bo.edu.unitepc.sisa.domain.repository.SeaMateriaRepository;
import bo.edu.unitepc.sisa.domain.repository.SeaSedeRepository;
import bo.edu.unitepc.sisa.infrastructure.gateway.UnitepcGatewayClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

/**
 * Proxy REST Controller serving UNITEPC Gateway Academic Catalog data to frontend clients.
 * Incorporates Cache-Aside and Anti-Corruption Layer (ACL) pattern with local PostgreSQL fallback.
 *
 * @author GentleAI SISA Architecture Team
 */
@RestController
@RequestMapping({"/api/v1/catalogo-academico", "/api/v1/system/catalogo-academico"})
public class CatalogoAcademicoController {

    private static final Logger log = LoggerFactory.getLogger(CatalogoAcademicoController.class);

    private final UnitepcGatewayClient gatewayClient;
    private final SeaSedeRepository seaSedeRepository;
    private final SeaCarreraRepository seaCarreraRepository;
    private final SeaMateriaRepository seaMateriaRepository;
    private final SeaGrupoRepository seaGrupoRepository;
    private final bo.edu.unitepc.sisa.service.SeaDocenteAutoProvisionService seaDocenteAutoProvisionService;
    private final SeaSyncAuditLogRepository seaSyncAuditLogRepository;

    @Autowired(required = false)
    private bo.edu.unitepc.sisa.domain.repository.GestionRepository gestionRepository;

    private static final long CACHE_PERSIST_COOLDOWN_MS = 10 * 60 * 1000L;
    private static final long STUDENTS_CACHE_TTL_MS = 15 * 60 * 1000L;
    private static final long STUDENTS_EMPTY_CACHE_TTL_MS = 2 * 60 * 1000L;

    private record CachedStudentsEntry(List<StudentItemDto> students, long expiresAtMs) {}

    private final AtomicLong lastSedesSyncMs = new AtomicLong(0L);
    private final Map<String, Long> lastCareersSyncByBranch = new ConcurrentHashMap<>();
    private final Map<String, Long> lastCoursesSyncByKey = new ConcurrentHashMap<>();
    private final AtomicLong lastGroupsSyncMs = new AtomicLong(0L);
    private final Map<String, CachedStudentsEntry> studentsByGroupCache = new ConcurrentHashMap<>();
    private final Map<String, CompletableFuture<List<StudentItemDto>>> studentsInFlight = new ConcurrentHashMap<>();

    @Autowired(required = false)
    private CacheManager cacheManager;

    public CatalogoAcademicoController(
            UnitepcGatewayClient gatewayClient,
            SeaSedeRepository seaSedeRepository,
            SeaCarreraRepository seaCarreraRepository,
            SeaMateriaRepository seaMateriaRepository,
            SeaGrupoRepository seaGrupoRepository,
            bo.edu.unitepc.sisa.service.SeaDocenteAutoProvisionService seaDocenteAutoProvisionService,
            SeaSyncAuditLogRepository seaSyncAuditLogRepository) {
        this.gatewayClient = gatewayClient;
        this.seaSedeRepository = seaSedeRepository;
        this.seaCarreraRepository = seaCarreraRepository;
        this.seaMateriaRepository = seaMateriaRepository;
        this.seaGrupoRepository = seaGrupoRepository;
        this.seaDocenteAutoProvisionService = seaDocenteAutoProvisionService;
        this.seaSyncAuditLogRepository = seaSyncAuditLogRepository;
    }

    /**
     * Gateway connection health status endpoint.
     */
    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> getStatus() {
        boolean online = this.gatewayClient.isOnline();
        return ResponseEntity.ok(Map.of(
                "status", online ? "online" : "offline",
                "timestamp", Instant.now().toString(),
                "gateway", "UNITEPC Central Gateway (gw-dev.unitepc.solutions)"
        ));
    }

    /**
     * Sincronización activa y explícita desde el Gateway SEA Central (UNITEPC).
     * Consume sedes, carreras, materias del pensum, grupos, horarios, aulas y auto-aprovisiona docentes.
     */
    @PreAuthorize("hasAnyRole('ROLE_ADMIN', 'ADMIN', 'ROLE_VICERRECTOR_NACIONAL', 'VICERRECTOR_NACIONAL')")
    @PostMapping("/sync")
    public ResponseEntity<Map<String, Object>> syncFromSea(
            @RequestParam(required = false, defaultValue = "CBA") String branchOfficeCode,
            @RequestParam(required = false, defaultValue = "2-2026") String term,
            Principal principal) {

        String ejecutor = (principal != null && principal.getName() != null) ? principal.getName() : "ADMIN_SYSTEM";

        log.info("Iniciando sincronización activa con el Gateway SEA (Sede: {}, Gestión: {})...", branchOfficeCode, term);

        if (!this.gatewayClient.isOnline()) {
            try {
                this.seaSyncAuditLogRepository.save(SeaSyncAuditLog.builder()
                        .tipoSync("GLOBAL")
                        .ejecutadoPor(ejecutor)
                        .ciObjetivo("TODOS")
                        .estado("FALLIDO")
                        .detalle("El Gateway Central SEA (gw-dev.unitepc.solutions) no está accesible. Se mantiene el espejo local seguro.")
                        .creadoEn(OffsetDateTime.now())
                        .build());
            } catch (Exception auditEx) {
                log.warn("No se pudo guardar log de auditoría SEA offline: {}", auditEx.getMessage());
            }

            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of(
                    "status", "error",
                    "code", "SEA_GATEWAY_OFFLINE",
                    "message", "El Gateway Central SEA (gw-dev.unitepc.solutions) no está accesible. Se mantiene el espejo local seguro.",
                    "timestamp", Instant.now().toString()
            ));
        }

        int sedesCount = 0;
        int carrerasCount = 0;
        int materiasCount = 0;
        int gruposCount = 0;
        int docentesCount = 0;

        try {
            // Reset persistence cooldowns on explicit sync
            this.lastSedesSyncMs.set(0L);
            this.lastCareersSyncByBranch.clear();
            this.lastCoursesSyncByKey.clear();
            this.lastGroupsSyncMs.set(0L);

            // 1. Sincronizar Sedes
            List<BranchOfficeDto> sedes = this.gatewayClient.getBranchOffices();
            if (sedes != null && !sedes.isEmpty()) {
                updateLocalSedesCache(sedes);
                sedesCount = sedes.size();
            }

            // 2. Sincronizar Carreras
            List<CareerDto> carreras = this.gatewayClient.getCareers(branchOfficeCode);
            if (carreras != null && !carreras.isEmpty()) {
                updateLocalCareersCache(carreras);
                carrerasCount = carreras.size();

                // 3. Sincronizar Materias de las carreras encontradas
                for (CareerDto car : carreras) {
                    try {
                        List<CourseDto> courses = this.gatewayClient.getCourses(branchOfficeCode, car.code());
                        if (courses != null && !courses.isEmpty()) {
                            updateLocalCoursesCache(courses, branchOfficeCode, car.code());
                            materiasCount += courses.size();
                        }
                    } catch (Exception ex) {
                        log.debug("No se pudieron cargar materias para carrera {}: {}", car.code(), ex.getMessage());
                    }
                }
            }

            // 4. Sincronizar Grupos, Aulas, Horarios y Asignaciones
            List<GroupItemDto> grupos = this.gatewayClient.getGroups(term, branchOfficeCode, null, null);
            if (grupos != null && !grupos.isEmpty()) {
                updateLocalGroupsCache(grupos);
                gruposCount = grupos.size();
            }

            // 5. Auto-aprovisionar y actualizar Docentes en usuarios
            docentesCount = this.seaDocenteAutoProvisionService.syncAllSeaDocentes();

            // 6. Limpiar cachés en memoria para reflejar cambios frescos
            if (this.cacheManager != null) {
                for (String cacheName : this.cacheManager.getCacheNames()) {
                    var cache = this.cacheManager.getCache(cacheName);
                    if (cache != null) {
                        cache.clear();
                    }
                }
            }
            this.studentsByGroupCache.clear();

            try {
                this.seaSyncAuditLogRepository.save(SeaSyncAuditLog.builder()
                        .tipoSync("GLOBAL")
                        .ejecutadoPor(ejecutor)
                        .ciObjetivo("TODOS")
                        .sedesCount(sedesCount)
                        .carrerasCount(carrerasCount)
                        .materiasCount(materiasCount)
                        .gruposCount(gruposCount)
                        .docentesCount(docentesCount)
                        .estado("EXITOSO")
                        .detalle("Sincronización global completada con éxito. Sedes: " + sedesCount + ", Carreras: " + carrerasCount + ", Materias: " + materiasCount + ", Grupos: " + gruposCount + ", Docentes: " + docentesCount)
                        .creadoEn(OffsetDateTime.now())
                        .build());
            } catch (Exception auditEx) {
                log.warn("No se pudo guardar log de auditoría SEA global: {}", auditEx.getMessage());
            }

            Map<String, Object> resp = new LinkedHashMap<>();
            resp.put("status", "success");
            resp.put("source", "UNITEPC Central Gateway (https://gw-dev.unitepc.solutions)");
            resp.put("branchOfficeCode", branchOfficeCode);
            resp.put("term", term);
            resp.put("sedesSynced", sedesCount);
            resp.put("carrerasSynced", carrerasCount);
            resp.put("materiasSynced", materiasCount);
            resp.put("gruposSynced", gruposCount);
            resp.put("docentesProvisioned", docentesCount);
            resp.put("timestamp", Instant.now().toString());
            resp.put("message", "Sincronización completa con SEA realizada con éxito.");

            log.info("Sincronización SEA finalizada con éxito: {} sedes, {} carreras, {} materias, {} grupos, {} docentes.",
                    sedesCount, carrerasCount, materiasCount, gruposCount, docentesCount);

            return ResponseEntity.ok(resp);

        } catch (Exception ex) {
            log.error("Error durante la sincronización activa con el SEA: {}", ex.getMessage(), ex);

            try {
                this.seaSyncAuditLogRepository.save(SeaSyncAuditLog.builder()
                        .tipoSync("GLOBAL")
                        .ejecutadoPor(ejecutor)
                        .ciObjetivo("TODOS")
                        .sedesCount(sedesCount)
                        .carrerasCount(carrerasCount)
                        .materiasCount(materiasCount)
                        .gruposCount(gruposCount)
                        .docentesCount(docentesCount)
                        .estado("FALLIDO")
                        .detalle("Fallo durante la sincronización con el SEA: " + ex.getMessage())
                        .creadoEn(OffsetDateTime.now())
                        .build());
            } catch (Exception auditEx) {
                log.warn("No se pudo guardar log de auditoría SEA con error: {}", auditEx.getMessage());
            }

            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "status", "error",
                    "message", "Fallo durante la sincronización con el SEA: " + ex.getMessage(),
                    "timestamp", Instant.now().toString()
            ));
        }
    }

    /**
     * List all academic branch offices (Sedes).
     * Proxies to gateway with Cache-Aside local fallback.
     */
    @GetMapping("/branchOffices")
    public ResponseEntity<List<BranchOfficeDto>> getBranchOffices() {
        try {
            List<BranchOfficeDto> remote = this.gatewayClient.getBranchOffices();
            if (remote != null && !remote.isEmpty()) {
                // Async/Background cache update
                updateLocalSedesCache(remote);
                return ResponseEntity.ok(remote);
            }
        } catch (Exception ex) {
            log.warn("Gateway branchOffices unreachable ({}), activating local mirror fallback", ex.getMessage());
        }

        // Local mirror fallback
        List<BranchOfficeDto> fallback = this.seaSedeRepository.findAll().stream()
                .map(s -> new BranchOfficeDto(s.getId(), s.getCodigo(), s.getNombre()))
                .toList();
        return ResponseEntity.ok(fallback);
    }

    /**
     * List careers filtered by branch office code.
     */
    @GetMapping("/careers")
    public ResponseEntity<List<CareerDto>> getCareers(
            @RequestParam(required = false) String branchOfficeCode) {
        try {
            List<CareerDto> remote = this.gatewayClient.getCareers(branchOfficeCode);
            if (remote != null && !remote.isEmpty()) {
                updateLocalCareersCache(remote);
                return ResponseEntity.ok(remote);
            }
        } catch (Exception ex) {
            log.warn("Gateway careers unreachable ({}), activating local mirror fallback", ex.getMessage());
        }

        // Local mirror fallback
        List<SeaCarrera> list = (branchOfficeCode != null && !branchOfficeCode.isBlank())
                ? this.seaCarreraRepository.findBySedeCodigo(branchOfficeCode)
                : this.seaCarreraRepository.findAll();

        List<CareerDto> fallback = list.stream()
                .map(c -> new CareerDto(c.getId(), c.getCodigo(), c.getNombre(), c.getSedeCodigo()))
                .toList();
        return ResponseEntity.ok(fallback);
    }

    /**
     * List courses filtered by branch office and career code.
     */
    @GetMapping("/courses")
    public ResponseEntity<List<CourseDto>> getCourses(
            @RequestParam(required = false) String branchOfficeCode,
            @RequestParam(required = false) String careerCode) {
        try {
            List<CourseDto> remote = this.gatewayClient.getCourses(branchOfficeCode, careerCode);
            if (remote != null && !remote.isEmpty()) {
                updateLocalCoursesCache(remote, branchOfficeCode, careerCode);
                return ResponseEntity.ok(remote);
            }
        } catch (Exception ex) {
            log.warn("Gateway courses unreachable ({}), activating local mirror fallback", ex.getMessage());
        }

        // Local mirror fallback
        List<SeaMateria> list;
        if (careerCode != null && !careerCode.isBlank()) {
            Optional<SeaCarrera> carreraOpt = (branchOfficeCode != null && !branchOfficeCode.isBlank()) ? this.seaCarreraRepository.findByCodigoAndSedeCodigo(careerCode, branchOfficeCode) : this.seaCarreraRepository.findFirstByCodigo(careerCode);
            if (carreraOpt.isEmpty()) {
                carreraOpt = this.seaCarreraRepository.findFirstByCodigo(careerCode);
            }
            if (carreraOpt.isPresent()) {
                list = this.seaMateriaRepository.findByCarreraId(carreraOpt.get().getId());
            } else {
                list = this.seaMateriaRepository.findAll();
            }
        } else {
            list = this.seaMateriaRepository.findAll();
        }

        List<CourseDto> fallback = list.stream()
                .map(m -> new CourseDto(
                        m.getId(),
                        m.getCodigo(),
                        m.getNombre(),
                        m.getSemestre() != null ? m.getSemestre().intValue() : 1,
                        m.getSyllabusCourseId(),
                        careerCode
                ))
                .toList();
        return ResponseEntity.ok(fallback);
    }

    /**
     * List groups filtered by term, branchOfficeId, careerId, syllabusCourseId, or teacherCi.
     */
    @GetMapping("/groups")
    public ResponseEntity<List<GroupItemDto>> getGroups(
            @RequestParam(required = false) String term,
            @RequestParam(required = false) String branchOfficeId,
            @RequestParam(required = false) String careerId,
            @RequestParam(required = false) String syllabusCourseId,
            @RequestParam(required = false) String teacherCi) {
        try {
            List<GroupItemDto> remote = this.gatewayClient.getGroups(term, branchOfficeId, careerId, syllabusCourseId);
            if (remote != null && !remote.isEmpty()) {
                Map<String, GroupItemDto> dedupedRemote = new LinkedHashMap<>();
                int anonIdx = 0;
                for (GroupItemDto g : remote) {
                    if (teacherCi != null && !teacherCi.isBlank() && !teacherCi.equalsIgnoreCase(g.teacherCi())) {
                        continue;
                    }
                    String key = (g.id() != null && !g.id().isBlank()) ? g.id().trim() : ("_anon_" + (anonIdx++));
                    dedupedRemote.putIfAbsent(key, g);
                }
                return ResponseEntity.ok(new ArrayList<>(dedupedRemote.values()));
            }
        } catch (Exception ex) {
            log.warn("Gateway groups unreachable ({}), activating local mirror fallback", ex.getMessage());
        }

        // Local mirror fallback enriched with SeaMateria / SeaCarrera metadata
        var query = (teacherCi != null && !teacherCi.isBlank())
                ? this.seaGrupoRepository.findByDocenteCi(teacherCi)
                : this.seaGrupoRepository.findAll();

        Map<String, SeaMateria> matById = new HashMap<>();
        if (this.seaMateriaRepository != null) {
            for (SeaMateria sm : this.seaMateriaRepository.findAll()) {
                if (sm.getId() != null) matById.put(sm.getId(), sm);
            }
        }
        Map<String, SeaCarrera> carById = new HashMap<>();
        boolean careerFilterMatchedLocal = false;
        if (this.seaCarreraRepository != null) {
            for (SeaCarrera sc : this.seaCarreraRepository.findAll()) {
                if (sc.getId() != null) carById.put(sc.getId(), sc);
                if (careerId != null && !careerId.isBlank()
                        && (careerId.equalsIgnoreCase(sc.getId()) || careerId.equalsIgnoreCase(sc.getCodigo()))) {
                    careerFilterMatchedLocal = true;
                }
            }
        }
        final boolean applyCareerFilter = careerFilterMatchedLocal;

        List<GroupItemDto> fallback = query.stream()
                .filter(g -> {
                    SeaMateria mat = g.getMateriaId() != null ? matById.get(g.getMateriaId()) : null;
                    if (syllabusCourseId != null && !syllabusCourseId.isBlank() && mat != null) {
                        String syl = mat.getSyllabusCourseId() != null ? mat.getSyllabusCourseId() : mat.getId();
                        if (!syllabusCourseId.equalsIgnoreCase(syl) && !syllabusCourseId.equalsIgnoreCase(mat.getId())) {
                            return false;
                        }
                    }
                    if (applyCareerFilter && mat != null && mat.getCarreraId() != null) {
                        SeaCarrera sc = carById.get(mat.getCarreraId());
                        if (sc != null && !careerId.equalsIgnoreCase(sc.getId()) && !careerId.equalsIgnoreCase(sc.getCodigo())) {
                            return false;
                        }
                    }
                    return true;
                })
                .map(g -> {
                    SeaMateria mat = g.getMateriaId() != null ? matById.get(g.getMateriaId()) : null;
                    SeaCarrera sc = (mat != null && mat.getCarreraId() != null) ? carById.get(mat.getCarreraId()) : null;
                    return new GroupItemDto(
                            g.getId(),
                            g.getCodigoGrupo(),
                            g.getTipoClase(),
                            g.getDocenteNombre(),
                            g.getDocenteCi(),
                            g.getAula(),
                            g.getHorario(),
                            g.getCampus(),
                            mat != null ? mat.getNombre() : null,
                            sc != null ? sc.getCodigo() : null,
                            mat != null ? (mat.getSyllabusCourseId() != null ? mat.getSyllabusCourseId() : mat.getId()) : g.getMateriaId(),
                            null,
                            parseHorarioToSlots(g.getHorario(), g.getAula(), g.getCampus()),
                            g.getGroupLinkId(),
                            g.getIsLead(),
                            sc != null ? sc.getId() : null,
                            branchOfficeId
                    );
                })
                .toList();
        return ResponseEntity.ok(fallback);
    }

    /**
     * List all distinct teachers (Docentes) available in the system catalog.
     * Prioritizes live UNITEPC Gateway data and updates PostgreSQL local mirror cache.
     */
    @Cacheable(value = "catalogo-docentes", key = "#branchOfficeId != null ? #branchOfficeId : 'default'")
    @GetMapping("/docentes")
    public ResponseEntity<List<DocenteItemDto>> getDocentes(
            @RequestParam(required = false, defaultValue = "ea4fb26e-11a9-452f-9bae-4962de2dd931") String branchOfficeId) {
        List<GroupItemDto> allGruposDtos = null;
        try {
            List<GroupItemDto> remote = this.gatewayClient.getGroups("2-2026", branchOfficeId, null, null);
            if (remote != null && !remote.isEmpty()) {
                allGruposDtos = remote;
                // Sync remote groups to local cache
                updateLocalGroupsCache(remote);
            }
        } catch (Exception ex) {
            log.warn("Gateway groups unreachable for docentes list ({}), falling back to local database", ex.getMessage());
        }

        if (allGruposDtos != null && !allGruposDtos.isEmpty()) {
            // Group by teacher CI from remote gateway response
            Map<String, List<GroupItemDto>> porCi = allGruposDtos.stream()
                    .filter(g -> g.teacherCi() != null && !g.teacherCi().isBlank())
                    .collect(java.util.stream.Collectors.groupingBy(GroupItemDto::teacherCi));

            List<DocenteItemDto> remoteDocentes = porCi.entrySet().stream()
                    .map(entry -> {
                        String ci = entry.getKey();
                        var gruposDocente = entry.getValue();
                        var primerGrupo = gruposDocente.get(0);
                        String nombre = primerGrupo.teacherName();
                        String email = deriveTeacherEmail(nombre, ci);

                        List<String> materiasNombres = gruposDocente.stream()
                                .map(g -> (g.courseName() != null ? g.courseName() : (g.name() != null ? g.name() : "Materia Asignada")))
                                .distinct()
                                .toList();

                        return new DocenteItemDto(
                                ci,
                                nombre,
                                email,
                                null,
                                primerGrupo.careerCode(),
                                materiasNombres,
                                gruposDocente
                        );
                    })
                    .toList();

            return ResponseEntity.ok(remoteDocentes);
        }

        // Local mirror fallback
        var allGrupos = this.seaGrupoRepository.findAll();
        Set<String> allMatIds = allGrupos.stream()
                .map(bo.edu.unitepc.sisa.domain.model.SeaGrupo::getMateriaId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<String, SeaMateria> matById = allMatIds.isEmpty()
                ? Collections.emptyMap()
                : this.seaMateriaRepository.findAllById(allMatIds).stream()
                        .collect(Collectors.toMap(SeaMateria::getId, m -> m, (a, b) -> a));

        Map<String, List<bo.edu.unitepc.sisa.domain.model.SeaGrupo>> porCi = allGrupos.stream()
                .filter(g -> g.getDocenteCi() != null && !g.getDocenteCi().isBlank())
                .collect(java.util.stream.Collectors.groupingBy(bo.edu.unitepc.sisa.domain.model.SeaGrupo::getDocenteCi));

        List<DocenteItemDto> result = porCi.entrySet().stream()
                .map(entry -> {
                    String ci = entry.getKey();
                    var gruposDocente = entry.getValue();
                    var primerGrupo = gruposDocente.get(0);
                    String nombre = primerGrupo.getDocenteNombre();
                    String email = deriveTeacherEmail(nombre, ci);

                    List<String> materiasNombres = gruposDocente.stream()
                            .map(g -> {
                                String matId = g.getMateriaId();
                                if (matId != null) {
                                    SeaMateria mat = matById.get(matId);
                                    return mat != null ? (mat.getCodigo() + " - " + mat.getNombre()) : matId;
                                }
                                return "Materia Asignada";
                            })
                            .distinct()
                            .toList();

                    List<GroupItemDto> groupDtos = gruposDocente.stream()
                            .map(g -> new GroupItemDto(
                                    g.getId(),
                                    g.getCodigoGrupo(),
                                    g.getTipoClase(),
                                    g.getDocenteNombre(),
                                    g.getDocenteCi(),
                                    g.getAula(),
                                    g.getHorario(),
                                    g.getCampus(),
                                    null
                            ))
                            .toList();

                    return new DocenteItemDto(
                            ci,
                            nombre,
                            email,
                            null,
                            null,
                            materiasNombres,
                            groupDtos
                    );
                })
                .toList();

        return ResponseEntity.ok(result);
    }

    /**
     * List courses assigned to a specific teacher by CI.
     */
    @GetMapping("/docentes/{ci}/materias")
    public ResponseEntity<List<CourseDto>> getDocenteMaterias(@PathVariable String ci) {
        var grupos = this.seaGrupoRepository.findByDocenteCiFlexible(ci);
        List<String> materiaIds = grupos.stream()
                .map(bo.edu.unitepc.sisa.domain.model.SeaGrupo::getMateriaId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();

        List<SeaMateria> cachedEntities = materiaIds.isEmpty()
                ? Collections.emptyList()
                : this.seaMateriaRepository.findAllById(materiaIds);

        List<CourseDto> fallbackCourses = cachedEntities.stream()
                .map(m -> new CourseDto(
                        m.getId(),
                        m.getCodigo(),
                        m.getNombre(),
                        m.getSemestre() != null ? m.getSemestre().intValue() : 1,
                        m.getSyllabusCourseId(),
                        m.getCarreraId()
                ))
                .toList();

        // Always enrich from live SEA Gateway so real course codes, credits, theoryHours, practiceHours & semester are returned
        try {
            List<GroupItemDto> remoteGroups = this.gatewayClient.getGroups("2-2026", null, null, null);
            List<GroupItemDto> teacherGroups = remoteGroups.stream()
                    .filter(g -> ci.equalsIgnoreCase(g.teacherCi()))
                    .toList();

            Map<String, String> branchCareerPairs = new LinkedHashMap<>();
            for (GroupItemDto g : teacherGroups) {
                String branchCode = (g.branchOfficeId() != null && !g.branchOfficeId().isBlank())
                        ? this.gatewayClient.resolveBranchOfficeCodeById(g.branchOfficeId())
                        : "CBA";
                String careerKey = (g.careerId() != null && !g.careerId().isBlank())
                        ? g.careerId().trim()
                        : (g.careerCode() != null ? g.careerCode().trim() : null);
                if (careerKey != null && !careerKey.isBlank()) {
                    branchCareerPairs.putIfAbsent(branchCode + "::" + careerKey, branchCode);
                }
            }

            Map<String, CourseDto> syllabusMap = new HashMap<>();
            for (String pair : branchCareerPairs.keySet()) {
                String[] parts = pair.split("::", 2);
                String branchCode = parts[0];
                String careerKey = parts[1];
                try {
                    List<CourseDto> careerCourses = this.gatewayClient.getCourses(branchCode, careerKey);
                    for (CourseDto c : careerCourses) {
                        if (c.syllabusCourseId() != null) {
                            syllabusMap.putIfAbsent(c.syllabusCourseId(), c);
                        }
                        if (c.id() != null) {
                            syllabusMap.putIfAbsent(c.id(), c);
                        }
                        if (c.name() != null) {
                            syllabusMap.putIfAbsent(careerKey.toUpperCase() + "_" + c.name().trim().toUpperCase(), c);
                        }
                    }
                } catch (Exception ignored) {}
            }

            List<CourseDto> resolvedCourses = new ArrayList<>();
            Set<String> seenCourseIds = new HashSet<>();
            List<SeaMateria> healedMaterias = new ArrayList<>();
            Map<String, SeaMateria> existingMap = cachedEntities.stream()
                    .collect(Collectors.toMap(SeaMateria::getId, m -> m, (a, b) -> a));

            for (GroupItemDto g : teacherGroups) {
                CourseDto matched = null;
                if (g.syllabusCourseId() != null && syllabusMap.containsKey(g.syllabusCourseId())) {
                    matched = syllabusMap.get(g.syllabusCourseId());
                } else if (g.courseName() != null && g.careerId() != null) {
                    matched = syllabusMap.get(g.careerId().toUpperCase() + "_" + g.courseName().trim().toUpperCase());
                } else if (g.courseName() != null && g.careerCode() != null) {
                    matched = syllabusMap.get(g.careerCode().toUpperCase() + "_" + g.courseName().trim().toUpperCase());
                }
                if (matched != null) {
                    if ((matched.careerCode() == null || matched.careerCode().isBlank()) && g.careerCode() != null) {
                        matched = new CourseDto(
                                matched.id(), matched.code(), matched.name(), matched.semester(),
                                matched.syllabusCourseId(), g.careerCode(), matched.credits(),
                                matched.theoryHours(), matched.practiceHours());
                    }
                    String sid = matched.syllabusCourseId() != null ? matched.syllabusCourseId() : matched.id();
                    if (sid != null && matched.code() != null && !matched.code().isBlank()) {
                        SeaMateria existing = existingMap.get(sid);
                        if (existing == null || existing.getCodigo() == null
                                || existing.getCodigo().toUpperCase().startsWith("MAT-")
                                || (matched.semester() != null && (existing.getSemestre() == null || existing.getSemestre().intValue() != matched.semester()))) {
                            String seaCarreraId = existing != null ? existing.getCarreraId() : null;
                            if (seaCarreraId == null && g.careerCode() != null && this.seaCarreraRepository != null) {
                                seaCarreraId = this.seaCarreraRepository.findFirstByCodigo(g.careerCode())
                                        .map(SeaCarrera::getId).orElse(null);
                            }
                            healedMaterias.add(new SeaMateria(
                                    sid,
                                    matched.code().trim(),
                                    matched.name() != null ? matched.name() : g.courseName(),
                                    matched.semester() != null ? matched.semester().shortValue() : (short) 1,
                                    sid,
                                    seaCarreraId));
                        }
                    }
                    String uniqueKey = (matched.syllabusCourseId() != null ? matched.syllabusCourseId() : matched.code())
                            + "_" + (g.careerCode() != null ? g.careerCode() : "");
                    if (seenCourseIds.add(uniqueKey)) {
                        resolvedCourses.add(matched);
                    }
                }
            }
            if (!healedMaterias.isEmpty()) {
                try {
                    this.seaMateriaRepository.saveAll(healedMaterias);
                } catch (Exception ex) {
                    log.debug("Could not heal sea_materias for CI {}: {}", ci, ex.getMessage());
                }
            }
            if (!resolvedCourses.isEmpty()) {
                return ResponseEntity.ok(resolvedCourses);
            }
        } catch (Exception ex) {
            log.warn("Failed to dynamically resolve teacher courses from Gateway for CI {}: {}", ci, ex.getMessage());
        }

        return ResponseEntity.ok(fallbackCourses);
    }

    /**
     * Helper to derive an official institutional email for display.
     */
    private String deriveTeacherEmail(String nombreCompleto, String ci) {
        if (nombreCompleto == null) return "docente@unitepc.edu.bo";
        String clean = nombreCompleto.toLowerCase()
                .replace("ing.", "")
                .replace("lic.", "")
                .replace("dr.", "")
                .replace("dra.", "")
                .replace("msc.", "")
                .trim();
        String[] parts = clean.split("\\s+");
        if (parts.length >= 2) {
            return parts[0] + "." + parts[1] + "@unitepc.edu.bo";
        }
        return "docente." + ci.replaceAll("[^0-9]", "") + "@unitepc.edu.bo";
    }

    /**
     * Resolve enrolled students by group ID with 15-minute in-memory TTL cache and in-flight deduplication.
     */
    private List<StudentItemDto> resolveStudentsByGroup(String groupId, boolean forceRefresh) {
        String key = groupId != null ? groupId.trim() : "";
        if (key.isBlank()) {
            return Collections.emptyList();
        }
        long now = System.currentTimeMillis();
        if (!forceRefresh) {
            CachedStudentsEntry cached = this.studentsByGroupCache.get(key);
            if (cached != null && now < cached.expiresAtMs()) {
                return cached.students();
            }
        }

        CompletableFuture<List<StudentItemDto>> created = new CompletableFuture<>();
        CompletableFuture<List<StudentItemDto>> existing = this.studentsInFlight.putIfAbsent(key, created);
        if (existing != null) {
            return existing.join();
        }

        try {
            if (!forceRefresh) {
                CachedStudentsEntry cachedAfterWait = this.studentsByGroupCache.get(key);
                if (cachedAfterWait != null && System.currentTimeMillis() < cachedAfterWait.expiresAtMs()) {
                    created.complete(cachedAfterWait.students());
                    return cachedAfterWait.students();
                }
            }
            List<StudentItemDto> remote = this.gatewayClient.getStudentsByGroup(key);
            List<StudentItemDto> normalized = remote != null ? List.copyOf(remote) : Collections.emptyList();
            long ttl = normalized.isEmpty() ? STUDENTS_EMPTY_CACHE_TTL_MS : STUDENTS_CACHE_TTL_MS;
            this.studentsByGroupCache.put(key, new CachedStudentsEntry(normalized, System.currentTimeMillis() + ttl));
            created.complete(normalized);
            return normalized;
        } catch (Exception ex) {
            log.warn("Gateway students/byGroup unreachable for group {} ({}), checking stale cache", key, ex.getMessage());
            CachedStudentsEntry stale = this.studentsByGroupCache.get(key);
            List<StudentItemDto> fallback = stale != null ? stale.students() : Collections.emptyList();
            created.complete(fallback);
            return fallback;
        } finally {
            this.studentsInFlight.remove(key, created);
        }
    }

    /**
     * List enrolled students by group ID.
     */
    @GetMapping("/students/byGroup")
    public ResponseEntity<List<StudentItemDto>> getStudentsByGroup(
            @RequestParam String groupId,
            @RequestParam(defaultValue = "false") boolean forceRefresh) {
        return ResponseEntity.ok(resolveStudentsByGroup(groupId, forceRefresh));
    }

    /**
     * Batch-resolve enrolled students for multiple group IDs in parallel.
     */
    @GetMapping("/students/byGroups")
    public ResponseEntity<Map<String, List<StudentItemDto>>> getStudentsByGroups(
            @RequestParam List<String> groupIds,
            @RequestParam(defaultValue = "false") boolean forceRefresh) {
        if (groupIds == null || groupIds.isEmpty()) {
            return ResponseEntity.ok(Collections.emptyMap());
        }
        List<String> distinctIds = groupIds.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .distinct()
                .limit(20)
                .toList();
        if (distinctIds.isEmpty()) {
            return ResponseEntity.ok(Collections.emptyMap());
        }
        Map<String, CompletableFuture<List<StudentItemDto>>> futures = new LinkedHashMap<>();
        for (String gid : distinctIds) {
            futures.put(gid, CompletableFuture.supplyAsync(() -> resolveStudentsByGroup(gid, forceRefresh)));
        }
        Map<String, List<StudentItemDto>> result = new LinkedHashMap<>();
        for (Map.Entry<String, CompletableFuture<List<StudentItemDto>>> entry : futures.entrySet()) {
            try {
                result.put(entry.getKey(), entry.getValue().join());
            } catch (Exception ex) {
                result.put(entry.getKey(), Collections.emptyList());
            }
        }
        return ResponseEntity.ok(result);
    }

    /**
     * List campuses filtered by branch office ID.
     */
    @GetMapping("/campuses")
    public ResponseEntity<List<CampusDto>> getCampuses(
            @RequestParam(required = false) String branchOfficeId) {
        try {
            List<CampusDto> remote = this.gatewayClient.getCampuses(branchOfficeId);
            return ResponseEntity.ok(remote != null ? remote : Collections.emptyList());
        } catch (Exception ex) {
            log.warn("Gateway campuses unreachable ({}), returning empty fallback", ex.getMessage());
            return ResponseEntity.ok(Collections.emptyList());
        }
    }

    /**
     * List all academic timeframes.
     */
    @GetMapping("/timeFrames")
    public ResponseEntity<List<TimeFrameDto>> getTimeFrames() {
        try {
            List<TimeFrameDto> remote = this.gatewayClient.getTimeFrames();
            if (remote != null && !remote.isEmpty()) {
                return ResponseEntity.ok(remote);
            }
        } catch (Exception ex) {
            log.warn("Gateway timeFrames unreachable ({}), resolving from gestiones table", ex.getMessage());
        }
        if (this.gestionRepository != null) {
            List<TimeFrameDto> dbFrames = this.gestionRepository.findAll().stream()
                    .map(g -> new TimeFrameDto(
                            String.valueOf(g.getId()),
                            g.getCodigo(),
                            null,
                            null,
                            g.getEstado() == bo.edu.unitepc.sisa.domain.enums.EstadoGestion.EN_CURSO))
                    .toList();
            if (!dbFrames.isEmpty()) {
                return ResponseEntity.ok(dbFrames);
            }
        }
        return ResponseEntity.ok(Collections.emptyList());
    }

    /**
     * Get active academic timeframe.
     */
    @GetMapping("/timeFrames/active")
    public ResponseEntity<TimeFrameDto> getActiveTimeFrame() {
        try {
            TimeFrameDto remote = this.gatewayClient.getActiveTimeFrame();
            if (remote != null) {
                return ResponseEntity.ok(remote);
            }
        } catch (Exception ex) {
            log.warn("Gateway timeFrames/active unreachable ({}), resolving from gestiones table", ex.getMessage());
        }
        if (this.gestionRepository != null) {
            return this.gestionRepository.findByEstado(bo.edu.unitepc.sisa.domain.enums.EstadoGestion.EN_CURSO)
                    .stream().findFirst()
                    .map(g -> ResponseEntity.ok(new TimeFrameDto(String.valueOf(g.getId()), g.getCodigo(), null, null, true)))
                    .orElse(ResponseEntity.noContent().build());
        }
        return ResponseEntity.noContent().build();
    }

    /**
     * List academic timeframes by career and branch office.
     */
    @GetMapping("/timeFrameCareers")
    public ResponseEntity<List<TimeFrameDto>> getTimeFrameCareers(
            @RequestParam(required = false, defaultValue = "CBA") String branchOfficeCode,
            @RequestParam(required = false, defaultValue = "CARCCP") String careerCode) {
        try {
            List<TimeFrameDto> remote = this.gatewayClient.getTimeFrameCareers(branchOfficeCode, careerCode);
            return ResponseEntity.ok(remote != null ? remote : Collections.emptyList());
        } catch (Exception ex) {
            log.warn("Gateway timeFrameCareers unreachable ({}), returning empty list", ex.getMessage());
            return ResponseEntity.ok(Collections.emptyList());
        }
    }

    /**
     * Get active academic timeframe by career and branch office.
     */
    @GetMapping("/timeFrameCareers/active")
    public ResponseEntity<TimeFrameDto> getActiveTimeFrameCareer(
            @RequestParam(required = false, defaultValue = "CBA") String branchOfficeCode,
            @RequestParam(required = false, defaultValue = "CARCCP") String careerCode) {
        try {
            TimeFrameDto remote = this.gatewayClient.getActiveTimeFrameCareer(branchOfficeCode, careerCode);
            if (remote != null) {
                return ResponseEntity.ok(remote);
            }
        } catch (Exception ex) {
            log.warn("Gateway timeFrameCareers/active unreachable ({}), checking gestiones", ex.getMessage());
        }
        if (this.gestionRepository != null) {
            return this.gestionRepository.findByEstado(bo.edu.unitepc.sisa.domain.enums.EstadoGestion.EN_CURSO)
                    .stream().findFirst()
                    .map(g -> ResponseEntity.ok(new TimeFrameDto(
                            String.valueOf(g.getId()), g.getCodigo(), null, null, true, branchOfficeCode, careerCode)))
                    .orElse(ResponseEntity.noContent().build());
        }
        return ResponseEntity.noContent().build();
    }

    /**
     * Get analytical program for a course (currently on hold / en pausa in SEA).
     */
    @GetMapping("/analyticalProgram")
    public ResponseEntity<Map<String, Object>> getAnalyticalProgram(
            @RequestParam String courseCode,
            @RequestParam(required = false, defaultValue = "CBA") String branchOfficeCode,
            @RequestParam(required = false, defaultValue = "CARCCP") String careerCode) {
        var resultOpt = this.gatewayClient.getAnalyticalProgram(courseCode, branchOfficeCode, careerCode);
        if (resultOpt.isPresent()) {
            return ResponseEntity.ok(resultOpt.get());
        }
        return ResponseEntity.ok(Map.of(
                "status", "on-hold",
                "message", "El programa analÃ­tico central estÃ¡ temporalmente en pausa en la pasarela SEA.",
                "courseCode", courseCode,
                "branchOfficeCode", branchOfficeCode,
                "careerCode", careerCode
        ));
    }

    // --- Private Cache-Aside synchronizers ---

    private boolean tryAcquireSyncSlot(AtomicLong tracker) {
        long now = System.currentTimeMillis();
        long prev = tracker.get();
        if (prev != 0L && (now - prev) < CACHE_PERSIST_COOLDOWN_MS) {
            return false;
        }
        return tracker.compareAndSet(prev, now);
    }

    private boolean tryAcquireKeyedSyncSlot(Map<String, Long> map, String key) {
        long now = System.currentTimeMillis();
        Long prev = map.get(key);
        if (prev != null && (now - prev) < CACHE_PERSIST_COOLDOWN_MS) {
            return false;
        }
        map.put(key, now);
        return true;
    }

    private void updateLocalSedesCache(List<BranchOfficeDto> dtos) {
        if (!tryAcquireSyncSlot(this.lastSedesSyncMs)) return;
        try {
            for (BranchOfficeDto dto : dtos) {
                if (dto.id() != null && dto.code() != null) {
                    this.seaSedeRepository.save(new SeaSede(dto.id(), dto.code(), dto.name()));
                }
            }
        } catch (Exception e) {
            log.debug("Could not persist sedes cache: {}", e.getMessage());
        }
    }

    private void updateLocalCareersCache(List<CareerDto> dtos) {
        if (dtos == null || dtos.isEmpty()) return;
        String key = dtos.get(0).branchOfficeCode() != null ? dtos.get(0).branchOfficeCode() : "DEFAULT";
        if (!tryAcquireKeyedSyncSlot(this.lastCareersSyncByBranch, key)) return;
        try {
            List<SeaCarrera> toSave = new ArrayList<>();
            for (CareerDto dto : dtos) {
                if (dto.id() != null && dto.code() != null) {
                    toSave.add(new SeaCarrera(dto.id(), dto.code(), dto.name(), dto.branchOfficeCode()));
                }
            }
            if (!toSave.isEmpty()) {
                this.seaCarreraRepository.saveAll(toSave);
            }
        } catch (Exception e) {
            log.debug("Could not persist careers cache: {}", e.getMessage());
        }
    }

    private void updateLocalCoursesCache(List<CourseDto> dtos) {
        updateLocalCoursesCache(dtos, null, null);
    }

    private void updateLocalCoursesCache(List<CourseDto> dtos, String branchOfficeCode, String careerCode) {
        if (dtos == null || dtos.isEmpty()) return;
        String bKey = (branchOfficeCode != null && !branchOfficeCode.isBlank()) ? branchOfficeCode : "CBA";
        String cKey = (careerCode != null && !careerCode.isBlank())
                ? careerCode
                : (dtos.get(0).careerCode() != null ? dtos.get(0).careerCode() : "ALL");
        if (!tryAcquireKeyedSyncSlot(this.lastCoursesSyncByKey, bKey + "_" + cKey)) return;
        try {
            List<SeaMateria> toSave = new ArrayList<>();
            for (CourseDto dto : dtos) {
                if (dto.id() != null && dto.code() != null) {
                    toSave.add(new SeaMateria(
                            dto.id(),
                            dto.code(),
                            dto.name(),
                            dto.semester() != null ? dto.semester().shortValue() : (short) 1,
                            dto.syllabusCourseId(),
                            dto.careerCode()
                    ));
                }
            }
            if (!toSave.isEmpty()) {
                this.seaMateriaRepository.saveAll(toSave);
            }
        } catch (Exception e) {
            log.debug("Could not persist courses cache: {}", e.getMessage());
        }
    }

    private void updateLocalGroupsCache(List<GroupItemDto> remoteGroups) {
        if (remoteGroups == null || remoteGroups.isEmpty()) return;
        if (!tryAcquireSyncSlot(this.lastGroupsSyncMs)) return;
        try {
            Set<String> neededMatIds = new LinkedHashSet<>();
            Set<String> groupIds = new LinkedHashSet<>();
            for (GroupItemDto dto : remoteGroups) {
                if (dto.id() == null) continue;
                groupIds.add(dto.id());
                neededMatIds.add(dto.syllabusCourseId() != null ? dto.syllabusCourseId() : "mat-gen");
            }

            Map<String, SeaCarrera> carrerasByCode = new HashMap<>();
            if (this.seaCarreraRepository != null) {
                for (SeaCarrera sc : this.seaCarreraRepository.findAll()) {
                    if (sc.getCodigo() != null) {
                        carrerasByCode.putIfAbsent(sc.getCodigo(), sc);
                    }
                }
            }

            if (this.seaMateriaRepository != null && !neededMatIds.isEmpty()) {
                Map<String, CourseDto> gwCoursesBySyllabus = new HashMap<>();
                Map<String, String> branchCareerPairs = new LinkedHashMap<>();
                for (GroupItemDto dto : remoteGroups) {
                    String bc = (dto.branchOfficeId() != null && !dto.branchOfficeId().isBlank())
                            ? this.gatewayClient.resolveBranchOfficeCodeById(dto.branchOfficeId())
                            : "CBA";
                    String ck = (dto.careerId() != null && !dto.careerId().isBlank())
                            ? dto.careerId().trim()
                            : (dto.careerCode() != null ? dto.careerCode().trim() : null);
                    if (ck != null && !ck.isBlank()) {
                        branchCareerPairs.putIfAbsent(bc + "::" + ck, bc);
                    }
                }
                for (String pair : branchCareerPairs.keySet()) {
                    String[] parts = pair.split("::", 2);
                    try {
                        for (CourseDto c : this.gatewayClient.getCourses(parts[0], parts[1])) {
                            if (c.syllabusCourseId() != null) gwCoursesBySyllabus.putIfAbsent(c.syllabusCourseId(), c);
                            if (c.id() != null) gwCoursesBySyllabus.putIfAbsent(c.id(), c);
                        }
                    } catch (Exception ignored) {}
                }

                Map<String, SeaMateria> existingMatMap = new HashMap<>();
                for (SeaMateria sm : this.seaMateriaRepository.findAllById(neededMatIds)) {
                    existingMatMap.put(sm.getId(), sm);
                }
                Map<String, SeaMateria> materiasToSave = new LinkedHashMap<>();
                for (GroupItemDto dto : remoteGroups) {
                    if (dto.id() == null) continue;
                    String matId = dto.syllabusCourseId() != null ? dto.syllabusCourseId() : "mat-gen";
                    if (materiasToSave.containsKey(matId)) continue;
                    CourseDto realCourse = gwCoursesBySyllabus.get(matId);
                    SeaMateria existing = existingMatMap.get(matId);
                    boolean needsSave = existing == null
                            || (realCourse != null && realCourse.code() != null && !realCourse.code().isBlank()
                            && (existing.getCodigo() == null || existing.getCodigo().toUpperCase().startsWith("MAT-") || !existing.getCodigo().equalsIgnoreCase(realCourse.code())));
                    if (needsSave) {
                        String matName = (realCourse != null && realCourse.name() != null)
                                ? realCourse.name()
                                : (dto.courseName() != null ? dto.courseName() : "Materia " + matId);
                        String matCode = (realCourse != null && realCourse.code() != null && !realCourse.code().isBlank())
                                ? realCourse.code().trim()
                                : (existing != null && existing.getCodigo() != null ? existing.getCodigo() : (matId.length() <= 30 ? matId : "MAT-" + matId.substring(0, 10)));
                        short sem = (realCourse != null && realCourse.semester() != null)
                                ? realCourse.semester().shortValue()
                                : (existing != null && existing.getSemestre() != null ? existing.getSemestre() : (short) 1);
                        SeaCarrera sc = dto.careerCode() != null ? carrerasByCode.get(dto.careerCode()) : null;
                        String seaCarreraId = (existing != null && existing.getCarreraId() != null) ? existing.getCarreraId() : (sc != null ? sc.getId() : null);
                        materiasToSave.put(matId, new SeaMateria(matId, matCode, matName, sem, matId, seaCarreraId));
                    }
                }
                if (!materiasToSave.isEmpty()) {
                    this.seaMateriaRepository.saveAll(materiasToSave.values());
                }
            }

            Map<String, bo.edu.unitepc.sisa.domain.model.SeaGrupo> existingGrupos = new HashMap<>();
            if (!groupIds.isEmpty()) {
                for (var g : this.seaGrupoRepository.findAllById(groupIds)) {
                    existingGrupos.put(g.getId(), g);
                }
            }

            Map<String, bo.edu.unitepc.sisa.domain.model.SeaGrupo> gruposToSave = new LinkedHashMap<>(remoteGroups.size());
            for (GroupItemDto dto : remoteGroups) {
                if (dto.id() == null) continue;
                var g = gruposToSave.getOrDefault(dto.id(), existingGrupos.get(dto.id()));
                if (g == null) {
                    g = new bo.edu.unitepc.sisa.domain.model.SeaGrupo(
                            dto.id(),
                            dto.name() != null ? dto.name() : "G1",
                            dto.classType() != null ? dto.classType() : "TEORICA",
                            dto.teacherName() != null ? dto.teacherName() : "DOCENTE UNITEPC",
                            dto.teacherCi() != null ? dto.teacherCi() : "0000000",
                            dto.schedule() != null ? dto.schedule() : "Horario regular",
                            dto.classroom() != null ? dto.classroom() : "Aula 101",
                            dto.campus() != null ? dto.campus() : "Campus Central",
                            dto.syllabusCourseId() != null ? dto.syllabusCourseId() : "mat-gen"
                    );
                } else {
                    if (dto.name() != null) g.setCodigoGrupo(dto.name());
                    if (dto.classType() != null) g.setTipoClase(dto.classType());
                    if (dto.teacherName() != null) g.setDocenteNombre(dto.teacherName());
                    if (dto.teacherCi() != null) g.setDocenteCi(dto.teacherCi());
                    if (dto.schedule() != null) g.setHorario(dto.schedule());
                    if (dto.classroom() != null) g.setAula(dto.classroom());
                    if (dto.campus() != null) g.setCampus(dto.campus());
                    if (dto.syllabusCourseId() != null) g.setMateriaId(dto.syllabusCourseId());
                }
                if (dto.groupLinkId() != null) g.setGroupLinkId(dto.groupLinkId());
                if (dto.isLead() != null) g.setIsLead(dto.isLead());
                gruposToSave.put(dto.id(), g);
            }
            if (!gruposToSave.isEmpty()) {
                this.seaGrupoRepository.saveAll(gruposToSave.values());
            }
        } catch (Exception e) {
            log.warn("Could not sync remote groups to local cache: {}", e.getMessage());
        }
    }

    private static final java.util.regex.Pattern HORARIO_SLOT_PATTERN = java.util.regex.Pattern.compile(
            "([A-Za-zÁÉÍÓÚáéíóúÑñ]{2,10})\\s+(\\d{1,2}:\\d{2})\\s*[-–]\\s*(\\d{1,2}:\\d{2})");

    private List<ScheduleSlotDto> parseHorarioToSlots(String horario, String classroom, String campus) {
        if (horario == null || horario.isBlank()) {
            return Collections.emptyList();
        }
        List<ScheduleSlotDto> slots = new ArrayList<>();
        for (String chunk : horario.split("[,;|]+")) {
            java.util.regex.Matcher m = HORARIO_SLOT_PATTERN.matcher(chunk.trim());
            while (m.find()) {
                String day = m.group(1).trim().toUpperCase();
                String start = m.group(2).trim();
                String end = m.group(3).trim();
                slots.add(new ScheduleSlotDto(day, start, end, classroom, campus));
            }
        }
        return slots;
    }
}
