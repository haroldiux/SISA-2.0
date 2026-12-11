package bo.edu.unitepc.sisa.service;

import bo.edu.unitepc.sisa.api.dto.gateway.BranchOfficeDto;
import bo.edu.unitepc.sisa.api.dto.gateway.CourseDto;
import bo.edu.unitepc.sisa.api.dto.gateway.GroupItemDto;
import bo.edu.unitepc.sisa.domain.enums.RolUsuario;
import bo.edu.unitepc.sisa.domain.model.*;
import bo.edu.unitepc.sisa.domain.repository.*;
import bo.edu.unitepc.sisa.infrastructure.gateway.UnitepcGatewayClient;
import bo.edu.unitepc.sisa.infrastructure.security.TenantContext;
import bo.edu.unitepc.sisa.infrastructure.security.TenantInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Shared catalog, SEA group resolution, component normalization (TEORICA vs PRACTICA),
 * and role-based tenant scope service used across Attendance, Traffic Light, and Reports.
 */
@Service
public class ScuGrupoCatalogService {

    private static final Logger log = LoggerFactory.getLogger(ScuGrupoCatalogService.class);

    public static final Map<String, String> BRANCH_UUID_BY_SEDE_CODE = Map.ofEntries(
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
    private final CarreraRepository carreraRepository;
    private final AsignaturaRepository asignaturaRepository;
    private final SeaCarreraRepository seaCarreraRepository;
    private final SeaMateriaRepository seaMateriaRepository;
    private final SeaGrupoRepository seaGrupoRepository;
    private final UsuarioRepository usuarioRepository;

    public ScuGrupoCatalogService(
            UnitepcGatewayClient gatewayClient,
            SedeRepository sedeRepository,
            CarreraRepository carreraRepository,
            AsignaturaRepository asignaturaRepository,
            SeaCarreraRepository seaCarreraRepository,
            SeaMateriaRepository seaMateriaRepository,
            SeaGrupoRepository seaGrupoRepository,
            UsuarioRepository usuarioRepository) {
        this.gatewayClient = gatewayClient;
        this.sedeRepository = sedeRepository;
        this.carreraRepository = carreraRepository;
        this.asignaturaRepository = asignaturaRepository;
        this.seaCarreraRepository = seaCarreraRepository;
        this.seaMateriaRepository = seaMateriaRepository;
        this.seaGrupoRepository = seaGrupoRepository;
        this.usuarioRepository = usuarioRepository;
    }

    @Transactional(readOnly = true)
    public ReportScope resolveReportScope(Long requestedSedeId, String requestedCarreraCodigo) {
        Usuario user = resolveCurrentUserEntity();
        RolUsuario activeRole = resolveEffectiveRole(user);

        if (activeRole == null || activeRole == RolUsuario.ROLE_DOCENTE) {
            throw new AccessDeniedException("Acceso restringido a autoridades académicas o dirección de carrera");
        }

        String cleanReqCarrera = hasText(requestedCarreraCodigo) && !"ALL".equalsIgnoreCase(requestedCarreraCodigo)
                ? requestedCarreraCodigo.trim().toUpperCase()
                : null;

        if (activeRole == RolUsuario.ROLE_ADMIN || activeRole == RolUsuario.ROLE_VICERRECTOR_NACIONAL) {
            Sede chosenSede = resolveSedeById(requestedSedeId);
            return new ReportScope(
                    activeRole,
                    "NACIONAL",
                    false,
                    false,
                    chosenSede != null ? chosenSede.getId() : null,
                    chosenSede != null ? chosenSede.getCodigo() : null,
                    chosenSede != null ? chosenSede.getNombre() : "Todas las Sedes (Nacional)",
                    null,
                    cleanReqCarrera != null ? new LinkedHashSet<>(ScuAccionCarreraService.resolveCarreraCodes(cleanReqCarrera)) : null,
                    cleanReqCarrera,
                    chosenSede != null
                            ? ("Sede " + chosenSede.getNombre() + (cleanReqCarrera != null ? " • Carrera " + cleanReqCarrera : " • Todas las carreras"))
                            : ("Alcance Nacional" + (cleanReqCarrera != null ? " • Carrera " + cleanReqCarrera : " • Todas las Sedes y Carreras"))
            );
        }

        if (activeRole == RolUsuario.ROLE_DIR_ACADEMICA || activeRole == RolUsuario.ROLE_VICERRECTOR_SEDE) {
            Long userSedeId = resolveUserSedeId(user);
            if (userSedeId == null) {
                userSedeId = requestedSedeId != null ? requestedSedeId : 1L;
            }
            Sede lockedSede = resolveSedeById(userSedeId);
            String sedeNombre = lockedSede != null ? lockedSede.getNombre() : "Sede Asignada";
            String sedeCodigo = lockedSede != null ? lockedSede.getCodigo() : null;
            return new ReportScope(
                    activeRole,
                    "SEDE",
                    true,
                    false,
                    userSedeId,
                    sedeCodigo,
                    sedeNombre,
                    null,
                    cleanReqCarrera != null ? new LinkedHashSet<>(ScuAccionCarreraService.resolveCarreraCodes(cleanReqCarrera)) : null,
                    cleanReqCarrera,
                    "Sede " + sedeNombre + (cleanReqCarrera != null ? " • Filtro " + cleanReqCarrera : " • Todas las carreras de la Sede")
            );
        }

        // ROLE_DIR_CARRERA: locked to assigned careers (with alias expansion) & user's Sede
        Long userSedeId = resolveUserSedeId(user);
        if (userSedeId == null) {
            userSedeId = requestedSedeId != null ? requestedSedeId : 1L;
        }
        Sede lockedSede = resolveSedeById(userSedeId);
        Set<String> assignedPrimary = new LinkedHashSet<>();
        Set<String> assignedWithAliases = new LinkedHashSet<>();

        if (user != null && user.getAsignacionesAcademicas() != null) {
            for (UsuarioAsignacionAcademica asig : user.getAsignacionesAcademicas()) {
                if (asig.getCarrera() != null && hasText(asig.getCarrera().getCodigo())) {
                    String c = asig.getCarrera().getCodigo().trim().toUpperCase();
                    assignedPrimary.add(c);
                    assignedWithAliases.addAll(ScuAccionCarreraService.resolveCarreraCodes(c));
                }
            }
        }

        Set<String> effectiveFilter;
        if (cleanReqCarrera != null) {
            List<String> reqAliases = ScuAccionCarreraService.resolveCarreraCodes(cleanReqCarrera);
            if (!assignedWithAliases.isEmpty() && reqAliases.stream().noneMatch(assignedWithAliases::contains)) {
                throw new AccessDeniedException("No tiene autorización para consultar otra carrera: " + cleanReqCarrera);
            }
            effectiveFilter = new LinkedHashSet<>(reqAliases);
        } else {
            effectiveFilter = assignedWithAliases.isEmpty() ? null : assignedWithAliases;
        }

        String desc = assignedPrimary.isEmpty()
                ? "Dirección de Carrera (" + (lockedSede != null ? lockedSede.getNombre() : "Sede") + ")"
                : "Carrera(s): " + String.join(", ", assignedPrimary) + (lockedSede != null ? " • " + lockedSede.getNombre() : "");

        return new ReportScope(
                activeRole,
                "CARRERA",
                userSedeId != null,
                !assignedWithAliases.isEmpty(),
                userSedeId,
                lockedSede != null ? lockedSede.getCodigo() : null,
                lockedSede != null ? lockedSede.getNombre() : "Sede Asignada",
                assignedWithAliases.isEmpty() ? null : assignedWithAliases,
                effectiveFilter,
                cleanReqCarrera,
                desc
        );
    }

    @Transactional(readOnly = true)
    public List<GrupoDocenteCatalogItem> loadGroupsForScope(
            ReportScope scope,
            String explicitCarreraFilter,
            String gestionCodigo) {

        String cleanTerm = hasText(gestionCodigo) ? gestionCodigo.trim() : "2-2026";
        Set<String> filterAliases = null;
        if (hasText(explicitCarreraFilter) && !"ALL".equalsIgnoreCase(explicitCarreraFilter)) {
            filterAliases = new LinkedHashSet<>(ScuAccionCarreraService.resolveCarreraCodes(explicitCarreraFilter));
            if (scope != null && scope.allowedCareerAliases() != null
                    && filterAliases.stream().noneMatch(scope.allowedCareerAliases()::contains)) {
                return Collections.emptyList();
            }
        } else if (scope != null && scope.effectiveCareerAliases() != null) {
            filterAliases = scope.effectiveCareerAliases();
        } else if (scope != null && scope.allowedCareerAliases() != null) {
            filterAliases = scope.allowedCareerAliases();
        }

        Map<String, SeaMateria> seaBySyllabus = new HashMap<>();
        Map<String, SeaMateria> seaByCareerAndName = new HashMap<>();
        Map<String, SeaMateria> seaByName = new HashMap<>();
        Map<String, SeaMateria> seaById = new HashMap<>();
        Map<String, String> seaCareerCodeById = new HashMap<>();
        Map<String, String> seaCareerSedeById = new HashMap<>();

        if (this.seaCarreraRepository != null) {
            for (SeaCarrera sc : this.seaCarreraRepository.findAll()) {
                if (hasText(sc.getId()) && hasText(sc.getCodigo())) {
                    seaCareerCodeById.put(sc.getId().trim(), sc.getCodigo().trim().toUpperCase());
                    if (hasText(sc.getSedeCodigo())) {
                        seaCareerSedeById.put(sc.getId().trim(), sc.getSedeCodigo().trim().toUpperCase());
                    }
                }
            }
        }
        if (this.seaMateriaRepository != null) {
            for (SeaMateria m : this.seaMateriaRepository.findAll()) {
                if (hasText(m.getId())) seaById.put(m.getId().trim(), m);
                if (hasText(m.getSyllabusCourseId())) {
                    putPreferredSeaMateria(seaBySyllabus, m.getSyllabusCourseId().trim(), m);
                }
                if (hasText(m.getNombre())) {
                    String norm = normalizeName(m.getNombre());
                    putPreferredSeaMateria(seaByName, norm, m);
                    if (hasText(m.getCarreraId()) && seaCareerCodeById.containsKey(m.getCarreraId().trim())) {
                        String cc = seaCareerCodeById.get(m.getCarreraId().trim());
                        for (String alias : ScuAccionCarreraService.resolveCarreraCodes(cc)) {
                            putPreferredSeaMateria(seaByCareerAndName, alias + "::" + norm, m);
                        }
                    }
                }
            }
        }

        // 1. Primary source: live SEA Gateway groups (cached by Spring @Cacheable)
        List<RawGroupCandidate> rawItems = new ArrayList<>();
        Map<String, CourseDto> gatewayCourseBySyllabus = new ConcurrentHashMap<>();
        Map<String, CourseDto> gatewayCourseByCareerAndName = new ConcurrentHashMap<>();
        Map<String, CourseDto> gatewayCourseByName = new ConcurrentHashMap<>();
        String defaultBranchCode = gatewayBranchCode(scope != null ? scope.sedeCodigo() : null);

        if (this.gatewayClient != null) {
            List<String> targetBranchUuids = resolveTargetBranchUuids(scope);
            List<GroupItemDto> filteredGwGroups = new ArrayList<>();
            Map<String, String> branchCareerPairs = new LinkedHashMap<>();

            for (String branchUuid : targetBranchUuids) {
                try {
                    List<GroupItemDto> gwGroups = this.gatewayClient.getGroups(cleanTerm, branchUuid, null, null);
                    if (gwGroups != null) {
                        String fallbackBranchCode = this.gatewayClient.resolveBranchOfficeCodeById(branchUuid);
                        for (GroupItemDto g : gwGroups) {
                            String gCareer = hasText(g.careerCode()) ? g.careerCode().trim().toUpperCase() : "GENERAL";
                            if (filterAliases != null && !matchesAnyAlias(gCareer, filterAliases)) {
                                continue;
                            }
                            filteredGwGroups.add(g);
                            SeaMateria cachedMat = hasText(g.syllabusCourseId()) ? seaBySyllabus.get(g.syllabusCourseId().trim()) : null;
                            boolean needsCourseLookup = cachedMat == null
                                    || !hasText(cachedMat.getCodigo())
                                    || cachedMat.getCodigo().trim().toUpperCase().startsWith("MAT-");
                            if (needsCourseLookup) {
                                String bc = hasText(g.branchOfficeId())
                                        ? this.gatewayClient.resolveBranchOfficeCodeById(g.branchOfficeId())
                                        : (hasText(fallbackBranchCode) ? fallbackBranchCode : defaultBranchCode);
                                String ck = hasText(g.careerId()) ? g.careerId().trim() : (hasText(g.careerCode()) ? g.careerCode().trim() : null);
                                if (hasText(ck)) {
                                    branchCareerPairs.putIfAbsent(bc + "::" + ck + "::" + gCareer, gCareer);
                                }
                            }
                        }
                    }
                } catch (Exception ex) {
                    log.debug("Gateway groups unavailable for branch {}: {}", branchUuid, ex.getMessage());
                }
            }

            // Enrich unresolved careers in parallel with real SEA /courses metadata (capped to keep latency low)
            if (!branchCareerPairs.isEmpty()) {
                int threads = Math.min(8, branchCareerPairs.size());
                ExecutorService pool = Executors.newFixedThreadPool(threads);
                try {
                    List<CompletableFuture<Void>> futures = new ArrayList<>(branchCareerPairs.size());
                    for (Map.Entry<String, String> pair : branchCareerPairs.entrySet()) {
                        String[] parts = pair.getKey().split("::", 3);
                        String bc = parts[0];
                        String ck = parts[1];
                        String gCar = pair.getValue();
                        futures.add(CompletableFuture.runAsync(() -> {
                            try {
                                List<CourseDto> gwCourses = this.gatewayClient.getCourses(bc, ck);
                                if (gwCourses != null) {
                                    for (CourseDto c : gwCourses) {
                                        if (hasText(c.syllabusCourseId())) {
                                            putPreferredGatewayCourse(gatewayCourseBySyllabus, c.syllabusCourseId().trim(), c);
                                        }
                                        if (hasText(c.id())) {
                                            putPreferredGatewayCourse(gatewayCourseBySyllabus, c.id().trim(), c);
                                        }
                                        if (hasText(c.name())) {
                                            String nKey = normalizeName(c.name());
                                            for (String alias : ScuAccionCarreraService.resolveCarreraCodes(gCar)) {
                                                putPreferredGatewayCourse(gatewayCourseByCareerAndName, alias + "::" + nKey, c);
                                            }
                                            if (hasText(c.careerCode())) {
                                                for (String alias : ScuAccionCarreraService.resolveCarreraCodes(c.careerCode().trim().toUpperCase())) {
                                                    putPreferredGatewayCourse(gatewayCourseByCareerAndName, alias + "::" + nKey, c);
                                                }
                                            }
                                            putPreferredGatewayCourse(gatewayCourseByName, nKey, c);
                                        }
                                    }
                                }
                            } catch (Exception ignored) {}
                        }, pool));
                    }
                    CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]))
                            .orTimeout(12, TimeUnit.SECONDS)
                            .join();
                } catch (Exception ignored) {
                } finally {
                    pool.shutdownNow();
                }
            }

