package bo.edu.unitepc.sisa.service;

import bo.edu.unitepc.sisa.api.dto.gateway.CareerDto;
import bo.edu.unitepc.sisa.api.dto.gateway.GroupItemDto;
import bo.edu.unitepc.sisa.api.response.ScuRegionalKpisResponse;
import bo.edu.unitepc.sisa.domain.enums.EstadoCumplimientoTema;
import bo.edu.unitepc.sisa.domain.enums.EstadoGestion;
import bo.edu.unitepc.sisa.domain.enums.EstadoPlanificacion;
import bo.edu.unitepc.sisa.domain.enums.RolUsuario;
import bo.edu.unitepc.sisa.domain.model.*;
import bo.edu.unitepc.sisa.domain.repository.*;
import bo.edu.unitepc.sisa.infrastructure.gateway.UnitepcGatewayClient;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Aggregations service powering Institutional Dashboard, Regional Vice-Rectorate Panel,
 * and National Executive Board strictly from persisted PostgreSQL & SEA mirror records.
 */
@Service
public class ScuExecutiveDashboardService {

    private final ScuGrupoCatalogService grupoCatalogService;
    private final SedeRepository sedeRepository;
    private final CampusRepository campusRepository;
    private final CarreraRepository carreraRepository;
    private final GestionRepository gestionRepository;
    private final UsuarioRepository usuarioRepository;
    private final SeaCarreraRepository seaCarreraRepository;
    private final SeaMateriaRepository seaMateriaRepository;
    private final SeaGrupoRepository seaGrupoRepository;
    private final PacRepository pacRepository;
    private final PlanDeClaseRepository planDeClaseRepository;
    private final SeguimientoClaseRepository seguimientoClaseRepository;
    private final AsistenciaSesionRepository asistenciaSesionRepository;
    private final SeguimientoAccionCarreraRepository accionCarreraRepository;
    private final AuditoriaInSituSeaRepository auditoriaInSituSeaRepository;
    private final SeaSyncAuditLogRepository syncAuditLogRepository;
    private final UnitepcGatewayClient gatewayClient;