            for (GroupItemDto g : filteredGwGroups) {
                String gCareer = hasText(g.careerCode()) ? g.careerCode().trim().toUpperCase() : "GENERAL";
                String normName = normalizeName(g.courseName());
                SeaMateria matchedSea = hasText(g.syllabusCourseId()) ? seaBySyllabus.get(g.syllabusCourseId().trim()) : null;
                if (matchedSea == null && hasText(normName)) {
                    matchedSea = seaByCareerAndName.get(gCareer + "::" + normName);
                    if (matchedSea == null && "GENERAL".equals(gCareer)) {
                        matchedSea = seaByName.get(normName);
                    }
                }
                CourseDto matchedCourse = hasText(g.syllabusCourseId()) ? gatewayCourseBySyllabus.get(g.syllabusCourseId().trim()) : null;
                if (matchedCourse == null && hasText(normName)) {
                    matchedCourse = gatewayCourseByCareerAndName.get(gCareer + "::" + normName);
                    if (matchedCourse == null) {
                        CourseDto byName = gatewayCourseByName.get(normName);
                        if (byName != null && ("GENERAL".equals(gCareer)
                                || !hasText(byName.careerCode())
                                || careersCompatible(gCareer, byName.careerCode()))) {
                            matchedCourse = byName;
                        }
                    }
                }

                String matCode = null;
                if (matchedCourse != null && hasText(matchedCourse.code()) && !matchedCourse.code().trim().toUpperCase().startsWith("MAT-")) {
                    matCode = matchedCourse.code().trim().toUpperCase();
                } else if (matchedSea != null && hasText(matchedSea.getCodigo()) && !matchedSea.getCodigo().trim().toUpperCase().startsWith("MAT-")) {
                    matCode = matchedSea.getCodigo().trim().toUpperCase();
                } else if (matchedCourse != null && hasText(matchedCourse.code())) {
                    matCode = matchedCourse.code().trim().toUpperCase();
                } else if (matchedSea != null && hasText(matchedSea.getCodigo())) {
                    matCode = matchedSea.getCodigo().trim().toUpperCase();
                } else if (hasText(g.syllabusCourseId())) {
                    matCode = derivePseudoCode(gCareer, g.syllabusCourseId());
                } else {
                    matCode = derivePseudoCode(gCareer, normName);
                }

                int semestre = (matchedCourse != null && matchedCourse.semester() != null)
                        ? matchedCourse.semester()
                        : (matchedSea != null && matchedSea.getSemestre() != null ? matchedSea.getSemestre().intValue() : 1);

                String comision = hasText(g.name()) ? g.name().trim().toUpperCase() : "TA-01";
                String tipoClase = normalizeTipoClase(g.classType(), comision);
                String componente = resolveComponente(tipoClase, comision);

                rawItems.add(new RawGroupCandidate(
                        matCode,
                        hasText(g.courseName()) ? g.courseName().trim() : (matchedSea != null ? matchedSea.getNombre() : matCode),
                        semestre,
                        gCareer,
                        scope != null && scope.sedeCodigo() != null ? scope.sedeCodigo() : "CBB",
                        comision,
                        tipoClase,
                        componente,
                        safeTrim(g.teacherCi()),
                        hasText(g.teacherName()) ? g.teacherName().trim() : "Docente por asignar",
                        safeTrim(g.campus()),
                        safeTrim(g.schedule()),
                        safeTrim(g.syllabusCourseId())
                ));
            }
        }

        // 2. Fallback / Local mirror complement: SeaGrupo + SeaMateria (when Gateway offline or in tests)
        if (rawItems.isEmpty() && this.seaGrupoRepository != null) {
            List<SeaGrupo> localGrupos = this.seaGrupoRepository.findAll();
            for (SeaGrupo lg : localGrupos) {
                SeaMateria m = hasText(lg.getMateriaId()) ? seaById.get(lg.getMateriaId().trim()) : null;
                if (m == null || !hasText(m.getCodigo())) continue;
                String carCode = hasText(m.getCarreraId()) ? seaCareerCodeById.getOrDefault(m.getCarreraId().trim(), "GENERAL") : "GENERAL";
                if (filterAliases != null && !matchesAnyAlias(carCode, filterAliases)) {
                    continue;
                }
                String sedeMatch = hasText(m.getCarreraId()) ? seaCareerSedeById.get(m.getCarreraId().trim()) : null;
                if (scope != null && scope.sedeCodigo() != null && hasText(sedeMatch) && !sedeCodesMatch(scope.sedeCodigo(), sedeMatch)) {
                    continue;
                }
                String comision = hasText(lg.getCodigoGrupo()) ? lg.getCodigoGrupo().trim().toUpperCase() : "TA-01";
                String tipoClase = normalizeTipoClase(lg.getTipoClase(), comision);
                rawItems.add(new RawGroupCandidate(
                        m.getCodigo().trim().toUpperCase(),
                        m.getNombre(),
                        m.getSemestre() != null ? m.getSemestre().intValue() : 1,
                        carCode,
                        scope != null && scope.sedeCodigo() != null ? scope.sedeCodigo() : "CBB",
                        comision,
                        tipoClase,
                        resolveComponente(tipoClase, comision),
                        safeTrim(lg.getDocenteCi()),
                        hasText(lg.getDocenteNombre()) ? lg.getDocenteNombre().trim() : "Docente por asignar",
                        safeTrim(lg.getCampus()),
                        safeTrim(lg.getHorario()),
                        safeTrim(m.getSyllabusCourseId())
                ));
            }
        }

        // 3. Fallback when only SeaMateria or JPA Asignaturas exist for the career
        if (rawItems.isEmpty() && filterAliases != null) {
            for (String code : filterAliases) {
                if (this.seaCarreraRepository != null && this.seaMateriaRepository != null) {
                    List<SeaCarrera> seaCars = this.seaCarreraRepository.findByCodigo(code);
                    if (seaCars != null) {
                        for (SeaCarrera sc : seaCars) {
                            List<SeaMateria> mats = this.seaMateriaRepository.findByCarreraId(sc.getId());
                            if (mats != null) {
                                for (SeaMateria sm : mats) {
                                    rawItems.add(new RawGroupCandidate(
                                            sm.getCodigo().toUpperCase(),
                                            sm.getNombre(),
                                            sm.getSemestre() != null ? sm.getSemestre().intValue() : 1,
                                            sc.getCodigo().toUpperCase(),
                                            scope != null && scope.sedeCodigo() != null ? scope.sedeCodigo() : "CBB",
                                            "TA-01",
                                            "TEORICA",
                                            "TEORICA",
                                            "",
                                            "Docente por asignar",
                                            "",
                                            "",
                                            safeTrim(sm.getSyllabusCourseId())
                                    ));
                                }
                            }
                        }
                    }
                }
                if (this.carreraRepository != null && this.asignaturaRepository != null) {
                    Set<String> existingNames = new HashSet<>();
                    Set<String> existingCodes = new HashSet<>();
                    for (RawGroupCandidate r : rawItems) {
                        existingCodes.add(r.materiaCodigo.toUpperCase());
                        existingNames.add(normalizeName(r.materiaNombre));
                    }
                    Optional<Carrera> carOpt = this.carreraRepository.findByCodigo(code);
                    if (carOpt.isPresent()) {
                        List<Asignatura> asigs = this.asignaturaRepository.findByCarreraId(carOpt.get().getId());
                        if (asigs != null) {
                            for (Asignatura a : asigs) {
                                String aCod = a.getCodigo() != null ? a.getCodigo().trim().toUpperCase() : "";
                                String aNom = normalizeName(a.getNombre());
                                if (existingCodes.contains(aCod) || (hasText(aNom) && existingNames.contains(aNom))) {
                                    continue;
                                }
                                rawItems.add(new RawGroupCandidate(
                                        aCod,
                                        a.getNombre(),
                                        a.getSemestre() != null ? a.getSemestre() : 1,
                                        code,
                                        scope != null && scope.sedeCodigo() != null ? scope.sedeCodigo() : "CBB",
                                        "TA-01",
                                        "TEORICA",
                                        "TEORICA",
                                        "",
                                        "Docente por asignar",
                                        "",
                                        "",
                                        ""
                                ));
                            }
                        }
                    }
                }
            }
        }

        // Deduplicate by (canonicalCareer + materiaCodigo + comision + docenteCi)
        Map<String, RawGroupCandidate> deduped = new LinkedHashMap<>();
        for (RawGroupCandidate r : rawItems) {
            String carKey = canonicalCareerKey(r.carreraCodigo);
            String key = carKey + "::" + r.materiaCodigo + "::" + r.comision + "::" + (hasText(r.docenteCi) ? r.docenteCi : normalizeName(r.docenteNombre));
            deduped.putIfAbsent(key, r);
        }

        // Compute multi-teacher & theory/practice mode per materiaCodigo
        Map<String, List<RawGroupCandidate>> byMateria = new LinkedHashMap<>();
        for (RawGroupCandidate r : deduped.values()) {
            byMateria.computeIfAbsent(r.materiaCodigo, k -> new ArrayList<>()).add(r);
        }

        List<GrupoDocenteCatalogItem> out = new ArrayList<>();
        for (List<RawGroupCandidate> groupList : byMateria.values()) {
            Set<String> distinctDocentes = new LinkedHashSet<>();
            boolean hasTeo = false;
            boolean hasPrac = false;
            for (RawGroupCandidate g : groupList) {
                String docKey = hasText(g.docenteCi) ? g.docenteCi : normalizeName(g.docenteNombre);
                if (hasText(docKey) && !"DOCENTE POR ASIGNAR".equals(docKey)) {
                    distinctDocentes.add(docKey);
                }
                if ("PRACTICA".equals(g.componenteGeneral)) hasPrac = true;
                else hasTeo = true;
            }
            boolean multiDoc = distinctDocentes.size() > 1;
            String modoDocencia;
            if (multiDoc) {
                modoDocencia = (hasTeo && hasPrac) ? "MULTI_DOCENTE_TEO_PRAC" : "VARIOS_DOCENTES_GRUPOS";
            } else if (hasTeo && hasPrac) {
                modoDocencia = "MISMO_DOCENTE_TEO_PRAC";
            } else {
                modoDocencia = "UNICO_DOCENTE";
            }

            for (RawGroupCandidate g : groupList) {
                List<String> otros = groupList.stream()
                        .filter(o -> !o.comision.equals(g.comision) || !safeTrim(o.docenteCi).equalsIgnoreCase(safeTrim(g.docenteCi)))
                        .map(o -> o.comision + " (" + o.docenteNombre + ")")
                        .distinct()
                        .toList();

                out.add(new GrupoDocenteCatalogItem(
                        g.materiaCodigo,
                        g.materiaNombre,
                        g.semestre,
                        g.carreraCodigo,
                        g.sedeCodigo,
                        g.comision,
                        g.tipoClaseNormalizada,
                        g.componenteGeneral,
                        g.docenteCi,
                        g.docenteNombre,
                        g.campus,
                        g.horario,
                        g.syllabusCourseId,
                        multiDoc,
                        modoDocencia,
                        groupList.size(),
                        otros
                ));
            }
        }

        out.sort(Comparator
                .comparing(GrupoDocenteCatalogItem::semestre)
                .thenComparing(GrupoDocenteCatalogItem::materiaCodigo)
                .thenComparing(g -> "TEORICA".equals(g.componenteGeneral()) ? 0 : 1)
                .thenComparing(GrupoDocenteCatalogItem::comision));
        return out;
    }

    public static String normalizeTipoClase(String rawTipo, String comision) {
        String clean = rawTipo != null ? rawTipo.trim().toUpperCase() : "";
        String cleanCom = comision != null ? comision.trim().toUpperCase() : "";
        if ("LAB".equals(clean) || "LABORATORIO".equals(clean) || "PL".equals(clean) || cleanCom.startsWith("PL") || cleanCom.startsWith("LAB")) {
            return "LABORATORIO";
        }
        if ("CLINICA".equals(clean) || "CL".equals(clean) || cleanCom.startsWith("CL")) {
            return "CLINICA";
        }
        if ("PR".equals(clean) || "P".equals(clean) || "PRACTICA".equals(clean) || "PRÁCTICA".equals(clean) || "PRACTICO".equals(clean)
                || cleanCom.startsWith("PR") || cleanCom.startsWith("P-") || cleanCom.matches("^P\\d+.*")) {
            return "PRACTICA";
        }
        if ("TEORICA".equals(clean) || "TA".equals(clean) || "TEORICO".equals(clean) || "TEÓRICA".equals(clean) || clean.isEmpty()) {
            return "TEORICA";
        }
        return "PRACTICA";
    }

    public static String resolveComponente(String tipoClase, String comision) {
        String norm = normalizeTipoClase(tipoClase, comision);
        return "TEORICA".equals(norm) ? "TEORICA" : "PRACTICA";
    }

    public static boolean matchesSessionToGroup(
            String recMateria,
            String recTipoClase,
            String recComision,
            String recDocenteCi,
            GrupoDocenteCatalogItem group) {
        if (recMateria == null || !recMateria.trim().equalsIgnoreCase(group.materiaCodigo())) {
            return false;
        }
        String rCom = recComision != null ? recComision.trim().toUpperCase() : "";
        String gCom = group.comision() != null ? group.comision().trim().toUpperCase() : "";
        if (!rCom.isEmpty() && !gCom.isEmpty() && rCom.equals(gCom)) {
            if (hasText(recDocenteCi) && hasText(group.docenteCi()) && !group.totalGruposEnMateriaEqualsOne(group)) {
                return ciMatches(recDocenteCi, group.docenteCi());
            }
            return true;
        }
        String rComp = resolveComponente(recTipoClase, rCom);
        boolean compMatch = rComp.equals(group.componenteGeneral());
        if (!compMatch) {
            return group.totalGruposMateria() == 1;
        }
        if (group.totalGruposMateria() == 1) {
            return true;
        }
        if (hasText(recDocenteCi) && hasText(group.docenteCi())) {
            return ciMatches(recDocenteCi, group.docenteCi());
        }
        return rCom.isEmpty() || rCom.equals(gCom);
    }

    public static boolean ciMatches(String ciA, String ciB) {
        if (!hasText(ciA) || !hasText(ciB)) return false;
        String a = ciA.trim().toUpperCase();
        String b = ciB.trim().toUpperCase();
        return a.equals(b) || a.startsWith(b + "-") || b.startsWith(a + "-");
    }

    public static boolean matchesAnyAlias(String careerCode, Set<String> allowedAliases) {
        if (allowedAliases == null || allowedAliases.isEmpty()) return true;
        if (!hasText(careerCode)) return false;
        for (String alias : ScuAccionCarreraService.resolveCarreraCodes(careerCode)) {
            if (allowedAliases.contains(alias)) return true;
        }
        return false;
    }

    private List<String> resolveTargetBranchUuids(ReportScope scope) {
        if (scope != null && hasText(scope.sedeCodigo())) {
            return List.of(resolveBranchUuid(scope.sedeCodigo()));
        }
        Set<String> uuids = new LinkedHashSet<>();
        if (this.sedeRepository != null) {
            for (Sede s : this.sedeRepository.findAll()) {
                if (hasText(s.getCodigo()) && BRANCH_UUID_BY_SEDE_CODE.containsKey(s.getCodigo().trim().toUpperCase())) {
                    uuids.add(BRANCH_UUID_BY_SEDE_CODE.get(s.getCodigo().trim().toUpperCase()));
                }
            }
        }
        if (uuids.isEmpty()) {
            uuids.add(BRANCH_UUID_BY_SEDE_CODE.get("CBA"));
        }
        return new ArrayList<>(uuids);
    }

    private String resolveBranchUuid(String sedeCode) {
        if (hasText(sedeCode)) {
            String mapped = BRANCH_UUID_BY_SEDE_CODE.get(sedeCode.trim().toUpperCase());
            if (mapped != null) return mapped;
            try {
                List<BranchOfficeDto> offices = this.gatewayClient.getBranchOffices();
                if (offices != null) {
                    for (BranchOfficeDto bo : offices) {
                        if (hasText(bo.code()) && (bo.code().equalsIgnoreCase(sedeCode)
                                || ("CBB".equalsIgnoreCase(sedeCode) && "CBA".equalsIgnoreCase(bo.code())))) {
                            return bo.id();
                        }
                    }
                }
            } catch (Exception ignored) {}
        }
        return BRANCH_UUID_BY_SEDE_CODE.get("CBA");
    }

    private static String gatewayBranchCode(String sedeCodigo) {
        if (!hasText(sedeCodigo)) return "CBA";
        String u = sedeCodigo.trim().toUpperCase();
        return ("CBB".equals(u) || "CBBA".equals(u)) ? "CBA" : u;
    }

    private static boolean sedeCodesMatch(String a, String b) {
        String ua = normalizeSedeCode(a);
        String ub = normalizeSedeCode(b);
        return ua.equals(ub);
    }

    private static String normalizeSedeCode(String code) {
        if (!hasText(code)) return "";
        String u = code.trim().toUpperCase();
        return ("CBB".equals(u) || "CBA".equals(u) || "CBBA".equals(u)) ? "CBA" : u;
    }

    public Usuario resolveCurrentUserEntity() {
        TenantInfo info = TenantContext.getTenantInfo();
        String username = info != null && hasText(info.getUsername()) ? info.getUsername() : null;
        if (username == null) {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getPrincipal())) {
                username = auth.getName();
            }
        }
        if (username != null && this.usuarioRepository != null) {
            Optional<Usuario> opt = this.usuarioRepository.findByUsername(username);
            if (opt.isPresent()) return opt.get();
        }
        if (info != null && info.getUserId() != null && this.usuarioRepository != null) {
            return this.usuarioRepository.findById(info.getUserId()).orElse(null);
        }
        return null;
    }

    private RolUsuario resolveEffectiveRole(Usuario user) {
        TenantInfo info = TenantContext.getTenantInfo();
        if (info != null && info.getRol() != null) {
            return info.getRol();
        }
        if (user != null && user.getRol() != null) {
            return user.getRol();
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getAuthorities() != null) {
            for (GrantedAuthority ga : auth.getAuthorities()) {
                try {
                    return RolUsuario.valueOf(ga.getAuthority());
                } catch (Exception ignored) {}
            }
        }
        return null;
    }

    private Long resolveUserSedeId(Usuario user) {
        TenantInfo info = TenantContext.getTenantInfo();
        if (info != null && info.getSedeId() != null) return info.getSedeId();
        if (user != null && user.getSede() != null) return user.getSede().getId();
        return null;
    }

    private Sede resolveSedeById(Long sedeId) {
        if (sedeId == null || this.sedeRepository == null) return null;
        return this.sedeRepository.findById(sedeId).orElse(null);
    }

    private static String derivePseudoCode(String careerCode, String seed) {
        String prefix = hasText(careerCode) ? careerCode.replaceAll("[^A-Z0-9]", "") : "MAT";
        String cleanSeed = safeTrim(seed).replaceAll("[^A-Za-z0-9]", "").toUpperCase();
        String tail = cleanSeed.length() >= 6 ? cleanSeed.substring(0, 6) : cleanSeed;
        return prefix + "-" + (tail.isEmpty() ? "GEN" : tail);
    }

    public static boolean isRealCourseCode(String code) {
        return hasText(code) && !code.trim().toUpperCase().startsWith("MAT-");
    }

    /**
     * Builds a map from legacy synthetic {@code MAT-<syllabusPrefix>} / raw {@code syllabusCourseId}
     * codes to the canonical SEA course code present in the resolved catalog.
     */
    public static Map<String, String> buildLegacyCodeAliasMap(List<GrupoDocenteCatalogItem> catalog) {
        if (catalog == null || catalog.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, String> aliases = new HashMap<>();
        for (GrupoDocenteCatalogItem g : catalog) {
            if (g == null || !isRealCourseCode(g.materiaCodigo()) || !hasText(g.syllabusCourseId())) {
                continue;
            }
            String canonical = g.materiaCodigo().trim().toUpperCase();
            String sid = g.syllabusCourseId().trim();
            String shortMat = "MAT-" + sid.substring(0, Math.min(10, sid.length())).toUpperCase();
            aliases.putIfAbsent(shortMat, canonical);
            aliases.putIfAbsent(sid.toUpperCase(), canonical);
        }
        return aliases;
    }

    private static void putPreferredSeaMateria(Map<String, SeaMateria> map, String key, SeaMateria candidate) {
        if (!hasText(key) || candidate == null) return;
        map.merge(key, candidate, (prev, next) ->
                (!isRealCourseCode(prev.getCodigo()) && isRealCourseCode(next.getCodigo())) ? next : prev);
    }

    private static void putPreferredGatewayCourse(Map<String, CourseDto> map, String key, CourseDto candidate) {
        if (!hasText(key) || candidate == null) return;
        map.merge(key, candidate, (prev, next) ->
                (!isRealCourseCode(prev.code()) && isRealCourseCode(next.code())) ? next : prev);
    }

    private static boolean careersCompatible(String careerA, String careerB) {
        if (!hasText(careerA) || !hasText(careerB)) return false;
        List<String> aliasesA = ScuAccionCarreraService.resolveCarreraCodes(careerA.trim().toUpperCase());
        return aliasesA.contains(careerB.trim().toUpperCase());
    }

    private static String canonicalCareerKey(String careerCode) {
        if (!hasText(careerCode)) return "GENERAL";
        String u = careerCode.trim().toUpperCase();
        return (u.startsWith("CAR") && u.length() > 3) ? u.substring(3) : u;
    }

    private static String normalizeName(String raw) {
        if (raw == null) return "";
        String decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
        return decomposed.trim().toUpperCase().replaceAll("\\s+", " ");
    }

    private static String safeTrim(String s) {
        return s == null ? "" : s.trim();
    }

    private static boolean hasText(String s) {
        return s != null && !s.trim().isEmpty();
    }

    private record RawGroupCandidate(
            String materiaCodigo,
            String materiaNombre,
            int semestre,
            String carreraCodigo,
            String sedeCodigo,
            String comision,
            String tipoClaseNormalizada,
            String componenteGeneral,
            String docenteCi,
            String docenteNombre,
            String campus,
            String horario,
            String syllabusCourseId
    ) {}

    public record GrupoDocenteCatalogItem(
            String materiaCodigo,
            String materiaNombre,
            int semestre,
            String carreraCodigo,
            String sedeCodigo,
            String comision,
            String tipoClase,
            String componenteGeneral,
            String docenteCi,
            String docenteNombre,
            String campus,
            String horario,
            String syllabusCourseId,
            boolean multiDocenteMateria,
            String modoDocenciaMateria,
            int totalGruposMateria,
            List<String> otrosDocentesGrupos
    ) {
        public boolean totalGruposEnMateriaEqualsOne(GrupoDocenteCatalogItem g) {
            return g.totalGruposMateria() == 1;
        }
    }

    public record ReportScope(
            RolUsuario role,
            String alcance, // 'CARRERA' | 'SEDE' | 'NACIONAL'
            boolean sedeLocked,
            boolean careerLocked,
            Long sedeId,
            String sedeCodigo,
            String sedeNombre,
            Set<String> allowedCareerAliases,
            Set<String> effectiveCareerAliases,
            String requestedCarreraCodigo,
            String alcanceDescripcion
    ) {}
}