    public ScuExecutiveDashboardService(
            ScuGrupoCatalogService grupoCatalogService,
            SedeRepository sedeRepository,
            CampusRepository campusRepository,
            CarreraRepository carreraRepository,
            GestionRepository gestionRepository,
            UsuarioRepository usuarioRepository,
            SeaCarreraRepository seaCarreraRepository,
            SeaMateriaRepository seaMateriaRepository,
            SeaGrupoRepository seaGrupoRepository,
            PacRepository pacRepository,
            PlanDeClaseRepository planDeClaseRepository,
            SeguimientoClaseRepository seguimientoClaseRepository,
            AsistenciaSesionRepository asistenciaSesionRepository,
            SeguimientoAccionCarreraRepository accionCarreraRepository,
            AuditoriaInSituSeaRepository auditoriaInSituSeaRepository,
            SeaSyncAuditLogRepository syncAuditLogRepository,
            UnitepcGatewayClient gatewayClient) {
        this.grupoCatalogService = grupoCatalogService;
        this.sedeRepository = sedeRepository;
        this.campusRepository = campusRepository;
        this.carreraRepository = carreraRepository;
        this.gestionRepository = gestionRepository;
        this.usuarioRepository = usuarioRepository;
        this.seaCarreraRepository = seaCarreraRepository;
        this.seaMateriaRepository = seaMateriaRepository;
        this.seaGrupoRepository = seaGrupoRepository;
        this.pacRepository = pacRepository;
        this.planDeClaseRepository = planDeClaseRepository;
        this.seguimientoClaseRepository = seguimientoClaseRepository;
        this.asistenciaSesionRepository = asistenciaSesionRepository;
        this.accionCarreraRepository = accionCarreraRepository;
        this.auditoriaInSituSeaRepository = auditoriaInSituSeaRepository;
        this.syncAuditLogRepository = syncAuditLogRepository;
        this.gatewayClient = gatewayClient;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getDashboardResumen(Long requestedSedeId, String gestionCodigo) {
        Usuario currentUser = this.grupoCatalogService.resolveCurrentUserEntity();
        RolUsuario activeRole = resolveEffectiveRole(currentUser);
        String cleanGestion = resolveEffectiveGestionCode(gestionCodigo);

        boolean isDocenteOnly = activeRole == RolUsuario.ROLE_DOCENTE;
        CatalogSnapshot snap = loadCatalogSnapshot();

        Long effectiveSedeId = resolveEffectiveSedeId(activeRole, currentUser, requestedSedeId);
        Sede effectiveSede = effectiveSedeId != null ? this.sedeRepository.findById(effectiveSedeId).orElse(null) : null;
        String effectiveSedeKey = effectiveSede != null ? normalizeSedeKey(effectiveSede.getCodigo()) : null;

        Set<String> allowedCareers = null;
        if (activeRole == RolUsuario.ROLE_DIR_CARRERA && currentUser != null && currentUser.getAsignacionesAcademicas() != null) {
            Set<String> carAliases = new LinkedHashSet<>();
            for (UsuarioAsignacionAcademica ua : currentUser.getAsignacionesAcademicas()) {
                if (ua.getCarrera() != null && ua.getCarrera().getCodigo() != null) {
                    carAliases.addAll(ScuAccionCarreraService.resolveCarreraCodes(ua.getCarrera().getCodigo()));
                }
            }
            if (!carAliases.isEmpty()) {
                allowedCareers = carAliases;
            }
        }

        if (isDocenteOnly && currentUser != null) {
            return buildDocenteSummary(currentUser, cleanGestion, effectiveSede, snap);
        }

        final String sedeFilterKey = effectiveSedeKey;
        final Set<String> careerFilter = allowedCareers;

        Set<String> materiasEnScope = new LinkedHashSet<>();
        Set<String> docentesEnScope = new LinkedHashSet<>();
        int gruposEnScope = 0;

        List<String> gwSedeKeys = sedeFilterKey != null
                ? List.of(sedeFilterKey)
                : List.of("CBB", "LPZ", "EAL", "CBJ", "IVI", "STC", "CVI", "GUA", "PTO");
        boolean gwLoaded = false;
        for (String sKey : gwSedeKeys) {
            String bUuid = ScuGrupoCatalogService.BRANCH_UUID_BY_SEDE_CODE.get(sKey);
            List<GroupItemDto> gwList = safeGatewayGroups(cleanGestion, bUuid);
            if (gwList.isEmpty()) continue;
            gwLoaded = true;
            for (GroupItemDto gg : gwList) {
                String cCod = hasText(gg.careerCode()) ? gg.careerCode().trim().toUpperCase() : "";
                if (careerFilter != null && (!hasText(cCod) || !careerFilter.contains(cCod))) {
                    continue;
                }
                gruposEnScope++;
                if (hasText(gg.teacherCi())) {
                    docentesEnScope.add(gg.teacherCi().trim().toUpperCase());
                }
                if (hasText(gg.syllabusCourseId())) {
                    String sid = gg.syllabusCourseId().trim();
                    SeaMateria sm = snap.materiasById.get(sid);
                    String realCode = (sm != null && hasText(sm.getCodigo()) && !sm.getCodigo().trim().toUpperCase().startsWith("MAT-"))
                            ? sm.getCodigo().trim().toUpperCase()
                            : null;
                    String matCode = realCode != null
                            ? realCode
                            : "MAT-" + sid.substring(0, Math.min(10, sid.length())).toUpperCase();
                    snap.sedeKeyByMatCode.putIfAbsent(matCode, sKey);
                    snap.sedeKeyByMatCode.putIfAbsent(sid.toUpperCase(), sKey);
                    if (realCode != null) {
                        snap.sedeKeyByMatCode.putIfAbsent("MAT-" + sid.substring(0, Math.min(10, sid.length())).toUpperCase(), sKey);
                    }
                    materiasEnScope.add(matCode);
                } else if (hasText(gg.courseName())) {
                    materiasEnScope.add(gg.courseName().trim().toUpperCase());
                }
            }
        }

        if (!gwLoaded) {
            for (SeaCarrera sc : snap.carrerasById.values()) {
                if (careerFilter != null && (sc.getCodigo() == null || !careerFilter.contains(sc.getCodigo().trim().toUpperCase()))) {
                    continue;
                }
                if (sedeFilterKey != null && hasText(sc.getSedeCodigo()) && !sedeFilterKey.equals(normalizeSedeKey(sc.getSedeCodigo()))) {
                    continue;
                }
                if (sedeFilterKey != null && !hasText(sc.getSedeCodigo())) {
                    // Resolved below from groups by campus
                    continue;
                }
                for (SeaMateria m : snap.materiasById.values()) {
                    if (Objects.equals(sc.getId(), m.getCarreraId()) && m.getCodigo() != null) {
                        materiasEnScope.add(m.getCodigo().trim().toUpperCase());
                    }
                }
            }
            for (SeaGrupo g : snap.allGrupos) {
                SeaMateria m = g.getMateriaId() != null ? snap.materiasById.get(g.getMateriaId()) : null;
                SeaCarrera sc = (m != null && m.getCarreraId() != null) ? snap.carrerasById.get(m.getCarreraId()) : null;
                String gSedeKey = resolveGrupoSedeKey(g, sc, snap);
                if (sedeFilterKey != null && !sedeFilterKey.equals(gSedeKey)) continue;
                if (careerFilter != null && (sc == null || sc.getCodigo() == null || !careerFilter.contains(sc.getCodigo().trim().toUpperCase()))) {
                    continue;
                }
                gruposEnScope++;
                if (hasText(g.getDocenteCi())) {
                    docentesEnScope.add(g.getDocenteCi().trim().toUpperCase());
                }
                if (m != null && m.getCodigo() != null) {
                    materiasEnScope.add(m.getCodigo().trim().toUpperCase());
                }
            }
        }

        List<Usuario> allUsers = this.usuarioRepository.findAll();
        long usersInScope = allUsers.stream()
                .filter(u -> effectiveSede == null || (u.getSede() != null && effectiveSede.getId().equals(u.getSede().getId())))
                .count();
        if (docentesEnScope.isEmpty()) {
            allUsers.stream()
                    .filter(u -> u.hasRole(RolUsuario.ROLE_DOCENTE))
                    .filter(u -> effectiveSede == null || (u.getSede() != null && effectiveSede.getId().equals(u.getSede().getId())))
                    .forEach(u -> docentesEnScope.add(hasText(u.getCi()) ? u.getCi().trim().toUpperCase() : u.getUsername()));
        }

        List<Pac> allPacs = this.pacRepository.findAll();
        long pacsTotales = 0;
        long pacsAprobados = 0;
        long pacsEnPlanificacion = 0;
        for (Pac p : allPacs) {
            if (!matchesPacScope(p, sedeFilterKey, careerFilter, snap)) continue;
            pacsTotales++;
            if (p.getEstado() == EstadoPlanificacion.APROBADO) {
                pacsAprobados++;
            } else {
                pacsEnPlanificacion++;
            }
        }

        long segCount = 0;
        double segScoreSum = 0.0;
        for (SeguimientoClase sc : this.seguimientoClaseRepository.findAll()) {
            String scCar = sc.getCarreraCodigo() != null ? sc.getCarreraCodigo().trim().toUpperCase() : "";
            String scMat = sc.getMateriaCodigo() != null ? sc.getMateriaCodigo().trim().toUpperCase() : "";
            if (!matchesRecordScope(scCar, scMat, sedeFilterKey, careerFilter, snap)) continue;
            segCount++;
            segScoreSum += sc.getCumplimientoScore() != null ? sc.getCumplimientoScore().doubleValue() * 100.0 : 100.0;
        }
        double segPromedio = segCount > 0 ? round2(segScoreSum / segCount) : 0.0;

        long asistSesiones = 0;
        for (AsistenciaSesion as : this.asistenciaSesionRepository.findByGestionCodigoOrderByFechaDesc(cleanGestion)) {
            String asCar = as.getCarreraCodigo() != null ? as.getCarreraCodigo().trim().toUpperCase() : "";
            String asMat = as.getMateriaCodigo() != null ? as.getMateriaCodigo().trim().toUpperCase() : "";
            if (!matchesRecordScope(asCar, asMat, sedeFilterKey, careerFilter, snap)) continue;
            asistSesiones++;
        }

        List<AuditoriaInSituSea> audits = this.auditoriaInSituSeaRepository.findAllByOrderByFechaHoraAuditoriaDesc();
        long audCount = 0;
        long audConformes = 0;
        for (AuditoriaInSituSea a : audits) {
            if (sedeFilterKey != null && a.getSedeCodigo() != null && !sedeFilterKey.equals(normalizeSedeKey(a.getSedeCodigo()))) continue;
            if (careerFilter != null && a.getCarreraCodigo() != null && !careerFilter.contains(a.getCarreraCodigo().trim().toUpperCase())) continue;
            audCount++;
            if ("CONFORME".equalsIgnoreCase(a.getResultado())) audConformes++;
        }

        long escaladas = 0;
        for (SeguimientoAccionCarrera ac : this.accionCarreraRepository.findAll()) {
            if (!cleanGestion.equalsIgnoreCase(ac.getGestionCodigo())) continue;
            if (effectiveSede != null && ac.getSedeId() != null && !effectiveSede.getId().equals(ac.getSedeId())) continue;
            if (careerFilter != null && ac.getCarreraCodigo() != null && !careerFilter.contains(ac.getCarreraCodigo().trim().toUpperCase())) continue;
            if (Boolean.TRUE.equals(ac.getEscaladoDirAcademica()) && !"CUMPLIDO".equalsIgnoreCase(ac.getEstado())) {
                escaladas++;
            }
        }

        double pacCumplimientoPct = pacsTotales > 0 ? round2((pacsAprobados * 100.0) / pacsTotales) : 0.0;
        double audConformidadPct = audCount > 0 ? round2((audConformes * 100.0) / audCount) : 0.0;

        boolean gatewayOnline = false;
        try {
            gatewayOnline = this.gatewayClient.isOnline();
        } catch (Exception ignored) {
        }

        String lastSync = this.syncAuditLogRepository.findTop50ByOrderByCreadoEnDesc().stream()
                .filter(l -> "EXITOSO".equalsIgnoreCase(l.getEstado()))
                .map(SeaSyncAuditLog::getCreadoEn)
                .filter(Objects::nonNull)
                .findFirst()
                .map(OffsetDateTime::toString)
                .orElse(null);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("modo", "INSTITUCIONAL");
        out.put("gestionActiva", cleanGestion);
        out.put("sedeId", effectiveSede != null ? effectiveSede.getId() : null);
        out.put("sedeCodigo", effectiveSede != null ? effectiveSede.getCodigo() : "NACIONAL");
        out.put("sedeNombre", effectiveSede != null ? effectiveSede.getNombre() : "Todas las Sedes (Nacional)");
        out.put("sedeLocked", activeRole != RolUsuario.ROLE_ADMIN && activeRole != RolUsuario.ROLE_VICERRECTOR_NACIONAL);
        out.put("usuariosActivos", usersInScope);
        out.put("rolesSistemaCount", RolUsuario.values().length);
        out.put("pacsEnPlanificacion", pacsEnPlanificacion);
        out.put("pacsAprobados", pacsAprobados);
        out.put("pacsTotales", pacsTotales);
        out.put("porcentajeCumplimientoPac", pacCumplimientoPct);
        out.put("seguimientoPromedioPct", segPromedio);
        out.put("seguimientosRegistrados", segCount);
        out.put("totalAsignaturas", materiasEnScope.size());
        out.put("totalGrupos", gruposEnScope);
        out.put("docentesRegistrados", docentesEnScope.size());
        out.put("asistenciaSesionesCount", asistSesiones);
        out.put("auditoriasRealizadas", audCount);
        out.put("auditoriasConformes", audConformes);
        out.put("tasaConformidadAuditoria", audConformidadPct);
        out.put("reincidenciasEscaladas", escaladas);
        out.put("planesClaseRegistrados", this.planDeClaseRepository.count());
        out.put("gatewayOnline", gatewayOnline);
        out.put("ultimaSincronizacion", lastSync);
        out.put("sedesDisponibles", buildOfficialSedesList());
        return out;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getRegionalPanel(Long requestedSedeId, String gestionCodigo) {
        Usuario currentUser = this.grupoCatalogService.resolveCurrentUserEntity();
        RolUsuario activeRole = resolveEffectiveRole(currentUser);
        if (activeRole == null || activeRole == RolUsuario.ROLE_DOCENTE || activeRole == RolUsuario.ROLE_DIR_CARRERA) {
            throw new AccessDeniedException("Acceso al Panel Regional restringido a Dirección Académica, Vicerrectorado o Administración");
        }

        String cleanGestion = resolveEffectiveGestionCode(gestionCodigo);
        Long sedeId = resolveEffectiveSedeId(activeRole, currentUser, requestedSedeId);
        if (sedeId == null) {
            sedeId = this.sedeRepository.findByCodigo("CBB")
                    .or(() -> this.sedeRepository.findByCodigo("CBA"))
                    .map(Sede::getId)
                    .orElseGet(() -> this.sedeRepository.findAll().stream().findFirst().map(Sede::getId).orElse(null));
        }

        Sede sede = sedeId != null ? this.sedeRepository.findById(sedeId).orElse(null) : null;
        String sedeKey = sede != null ? normalizeSedeKey(sede.getCodigo()) : "CBB";
        CatalogSnapshot snap = loadCatalogSnapshot();

        List<Pac> allPacs = this.pacRepository.findAll();
        List<SeguimientoClase> allSegs = this.seguimientoClaseRepository.findAll();
        List<SeguimientoAccionCarrera> allAcciones = this.accionCarreraRepository.findAll();
        List<AuditoriaInSituSea> allAudits = this.auditoriaInSituSeaRepository.findAllByOrderByFechaHoraAuditoriaDesc();

        Map<String, SeaCarrera> sedeCareers = new LinkedHashMap<>();
        Map<String, List<SeaGrupo>> gruposByCarInSede = new LinkedHashMap<>();
        Map<String, String> careerNamesByCode = new LinkedHashMap<>();
        Map<String, List<GroupItemDto>> gwGroupsByCarInSede = new LinkedHashMap<>();

        for (CareerDto c : safeGatewayCareers()) {
            if (hasText(c.code()) && hasText(c.name())) {
                careerNamesByCode.putIfAbsent(c.code().trim().toUpperCase(), c.name().trim());
            }
        }
        for (SeaCarrera sc : snap.carrerasById.values()) {
            if (hasText(sc.getCodigo()) && hasText(sc.getNombre())) {
                careerNamesByCode.putIfAbsent(sc.getCodigo().trim().toUpperCase(), sc.getNombre().trim());
            }
            if (sc.getSedeCodigo() != null && sedeKey.equals(normalizeSedeKey(sc.getSedeCodigo())) && hasText(sc.getCodigo())) {
                sedeCareers.put(sc.getCodigo().trim().toUpperCase(), sc);
            }
        }
        String branchUuid = ScuGrupoCatalogService.BRANCH_UUID_BY_SEDE_CODE.get(sedeKey);
        for (GroupItemDto gg : safeGatewayGroups(cleanGestion, branchUuid)) {
            String cCod = resolveGatewayCareerCode(gg, snap);
            if (!hasText(cCod)) continue;
            gwGroupsByCarInSede.computeIfAbsent(cCod, k -> new ArrayList<>()).add(gg);
        }
        for (SeaGrupo g : snap.allGrupos) {
            SeaMateria m = g.getMateriaId() != null ? snap.materiasById.get(g.getMateriaId()) : null;
            SeaCarrera sc = (m != null && m.getCarreraId() != null) ? snap.carrerasById.get(m.getCarreraId()) : null;
            if (sc == null || !hasText(sc.getCodigo())) continue;
            String gSedeKey = resolveGrupoSedeKey(g, sc, snap);
            if (!sedeKey.equals(gSedeKey)) continue;
            String cCod = sc.getCodigo().trim().toUpperCase();
            sedeCareers.putIfAbsent(cCod, sc);
            gruposByCarInSede.computeIfAbsent(cCod, k -> new ArrayList<>()).add(g);
        }

        Set<String> allCareerCodes = new LinkedHashSet<>(gwGroupsByCarInSede.keySet());
        allCareerCodes.addAll(sedeCareers.keySet());
        for (AuditoriaInSituSea a : allAudits) {
            if (a.getSedeId() != null && Objects.equals(a.getSedeId(), sedeId) && hasText(a.getCarreraCodigo())) {
                allCareerCodes.add(a.getCarreraCodigo().trim().toUpperCase());
            }
        }
        for (SeguimientoAccionCarrera ac : allAcciones) {
            if (ac.getSedeId() != null && Objects.equals(ac.getSedeId(), sedeId) && hasText(ac.getCarreraCodigo())) {
                allCareerCodes.add(ac.getCarreraCodigo().trim().toUpperCase());
            }
        }

        Set<String> sedeCampusNames = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        Set<String> sedeDocentes = new LinkedHashSet<>();
        List<Map<String, Object>> carreraRows = new ArrayList<>();

        long totalPacsAprobadosSede = 0;
        long totalPacsSede = 0;
        long totalAuditsSede = 0;
        long totalAuditsConformesSede = 0;
        long totalAuditsObservadasSede = 0;
        long totalIncumplimientosSede = 0;
        long totalReincidenciasSede = 0;
        long totalSegSede = 0;
        double sumSegScoreSede = 0.0;

        for (String carCode : allCareerCodes) {
            SeaCarrera seaCar = sedeCareers.get(carCode);
            String carName = careerNamesByCode.getOrDefault(carCode,
                    seaCar != null && hasText(seaCar.getNombre())
                            ? seaCar.getNombre()
                            : this.carreraRepository.findByCodigo(carCode).map(Carrera::getNombre).orElse("Carrera " + carCode));

            Set<String> aliases = new LinkedHashSet<>(ScuAccionCarreraService.resolveCarreraCodes(carCode));
            Set<String> matCodes = new LinkedHashSet<>();
            Set<String> carDocentes = new LinkedHashSet<>();
            Set<String> carCampuses = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
            int gruposCount = 0;

            List<GroupItemDto> gwCarGrupos = gwGroupsByCarInSede.getOrDefault(carCode, Collections.emptyList());
            if (!gwCarGrupos.isEmpty()) {
                for (GroupItemDto gg : gwCarGrupos) {
                    gruposCount++;
                    if (hasText(gg.syllabusCourseId())) {
                        String sid = gg.syllabusCourseId().trim();
                        String sidUp = sid.toUpperCase();
                        String shortMat = "MAT-" + sid.substring(0, Math.min(10, sid.length())).toUpperCase();
                        String cleanSeed = sidUp.replaceAll("[^A-Z0-9]", "");
                        String pseudo = carCode.replaceAll("[^A-Z0-9]", "") + "-" + cleanSeed.substring(0, Math.min(6, cleanSeed.length()));
                        matCodes.add(sidUp);
                        matCodes.add(shortMat);
                        matCodes.add(pseudo);
                        snap.sedeKeyByMatCode.putIfAbsent(sidUp, sedeKey);
                        snap.sedeKeyByMatCode.putIfAbsent(shortMat, sedeKey);
                        snap.sedeKeyByMatCode.putIfAbsent(pseudo, sedeKey);
                        SeaMateria sm = snap.materiasById.get(sid);
                        if (sm != null && hasText(sm.getCodigo())) {
                            String smCode = sm.getCodigo().trim().toUpperCase();
                            matCodes.add(smCode);
                            snap.sedeKeyByMatCode.putIfAbsent(smCode, sedeKey);
                        }
                    } else if (hasText(gg.courseName())) {
                        matCodes.add(gg.courseName().trim().toUpperCase());
                    }
                    if (hasText(gg.teacherCi())) {
                        String ci = gg.teacherCi().trim().toUpperCase();
                        carDocentes.add(ci);
                        sedeDocentes.add(ci);
                    }
                    if (hasText(gg.campus())) {
                        carCampuses.add(gg.campus().trim());
                        sedeCampusNames.add(gg.campus().trim());
                    }
                }
            } else {
                List<SeaGrupo> sedeCarGrupos = gruposByCarInSede.getOrDefault(carCode, Collections.emptyList());
                for (SeaGrupo g : sedeCarGrupos) {
                    SeaMateria m = g.getMateriaId() != null ? snap.materiasById.get(g.getMateriaId()) : null;
                    if (m != null && hasText(m.getCodigo())) {
                        matCodes.add(m.getCodigo().trim().toUpperCase());
                    }
                    gruposCount++;
                    if (hasText(g.getDocenteCi())) {
                        String ci = g.getDocenteCi().trim().toUpperCase();
                        carDocentes.add(ci);
                        sedeDocentes.add(ci);
                    }
                    if (hasText(g.getCampus())) {
                        carCampuses.add(g.getCampus().trim());
                        sedeCampusNames.add(g.getCampus().trim());
                    }
                }
                if (seaCar != null && sedeCarGrupos.isEmpty()) {
                    for (SeaMateria m : snap.materiasById.values()) {
                        if (Objects.equals(seaCar.getId(), m.getCarreraId()) && hasText(m.getCodigo())) {
                            matCodes.add(m.getCodigo().trim().toUpperCase());
                        }
                    }
                }
            }

            long pacsAprob = 0;
            long pacsTot = 0;
            for (Pac p : allPacs) {
                String pCar = resolvePacCareerCode(p);
                String pMat = resolvePacMateriaCode(p);
                if (!matchesPacScope(p, sedeKey, null, snap)) continue;
                if ((hasText(pCar) && aliases.contains(pCar)) || (hasText(pMat) && matCodes.contains(pMat))) {
                    pacsTot++;
                    if (p.getEstado() == EstadoPlanificacion.APROBADO) pacsAprob++;
                }
            }

            long segTot = 0;
            double segScoreSum = 0.0;
            long segNoCumpl = 0;
            for (SeguimientoClase sc : allSegs) {
                String sCar = sc.getCarreraCodigo() != null ? sc.getCarreraCodigo().trim().toUpperCase() : "";
                String sMat = sc.getMateriaCodigo() != null ? sc.getMateriaCodigo().trim().toUpperCase() : "";
                if (!matchesRecordScope(sCar, sMat, sedeKey, null, snap)) continue;
                if (aliases.contains(sCar) || matCodes.contains(sMat)) {
                    segTot++;
                    segScoreSum += sc.getCumplimientoScore() != null ? sc.getCumplimientoScore().doubleValue() * 100.0 : 100.0;
                    if (sc.getEstadoCumplimiento() == EstadoCumplimientoTema.NO_CUMPLIDO) segNoCumpl++;
                }
            }

            long accIncumpl = 0;
            long accReinc = 0;
            for (SeguimientoAccionCarrera ac : allAcciones) {
                if (!cleanGestion.equalsIgnoreCase(ac.getGestionCodigo())) continue;
                if (ac.getSedeId() != null && !Objects.equals(ac.getSedeId(), sedeId)) continue;
                String aCar = ac.getCarreraCodigo() != null ? ac.getCarreraCodigo().trim().toUpperCase() : "";
                if (!aliases.contains(aCar)) continue;
                if (!"CUMPLIDO".equalsIgnoreCase(ac.getEstado())) {
                    accIncumpl++;
                    if (Boolean.TRUE.equals(ac.getEscaladoDirAcademica())) {
                        accReinc++;
                    }
                }
            }

            long audCarTot = 0;
            long audCarConf = 0;
            long audCarObs = 0;
            for (AuditoriaInSituSea a : allAudits) {
                if (a.getSedeId() != null && !Objects.equals(a.getSedeId(), sedeId)) continue;
                String aCar = a.getCarreraCodigo() != null ? a.getCarreraCodigo().trim().toUpperCase() : "";
                String aMat = a.getMateriaCodigo() != null ? a.getMateriaCodigo().trim().toUpperCase() : "";
                if (!aliases.contains(aCar) && !matCodes.contains(aMat)) continue;
                audCarTot++;
                if ("CONFORME".equalsIgnoreCase(a.getResultado())) audCarConf++;
                else audCarObs++;
            }

            double pctPac = pacsTot > 0 ? round2((pacsAprob * 100.0) / pacsTot) : 0.0;
            double pctSeg = segTot > 0 ? round2(segScoreSum / segTot) : 0.0;
            long incumplimientos = segNoCumpl + accIncumpl + audCarObs;

            totalPacsAprobadosSede += pacsAprob;
            totalPacsSede += pacsTot;
            totalAuditsSede += audCarTot;
            totalAuditsConformesSede += audCarConf;
            totalAuditsObservadasSede += audCarObs;
            totalIncumplimientosSede += incumplimientos;
            totalReincidenciasSede += accReinc;
            totalSegSede += segTot;
            sumSegScoreSede += segScoreSum;

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("carreraCodigo", carCode);
            row.put("carreraNombre", carName);
            row.put("campus", carCampuses.isEmpty() ? "Sin campus asignado" : String.join(", ", carCampuses));
            row.put("docentesCount", carDocentes.size());
            row.put("materiasCount", matCodes.size());
            row.put("gruposCount", gruposCount);
            row.put("pacsAprobados", pacsAprob);
            row.put("pacsTotales", pacsTot);
            row.put("porcentajeEntregaPac", pctPac);
            row.put("seguimientoPromedioPct", pctSeg);
            row.put("seguimientosCount", segTot);
            row.put("incumplimientos", incumplimientos);
            row.put("reincidencias", accReinc);
            row.put("auditoriasCount", audCarTot);
            row.put("estado", accReinc > 0 ? "CRITICO" : (incumplimientos > 0 ? "ATENCION" : (pacsTot > 0 || segTot > 0 ? "AL_DIA" : "SIN_REGISTRO")));
            carreraRows.add(row);
        }

        carreraRows.sort(Comparator
                .comparingLong((Map<String, Object> r) -> ((Number) r.get("reincidencias")).longValue()).reversed()
                .thenComparingDouble(r -> ((Number) r.get("porcentajeEntregaPac")).doubleValue()).reversed()
                .thenComparing(r -> String.valueOf(r.get("carreraNombre"))));

        if (sedeCampusNames.isEmpty() && sedeId != null) {
            for (Campus c : this.campusRepository.findBySedeId(sedeId)) {
                if (hasText(c.getNombre())) sedeCampusNames.add(c.getNombre().trim());
            }
        }

        double compliancePct = computeCompositeCompliance(totalPacsSede, totalPacsAprobadosSede, totalSegSede, sumSegScoreSede, totalAuditsSede, totalAuditsConformesSede);
        double audRate = totalAuditsSede > 0 ? round2((totalAuditsConformesSede * 100.0) / totalAuditsSede) : 0.0;

        ScuRegionalKpisResponse dto = ScuRegionalKpisResponse.builder()
                .sedeId(sedeId)
                .sedeNombre(sede != null ? sede.getNombre() : "Sede")
                .totalDocentes((long) sedeDocentes.size())
                .totalAsignaciones((long) carreraRows.stream().mapToInt(r -> ((Number) r.get("gruposCount")).intValue()).sum())
                .pacsAprobados(totalPacsAprobadosSede)
                .pacsPendientes(Math.max(0L, totalPacsSede - totalPacsAprobadosSede))
                .porcentajeCumplimientoPac(totalPacsSede > 0 ? round2((totalPacsAprobadosSede * 100.0) / totalPacsSede) : 0.0)
                .totalAuditoriasRealizadas(totalAuditsSede)
                .auditoriasConformes(totalAuditsConformesSede)
                .auditoriasObservadas(totalAuditsObservadasSede)
                .tasaConformidadAuditoria(audRate)
                .reincidenciasNivel1(totalIncumplimientosSede)
                .reincidenciasNivel2(totalAuditsObservadasSede)
                .reincidenciasNivel3(totalReincidenciasSede)
                .build();

        final Long effectiveRegionalSedeId = sedeId;
        List<Map<String, Object>> reincidenciasDetalle = allAcciones.stream()
                .filter(ac -> cleanGestion.equalsIgnoreCase(ac.getGestionCodigo()))
                .filter(ac -> ac.getSedeId() == null || Objects.equals(ac.getSedeId(), effectiveRegionalSedeId))
                .filter(ac -> Boolean.TRUE.equals(ac.getEscaladoDirAcademica()))
                .limit(20)
                .map(ac -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", ac.getId());
                    m.put("carreraCodigo", ac.getCarreraCodigo());
                    m.put("materiaCodigo", ac.getMateriaCodigo());
                    m.put("materiaNombre", ac.getMateriaNombre());
                    m.put("docenteNombre", ac.getDocenteNombre());
                    m.put("motivoResumen", ac.getMotivoResumen());
                    m.put("estado", ac.getEstado());
                    m.put("creadoEn", ac.getCreadoEn());
                    return m;
                })
                .toList();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("gestionActiva", cleanGestion);
        out.put("sedeId", sedeId);
        out.put("sedeCodigo", sede != null ? sede.getCodigo() : sedeKey);
        out.put("sedeNombre", sede != null ? sede.getNombre() : "Sede");
        out.put("sedeLocked", activeRole == RolUsuario.ROLE_DIR_ACADEMICA || activeRole == RolUsuario.ROLE_VICERRECTOR_SEDE);
        out.put("sedesDisponibles", buildOfficialSedesList());
        out.put("cumplimientoSedePct", compliancePct);
        out.put("docentesHabilitados", sedeDocentes.size());
        out.put("carrerasCount", carreraRows.size());
        out.put("campusCount", sedeCampusNames.size());
        out.put("conAtrasoOIncumplimiento", totalIncumplimientosSede);
        out.put("casosReincidentes", totalReincidenciasSede);
        out.put("seguimientosCount", totalSegSede);
        out.put("seguimientoPromedioPct", totalSegSede > 0 ? round2(sumSegScoreSede / totalSegSede) : 0.0);
        out.put("kpis", dto);
        out.put("carreras", carreraRows);
        out.put("reincidenciasDetalle", reincidenciasDetalle);
        return out;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getNationalBoard(Long requestedSedeId, String gestionCodigo) {
        Usuario currentUser = this.grupoCatalogService.resolveCurrentUserEntity();
        RolUsuario activeRole = resolveEffectiveRole(currentUser);
        if (activeRole != RolUsuario.ROLE_ADMIN && activeRole != RolUsuario.ROLE_VICERRECTOR_NACIONAL) {
            throw new AccessDeniedException("Acceso al Tablero Nacional restringido a Vicerrectorado Nacional o Administración");
        }

        String cleanGestion = resolveEffectiveGestionCode(gestionCodigo);
        CatalogSnapshot snap = loadCatalogSnapshot();

        List<Pac> allPacs = this.pacRepository.findAll();
        List<SeguimientoClase> allSegs = this.seguimientoClaseRepository.findAll();
        List<SeguimientoAccionCarrera> allAcciones = this.accionCarreraRepository.findAll();
        List<AuditoriaInSituSea> allAudits = this.auditoriaInSituSeaRepository.findAllByOrderByFechaHoraAuditoriaDesc();

        List<Sede> officialSedes = this.sedeRepository.findAll().stream()
                .sorted(Comparator.comparing(Sede::getId))
                .toList();

        List<Map<String, Object>> ranking = new ArrayList<>();
        for (Sede sede : officialSedes) {
            if (requestedSedeId != null && !Objects.equals(requestedSedeId, sede.getId())) continue;
            String sKey = normalizeSedeKey(sede.getCodigo());

            Set<String> carCodes = new LinkedHashSet<>();
            Set<String> matCodes = new LinkedHashSet<>();
            Set<String> docentes = new LinkedHashSet<>();
            int grupos = 0;

            String sedeBranchUuid = ScuGrupoCatalogService.BRANCH_UUID_BY_SEDE_CODE.get(sKey);
            List<GroupItemDto> gwSedeGroups = safeGatewayGroups(cleanGestion, sedeBranchUuid);
            if (!gwSedeGroups.isEmpty()) {
                for (GroupItemDto gg : gwSedeGroups) {
                    grupos++;
                    String cCod = hasText(gg.careerCode()) ? gg.careerCode().trim().toUpperCase() : "";
                    if (hasText(cCod)) carCodes.add(cCod);
                    if (hasText(gg.syllabusCourseId())) {
                        String sid = gg.syllabusCourseId().trim();
                        String sidUp = sid.toUpperCase();
                        String shortMat = "MAT-" + sid.substring(0, Math.min(10, sid.length())).toUpperCase();
                        String cleanSeed = sidUp.replaceAll("[^A-Z0-9]", "");
                        String pseudo = (hasText(cCod) ? cCod.replaceAll("[^A-Z0-9]", "") : "MAT") + "-"
                                + cleanSeed.substring(0, Math.min(6, cleanSeed.length()));
                        matCodes.add(sidUp);
                        matCodes.add(shortMat);
                        matCodes.add(pseudo);
                        snap.sedeKeyByMatCode.putIfAbsent(sidUp, sKey);
                        snap.sedeKeyByMatCode.putIfAbsent(shortMat, sKey);
                        snap.sedeKeyByMatCode.putIfAbsent(pseudo, sKey);
                        SeaMateria sm = snap.materiasById.get(sid);
                        if (sm != null && hasText(sm.getCodigo())) {
                            String smCode = sm.getCodigo().trim().toUpperCase();
                            matCodes.add(smCode);
                            snap.sedeKeyByMatCode.putIfAbsent(smCode, sKey);
                        }
                    } else if (hasText(gg.courseName())) {
                        matCodes.add(gg.courseName().trim().toUpperCase());
                    }
                    if (hasText(gg.teacherCi())) docentes.add(gg.teacherCi().trim().toUpperCase());
                }
            } else {
                for (SeaCarrera sc : snap.carrerasById.values()) {
                    if (sc.getSedeCodigo() != null && sKey.equals(normalizeSedeKey(sc.getSedeCodigo()))) {
                        carCodes.add(sc.getCodigo().trim().toUpperCase());
                        for (SeaMateria m : snap.materiasById.values()) {
                            if (Objects.equals(sc.getId(), m.getCarreraId()) && m.getCodigo() != null) {
                                matCodes.add(m.getCodigo().trim().toUpperCase());
                            }
                        }
                    }
                }
                for (SeaGrupo g : snap.allGrupos) {
                    SeaMateria m = g.getMateriaId() != null ? snap.materiasById.get(g.getMateriaId()) : null;
                    SeaCarrera sc = (m != null && m.getCarreraId() != null) ? snap.carrerasById.get(m.getCarreraId()) : null;
                    String gSedeKey = resolveGrupoSedeKey(g, sc, snap);
                    if (!sKey.equals(gSedeKey)) {
                        continue;
                    }
                    if (sc != null && hasText(sc.getCodigo())) {
                        carCodes.add(sc.getCodigo().trim().toUpperCase());
                    }
                    if (m != null && hasText(m.getCodigo())) {
                        matCodes.add(m.getCodigo().trim().toUpperCase());
                    }
                    grupos++;
                    if (hasText(g.getDocenteCi())) {
                        docentes.add(g.getDocenteCi().trim().toUpperCase());
                    }
                }
            }

            long pacTot = 0;
            long pacAprob = 0;
            for (Pac p : allPacs) {
                if (!matchesPacScope(p, sKey, null, snap)) continue;
                pacTot++;
                if (p.getEstado() == EstadoPlanificacion.APROBADO) pacAprob++;
            }

            long segTot = 0;
            double segScoreSum = 0.0;
            for (SeguimientoClase seg : allSegs) {
                String segCar = seg.getCarreraCodigo() != null ? seg.getCarreraCodigo().trim().toUpperCase() : "";
                String segMat = seg.getMateriaCodigo() != null ? seg.getMateriaCodigo().trim().toUpperCase() : "";
                if (matchesRecordScope(segCar, segMat, sKey, null, snap)) {
                    segTot++;
                    segScoreSum += seg.getCumplimientoScore() != null ? seg.getCumplimientoScore().doubleValue() * 100.0 : 100.0;
                }
            }

            long audTot = 0;
            long audConf = 0;
            for (AuditoriaInSituSea a : allAudits) {
                boolean matchId = a.getSedeId() != null && Objects.equals(a.getSedeId(), sede.getId());
                boolean matchCode = a.getSedeCodigo() != null && sKey.equals(normalizeSedeKey(a.getSedeCodigo()));
                if (!matchId && !matchCode) continue;
                audTot++;
                if ("CONFORME".equalsIgnoreCase(a.getResultado())) audConf++;
            }

            long reinc = allAcciones.stream()
                    .filter(ac -> cleanGestion.equalsIgnoreCase(ac.getGestionCodigo()))
                    .filter(ac -> ac.getSedeId() != null && Objects.equals(ac.getSedeId(), sede.getId()))
                    .filter(ac -> Boolean.TRUE.equals(ac.getEscaladoDirAcademica()) && !"CUMPLIDO".equalsIgnoreCase(ac.getEstado()))
                    .count();

            double compliance = computeCompositeCompliance(pacTot, pacAprob, segTot, segScoreSum, audTot, audConf);

            Map<String, Object> card = new LinkedHashMap<>();
            card.put("sedeId", sede.getId());
            card.put("sedeCodigo", sede.getCodigo());
            card.put("sedeNombre", sede.getNombre());
            card.put("departamento", sede.getDepartamento());
            card.put("cumplimientoPct", compliance);
            card.put("docentesCount", docentes.size());
            card.put("carrerasCount", carCodes.size());
            card.put("materiasCount", matCodes.size());
            card.put("gruposCount", grupos);
            card.put("pacsAprobados", pacAprob);
            card.put("pacsTotales", pacTot);
            card.put("seguimientosCount", segTot);
            card.put("seguimientoPromedioPct", segTot > 0 ? round2(segScoreSum / segTot) : 0.0);
            card.put("auditoriasCount", audTot);
            card.put("auditoriasConformes", audConf);
            card.put("reincidenciasEscaladas", reinc);
            ranking.add(card);
        }

        ranking.sort(Comparator
                .comparingDouble((Map<String, Object> m) -> ((Number) m.get("cumplimientoPct")).doubleValue()).reversed()
                .thenComparingLong(m -> ((Number) m.get("auditoriasCount")).longValue()).reversed()
                .thenComparingLong(m -> ((Number) m.get("docentesCount")).longValue()).reversed());

        int pos = 1;
        for (Map<String, Object> card : ranking) {
            card.put("rank", pos++);
        }

        List<Map<String, Object>> liveFeed = allAudits.stream()
                .filter(a -> requestedSedeId == null || Objects.equals(requestedSedeId, a.getSedeId()))
                .limit(25)
                .map(a -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("id", a.getId());
                    item.put("sedeId", a.getSedeId());
                    item.put("sedeCodigo", a.getSedeCodigo());
                    item.put("campus", a.getCampus());
                    item.put("aula", a.getAula());
                    item.put("carreraCodigo", a.getCarreraCodigo());
                    item.put("materiaCodigo", a.getMateriaCodigo());
                    item.put("materiaNombre", a.getMateriaNombre());
                    item.put("docenteNombre", a.getDocenteNombre());
                    item.put("codigoGrupo", a.getCodigoGrupo());
                    item.put("resultado", a.getResultado());
                    item.put("puntualidad", a.getPuntualidad());
                    item.put("concordanciaTema", a.getConcordanciaTema());
                    item.put("hallazgos", a.getHallazgos());
                    item.put("auditorNombre", a.getAuditorNombre());
                    item.put("fechaHoraAuditoria", a.getFechaHoraAuditoria());
                    return item;
                })
                .toList();

        String lastSync = this.syncAuditLogRepository.findTop50ByOrderByCreadoEnDesc().stream()
                .filter(l -> "EXITOSO".equalsIgnoreCase(l.getEstado()))
                .map(SeaSyncAuditLog::getCreadoEn)
                .filter(Objects::nonNull)
                .findFirst()
                .map(OffsetDateTime::toString)
                .orElse(null);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("gestionActiva", cleanGestion);
        out.put("sedesTotal", officialSedes.size());
        out.put("sedeFiltroId", requestedSedeId);
        out.put("ultimaSincronizacion", lastSync);
        out.put("rankingSedes", ranking);
        out.put("auditoriasEnVivo", liveFeed);
        out.put("sedesDisponibles", buildOfficialSedesList());
        return out;
    }

    @Transactional(readOnly = true)
    public byte[] exportExecutiveXlsx(String scopeType, Long requestedSedeId, String gestionCodigo) {
        boolean isNational = "NACIONAL".equalsIgnoreCase(scopeType);
        Map<String, Object> payload = isNational
                ? getNationalBoard(requestedSedeId, gestionCodigo)
                : getRegionalPanel(requestedSedeId, gestionCodigo);

        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet(isNational ? "Consolidado Nacional" : "Informe Regional");
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue(isNational
                    ? "UNITEPC SISA - MATRIZ CONSOLIDADA MULTISEDE (" + payload.get("gestionActiva") + ")"
                    : "UNITEPC SISA - INFORME REGIONAL (" + payload.get("sedeNombre") + " • " + payload.get("gestionActiva") + ")");

            if (isNational) {
                String[] cols = {"Ranking", "Sede", "Código", "Departamento", "% Cumplimiento", "Docentes SEA", "Carreras", "Grupos SEA", "PACs Aprobados", "Seguimientos", "Auditorías In Situ", "Reincidencias"};
                Row th = sheet.createRow(2);
                for (int i = 0; i < cols.length; i++) th.createCell(i).setCellValue(cols[i]);
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> rows = (List<Map<String, Object>>) payload.get("rankingSedes");
                int rIdx = 3;
                for (Map<String, Object> item : rows) {
                    Row r = sheet.createRow(rIdx++);
                    r.createCell(0).setCellValue(String.valueOf(item.get("rank")));
                    r.createCell(1).setCellValue(String.valueOf(item.get("sedeNombre")));
                    r.createCell(2).setCellValue(String.valueOf(item.get("sedeCodigo")));
                    r.createCell(3).setCellValue(String.valueOf(item.get("departamento")));
                    r.createCell(4).setCellValue(((Number) item.get("cumplimientoPct")).doubleValue());
                    r.createCell(5).setCellValue(((Number) item.get("docentesCount")).longValue());
                    r.createCell(6).setCellValue(((Number) item.get("carrerasCount")).longValue());
                    r.createCell(7).setCellValue(((Number) item.get("gruposCount")).longValue());
                    r.createCell(8).setCellValue(((Number) item.get("pacsAprobados")).longValue());
                    r.createCell(9).setCellValue(((Number) item.get("seguimientosCount")).longValue());
                    r.createCell(10).setCellValue(((Number) item.get("auditoriasCount")).longValue());
                    r.createCell(11).setCellValue(((Number) item.get("reincidenciasEscaladas")).longValue());
                }
                for (int i = 0; i < cols.length; i++) sheet.autoSizeColumn(i);
            } else {
                String[] cols = {"Código", "Carrera", "Campus", "Docentes", "Materias", "Grupos", "PACs Aprobados", "% PAC", "% Seguimiento", "Incumplimientos", "Reincidencias", "Auditorías", "Estado"};
                Row th = sheet.createRow(2);
                for (int i = 0; i < cols.length; i++) th.createCell(i).setCellValue(cols[i]);
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> rows = (List<Map<String, Object>>) payload.get("carreras");
                int rIdx = 3;
                for (Map<String, Object> item : rows) {
                    Row r = sheet.createRow(rIdx++);
                    r.createCell(0).setCellValue(String.valueOf(item.get("carreraCodigo")));
                    r.createCell(1).setCellValue(String.valueOf(item.get("carreraNombre")));
                    r.createCell(2).setCellValue(String.valueOf(item.get("campus")));
                    r.createCell(3).setCellValue(((Number) item.get("docentesCount")).longValue());
                    r.createCell(4).setCellValue(((Number) item.get("materiasCount")).longValue());
                    r.createCell(5).setCellValue(((Number) item.get("gruposCount")).longValue());
                    r.createCell(6).setCellValue(((Number) item.get("pacsAprobados")).longValue());
                    r.createCell(7).setCellValue(((Number) item.get("porcentajeEntregaPac")).doubleValue());
                    r.createCell(8).setCellValue(((Number) item.get("seguimientoPromedioPct")).doubleValue());
                    r.createCell(9).setCellValue(((Number) item.get("incumplimientos")).longValue());
                    r.createCell(10).setCellValue(((Number) item.get("reincidencias")).longValue());
                    r.createCell(11).setCellValue(((Number) item.get("auditoriasCount")).longValue());
                    r.createCell(12).setCellValue(String.valueOf(item.get("estado")));
                }
                for (int i = 0; i < cols.length; i++) sheet.autoSizeColumn(i);
            }
            wb.write(baos);
            return baos.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Error generando reporte Excel ejecutivo: " + ex.getMessage(), ex);
        }
    }

    @Transactional(readOnly = true)
    public byte[] exportNationalPdf(Long requestedSedeId, String gestionCodigo) {
        Map<String, Object> payload = getNationalBoard(requestedSedeId, gestionCodigo);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> ranking = (List<Map<String, Object>>) payload.getOrDefault("rankingSedes", Collections.emptyList());

        try (PDDocument document = new PDDocument(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            PDFont fontBold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            PDFont fontRegular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);

            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);

            float margin = 36f;
            float pageWidth = page.getMediaBox().getWidth();
            float y = page.getMediaBox().getHeight() - 44f;

            try (PDPageContentStream cs = new PDPageContentStream(document, page)) {
                drawPdfText(cs, fontBold, 14f, margin, y, "UNITEPC - INFORME EJECUTIVO MULTISEDE SISA 2.0");
                y -= 18f;
                String gestion = String.valueOf(payload.getOrDefault("gestionActiva", "--"));
                String ts = ZonedDateTime.now(ZoneId.of("America/La_Paz"))
                        .format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));
                drawPdfText(cs, fontRegular, 9.5f, margin, y,
                        "Gestion: " + gestion + "  |  Generado: " + ts + " (America/La_Paz)  |  Fuente: PostgreSQL + SEA");
                y -= 24f;

                // Column layout across A4 portrait (~523pt usable width)
                float[] colX = {margin, margin + 32f, margin + 178f, margin + 238f, margin + 292f, margin + 344f, margin + 394f, margin + 450f, margin + 492f};
                String[] headers = {"Pos", "Sede", "Cumpl.", "Doc.", "Carr.", "Grupos", "PACs", "Audit.", "Esc."};

                cs.setLineWidth(0.75f);
                cs.moveTo(margin, y + 12f);
                cs.lineTo(pageWidth - margin, y + 12f);
                cs.stroke();

                for (int i = 0; i < headers.length; i++) {
                    drawPdfText(cs, fontBold, 8.5f, colX[i], y, headers[i]);
                }
                y -= 6f;
                cs.moveTo(margin, y);
                cs.lineTo(pageWidth - margin, y);
                cs.stroke();
                y -= 14f;

                for (Map<String, Object> item : ranking) {
                    if (y < 60f) break;
                    String rank = String.valueOf(item.getOrDefault("rank", "")) + "o";
                    String sedeLabel = truncateForPdf(
                            item.getOrDefault("sedeNombre", "") + " (" + item.getOrDefault("sedeCodigo", "") + ")", 28);
                    String cumpl = String.format(Locale.US, "%.1f%%", ((Number) item.getOrDefault("cumplimientoPct", 0)).doubleValue());
                    String docs = String.valueOf(((Number) item.getOrDefault("docentesCount", 0)).longValue());
                    String cars = String.valueOf(((Number) item.getOrDefault("carrerasCount", 0)).longValue());
                    String grps = String.valueOf(((Number) item.getOrDefault("gruposCount", 0)).longValue());
                    String pacs = ((Number) item.getOrDefault("pacsAprobados", 0)).longValue() + "/"
                            + ((Number) item.getOrDefault("pacsTotales", 0)).longValue();
                    String auds = String.valueOf(((Number) item.getOrDefault("auditoriasCount", 0)).longValue());
                    String esc = String.valueOf(((Number) item.getOrDefault("reincidenciasEscaladas", 0)).longValue());

                    String[] vals = {rank, sedeLabel, cumpl, docs, cars, grps, pacs, auds, esc};
                    for (int i = 0; i < vals.length; i++) {
                        drawPdfText(cs, fontRegular, 8.5f, colX[i], y, vals[i]);
                    }
                    y -= 16f;
                }
            }

            document.save(baos);
            return baos.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Error generando informe ejecutivo PDF: " + ex.getMessage(), ex);
        }
    }

    private String resolveGatewayCareerCode(GroupItemDto gg, CatalogSnapshot snap) {
        if (gg == null) return "";
        if (hasText(gg.careerCode())) {
            return gg.careerCode().trim().toUpperCase();
        }
        if (hasText(gg.syllabusCourseId()) && snap != null) {
            SeaMateria sm = snap.materiasById.get(gg.syllabusCourseId().trim());
            if (sm != null && hasText(sm.getCarreraId())) {
                SeaCarrera sc = snap.carrerasById.get(sm.getCarreraId().trim());
                if (sc != null && hasText(sc.getCodigo())) {
                    return sc.getCodigo().trim().toUpperCase();
                }
            }
        }
        return "";
    }

    private static void drawPdfText(PDPageContentStream cs, PDFont font, float size, float x, float y, String text) throws IOException {
        cs.beginText();
        cs.setFont(font, size);
        cs.newLineAtOffset(x, y);
        cs.showText(toWinAnsiSafe(text));
        cs.endText();
    }

    private static String truncateForPdf(String text, int maxLen) {
        String safe = toWinAnsiSafe(text);
        if (safe.length() <= maxLen) return safe;
        return safe.substring(0, Math.max(0, maxLen - 3)) + "...";
    }

    private static String toWinAnsiSafe(String raw) {
        if (raw == null) return "";
        String cleaned = raw
                .replace('\u2022', '-')
                .replace('\u2013', '-')
                .replace('\u2014', '-')
                .replace('\u00B0', 'o')
                .replace('\n', ' ')
                .replace('\r', ' ');
        StringBuilder sb = new StringBuilder(cleaned.length());
        for (int i = 0; i < cleaned.length(); i++) {
            char c = cleaned.charAt(i);
            if ((c >= 0x20 && c <= 0x7E) || (c >= 0xA0 && c <= 0xFF)) {
                sb.append(c);
            } else {
                sb.append(' ');
            }
        }
        return sb.toString();
    }

    private Map<String, Object> buildDocenteSummary(
            Usuario user, String gestionCodigo, Sede effectiveSede, CatalogSnapshot snap) {
        String ci = hasText(user.getCi()) ? user.getCi().trim() : user.getUsername();
        List<SeaGrupo> myGrupos = this.seaGrupoRepository.findByDocenteCiFlexible(ci);
        Set<String> myMatCodes = new LinkedHashSet<>();
        for (SeaGrupo g : myGrupos) {
            SeaMateria m = g.getMateriaId() != null ? snap.materiasById.get(g.getMateriaId()) : null;
            if (m != null && m.getCodigo() != null) myMatCodes.add(m.getCodigo().trim().toUpperCase());
        }

        long pacsTotales = 0;
        long pacsAprobados = 0;
        long pacsEnPlanificacion = 0;
        for (Pac p : this.pacRepository.findByDocenteCiIgnoreCaseOrderByActualizadoEnDesc(ci)) {
            pacsTotales++;
            if (p.getEstado() == EstadoPlanificacion.APROBADO) pacsAprobados++;
            else pacsEnPlanificacion++;
        }

        long segCount = this.seguimientoClaseRepository.findByDocenteCiFlexibleOrderByFechaEjecucionDesc(ci).size();
        long asistCount = this.asistenciaSesionRepository
                .findByDocenteCiFlexibleAndGestionCodigoWithEstudiantes(ci, gestionCodigo).size();

        String estadoCarpeta = "SIN_PLANIFICACION";
        if (pacsTotales > 0) {
            estadoCarpeta = (pacsAprobados == pacsTotales) ? "APROBADO" : "EN_ELABORACION";
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("modo", "DOCENTE");
        out.put("gestionActiva", gestionCodigo);
        out.put("sedeId", effectiveSede != null ? effectiveSede.getId() : null);
        out.put("sedeNombre", effectiveSede != null ? effectiveSede.getNombre() : "Sede asignada");
        out.put("estadoCarpeta", estadoCarpeta);
        out.put("totalAsignaturas", myMatCodes.size());
        out.put("totalGrupos", myGrupos.size());
        out.put("pacsTotales", pacsTotales);
        out.put("pacsAprobados", pacsAprobados);
        out.put("pacsEnPlanificacion", pacsEnPlanificacion);
        out.put("seguimientosRegistrados", segCount);
        out.put("asistenciaSesionesCount", asistCount);
        return out;
    }

    private CatalogSnapshot loadCatalogSnapshot() {
        Map<String, String> sedeKeyByCampusName = new HashMap<>();
        for (Campus c : this.campusRepository.findAll()) {
            if (hasText(c.getNombre()) && c.getSede() != null && hasText(c.getSede().getCodigo())) {
                sedeKeyByCampusName.putIfAbsent(c.getNombre().trim().toUpperCase(), normalizeSedeKey(c.getSede().getCodigo()));
            }
        }
        Map<String, SeaCarrera> carrerasById = new LinkedHashMap<>();
        for (SeaCarrera sc : this.seaCarreraRepository.findAll()) {
            if (sc.getId() != null) carrerasById.put(sc.getId(), sc);
        }
        Map<String, SeaMateria> materiasById = new LinkedHashMap<>();
        Map<String, String> sedeKeyByMatCode = new HashMap<>();
        for (SeaMateria m : this.seaMateriaRepository.findAll()) {
            if (m.getId() != null) materiasById.put(m.getId(), m);
            SeaCarrera sc = m.getCarreraId() != null ? carrerasById.get(m.getCarreraId()) : null;
            if (m.getCodigo() != null && sc != null && hasText(sc.getSedeCodigo())) {
                sedeKeyByMatCode.putIfAbsent(m.getCodigo().trim().toUpperCase(), normalizeSedeKey(sc.getSedeCodigo()));
            }
        }
        List<SeaGrupo> allGrupos = this.seaGrupoRepository.findAll();
        for (SeaGrupo g : allGrupos) {
            SeaMateria m = g.getMateriaId() != null ? materiasById.get(g.getMateriaId()) : null;
            SeaCarrera sc = (m != null && m.getCarreraId() != null) ? carrerasById.get(m.getCarreraId()) : null;
            String gSedeKey = resolveSedeFromCampusOrCareer(g.getCampus(), sc, sedeKeyByCampusName);
            if (hasText(gSedeKey) && m != null && hasText(m.getCodigo())) {
                sedeKeyByMatCode.putIfAbsent(m.getCodigo().trim().toUpperCase(), gSedeKey);
            }
        }
        Map<String, String> sedeKeyByCareerCode = new HashMap<>();
        for (SeaCarrera sc : carrerasById.values()) {
            if (sc.getCodigo() != null && hasText(sc.getSedeCodigo())) {
                sedeKeyByCareerCode.putIfAbsent(sc.getCodigo().trim().toUpperCase(), normalizeSedeKey(sc.getSedeCodigo()));
            }
        }
        return new CatalogSnapshot(carrerasById, materiasById, allGrupos, sedeKeyByMatCode, sedeKeyByCareerCode, sedeKeyByCampusName);
    }

    private String resolveGrupoSedeKey(SeaGrupo g, SeaCarrera sc, CatalogSnapshot snap) {
        return resolveSedeFromCampusOrCareer(g != null ? g.getCampus() : null, sc, snap != null ? snap.sedeKeyByCampusName : Collections.emptyMap());
    }

    private static String resolveSedeFromCampusOrCareer(String campusName, SeaCarrera sc, Map<String, String> dbCampusMap) {
        if (hasText(campusName)) {
            String up = campusName.trim().toUpperCase();
            if (dbCampusMap != null && dbCampusMap.containsKey(up)) {
                return dbCampusMap.get(up);
            }
            if (up.contains("MIRAFLORES") || up.contains("LA PAZ")) return "LPZ";
            if (up.contains("CANDELARIA") || up.contains("CLINICA") || up.contains("PARA") || up.contains("VILLA ADELA") || up.contains("EL ALTO")) return "EAL";
            if (up.contains("AMISTAD") || up.contains("COBIJA")) return "CBJ";
            if (up.contains("CACHUELA") || up.contains("MAMORE") || up.contains("GUAYARAMER")) return "GUA";
            if (up.contains("MAYO") || up.contains("IVIRGARZAMA")) return "IVI";
            if (up.contains("PANTANAL") || up.contains("TUYUYU") || up.contains("QUIJARRO")) return "PTO";
            if (up.contains("PROGRESO") || up.contains("SANTA CRUZ")) return "STC";
            if (up.contains("CARANAVI")) return "CVI";
            if (up.contains("JUAN PABLO") || up.contains("COLONIAL") || up.contains("FLORIDA") || up.contains("ARTS") || up.contains("ZAMBRANA")) return "CBB";
        }
        if (sc != null && hasText(sc.getSedeCodigo())) {
            return normalizeSedeKey(sc.getSedeCodigo());
        }
        return "";
    }

    private boolean matchesPacScope(Pac p, String sedeKey, Set<String> careerFilter, CatalogSnapshot snap) {
        String pCar = resolvePacCareerCode(p);
        String pMat = resolvePacMateriaCode(p);
        if (sedeKey != null && p.getAsignacion() != null && p.getAsignacion().getCampus() != null
                && p.getAsignacion().getCampus().getSede() != null) {
            if (!sedeKey.equals(normalizeSedeKey(p.getAsignacion().getCampus().getSede().getCodigo()))) {
                return false;
            }
            if (careerFilter == null) return true;
        }
        return matchesRecordScope(pCar, pMat, sedeKey, careerFilter, snap);
    }

    private boolean matchesRecordScope(String carCode, String matCode, String sedeKey, Set<String> careerFilter, CatalogSnapshot snap) {
        if (careerFilter != null && (!hasText(carCode) || !careerFilter.contains(carCode))) {
            return false;
        }
        if (sedeKey != null) {
            String resolvedSede = hasText(matCode) ? snap.sedeKeyByMatCode.get(matCode) : null;
            if (resolvedSede == null && hasText(carCode)) resolvedSede = snap.sedeKeyByCareerCode.get(carCode);
            return resolvedSede != null && sedeKey.equals(resolvedSede);
        }
        return true;
    }

    private String resolvePacCareerCode(Pac p) {
        if (hasText(p.getCarreraCodigo())) return p.getCarreraCodigo().trim().toUpperCase();
        if (p.getAsignacion() != null && p.getAsignacion().getCarrera() != null && hasText(p.getAsignacion().getCarrera().getCodigo())) {
            return p.getAsignacion().getCarrera().getCodigo().trim().toUpperCase();
        }
        return "";
    }

    private String resolvePacMateriaCode(Pac p) {
        if (hasText(p.getMateriaCodigo())) return p.getMateriaCodigo().trim().toUpperCase();
        if (p.getAsignacion() != null && p.getAsignacion().getAsignatura() != null && hasText(p.getAsignacion().getAsignatura().getCodigo())) {
            return p.getAsignacion().getAsignatura().getCodigo().trim().toUpperCase();
        }
        return "";
    }

    private List<Map<String, Object>> buildOfficialSedesList() {
        return this.sedeRepository.findAll().stream()
                .sorted(Comparator.comparing(Sede::getId))
                .map(s -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", s.getId());
                    m.put("codigo", s.getCodigo());
                    m.put("nombre", s.getNombre());
                    m.put("departamento", s.getDepartamento());
                    return m;
                })
                .toList();
    }

    private RolUsuario resolveEffectiveRole(Usuario user) {
        Authentication auth = SecurityContextHolder.getContext() != null
                ? SecurityContextHolder.getContext().getAuthentication()
                : null;
        if (auth != null && auth.getAuthorities() != null) {
            Set<String> authNames = new LinkedHashSet<>();
            for (GrantedAuthority ga : auth.getAuthorities()) {
                if (ga != null && hasText(ga.getAuthority())) {
                    authNames.add(ga.getAuthority().trim().toUpperCase());
                }
            }
            for (RolUsuario r : List.of(
                    RolUsuario.ROLE_ADMIN,
                    RolUsuario.ROLE_VICERRECTOR_NACIONAL,
                    RolUsuario.ROLE_VICERRECTOR_SEDE,
                    RolUsuario.ROLE_DIR_ACADEMICA,
                    RolUsuario.ROLE_DIR_CARRERA,
                    RolUsuario.ROLE_DOCENTE)) {
                if (authNames.contains(r.name())) {
                    return r;
                }
            }
        }
        return (user != null && user.getRol() != null) ? user.getRol() : RolUsuario.ROLE_DOCENTE;
    }

    private Long resolveEffectiveSedeId(RolUsuario role, Usuario user, Long requestedSedeId) {
        if (role == RolUsuario.ROLE_ADMIN || role == RolUsuario.ROLE_VICERRECTOR_NACIONAL) {
            return requestedSedeId;
        }
        if (user != null && user.getSede() != null) {
            return user.getSede().getId();
        }
        return requestedSedeId;
    }

    private String resolveEffectiveGestionCode(String gestionCodigo) {
        if (hasText(gestionCodigo)) return gestionCodigo.trim();
        return this.gestionRepository.findByEstado(EstadoGestion.EN_CURSO).stream()
                .findFirst()
                .or(() -> this.gestionRepository.findByEstado(EstadoGestion.PLANIFICACION).stream().findFirst())
                .map(Gestion::getCodigo)
                .orElse("2-2026");
    }

    private double computeCompositeCompliance(
            long pacTot, long pacAprob, long segTot, double segScoreSum, long audTot, long audConf) {
        List<Double> components = new ArrayList<>();
        if (pacTot > 0) components.add((pacAprob * 100.0) / pacTot);
        if (segTot > 0) components.add(segScoreSum / segTot);
        if (audTot > 0) components.add((audConf * 100.0) / audTot);
        if (components.isEmpty()) return 0.0;
        double sum = 0.0;
        for (Double d : components) sum += d;
        return round2(sum / components.size());
    }

    private static String normalizeSedeKey(String code) {
        if (code == null) return "";
        String up = code.trim().toUpperCase();
        if ("CBA".equals(up) || "CBBA".equals(up)) return "CBB";
        if ("SCZ".equals(up)) return "STC";
        return up;
    }

    private static double round2(double v) {
        return BigDecimal.valueOf(v).setScale(1, RoundingMode.HALF_UP).doubleValue();
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    private List<CareerDto> safeGatewayCareers() {
        if (this.gatewayClient == null) return Collections.emptyList();
        try {
            List<CareerDto> list = this.gatewayClient.getCareers("CBA");
            return list != null ? list : Collections.emptyList();
        } catch (Exception ex) {
            return Collections.emptyList();
        }
    }

    private List<GroupItemDto> safeGatewayGroups(String term, String branchUuid) {
        if (this.gatewayClient == null || !hasText(branchUuid)) return Collections.emptyList();
        try {
            List<GroupItemDto> list = this.gatewayClient.getGroups(term, branchUuid, null, null);
            return list != null ? list : Collections.emptyList();
        } catch (Exception ex) {
            return Collections.emptyList();
        }
    }

    private record CatalogSnapshot(
            Map<String, SeaCarrera> carrerasById,
            Map<String, SeaMateria> materiasById,
            List<SeaGrupo> allGrupos,
            Map<String, String> sedeKeyByMatCode,
            Map<String, String> sedeKeyByCareerCode,
            Map<String, String> sedeKeyByCampusName) {
    }
}
