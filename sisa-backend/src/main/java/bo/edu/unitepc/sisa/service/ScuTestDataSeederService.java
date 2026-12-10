package bo.edu.unitepc.sisa.service;

import bo.edu.unitepc.sisa.domain.enums.*;
import bo.edu.unitepc.sisa.domain.model.*;
import bo.edu.unitepc.sisa.domain.repository.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.*;

/**
 * Idempotent on-demand DB Test Seeder operating on real SEA catalog subjects/groups/teachers
 * (or offline fallback structures only when SEA tables are empty), tagging every record with
 * SEED_TAG so production databases can be cleanly populated for QA and purged afterwards
 * without disturbing real user or SEA data.
 */
@Service
public class ScuTestDataSeederService {

    public static final String SEED_TAG = "SISA_TEST_SEED";
    private static final Logger log = LoggerFactory.getLogger(ScuTestDataSeederService.class);

    private final SedeRepository sedeRepository;
    private final CampusRepository campusRepository;
    private final CarreraRepository carreraRepository;
    private final AsignaturaRepository asignaturaRepository;
    private final GestionRepository gestionRepository;
    private final UsuarioRepository usuarioRepository;
    private final AsignacionDocenteRepository asignacionDocenteRepository;
    private final ProgramaAnaliticoRepository programaAnaliticoRepository;
    private final PacRepository pacRepository;
    private final PlanDeClaseRepository planDeClaseRepository;
    private final SeguimientoClaseRepository seguimientoClaseRepository;
    private final AsistenciaSesionRepository asistenciaSesionRepository;
    private final SeguimientoAccionCarreraRepository accionCarreraRepository;
    private final SeguimientoAccionEstudianteRepository accionEstudianteRepository;
    private final AuditoriaInSituSeaRepository auditoriaInSituSeaRepository;
    private final SeaCarreraRepository seaCarreraRepository;
    private final SeaMateriaRepository seaMateriaRepository;
    private final SeaGrupoRepository seaGrupoRepository;

    @PersistenceContext
    private EntityManager entityManager;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private ScuGrupoCatalogService grupoCatalogService;

    public ScuTestDataSeederService(
            SedeRepository sedeRepository,
            CampusRepository campusRepository,
            CarreraRepository carreraRepository,
            AsignaturaRepository asignaturaRepository,
            GestionRepository gestionRepository,
            UsuarioRepository usuarioRepository,
            AsignacionDocenteRepository asignacionDocenteRepository,
            ProgramaAnaliticoRepository programaAnaliticoRepository,
            PacRepository pacRepository,
            PlanDeClaseRepository planDeClaseRepository,
            SeguimientoClaseRepository seguimientoClaseRepository,
            AsistenciaSesionRepository asistenciaSesionRepository,
            SeguimientoAccionCarreraRepository accionCarreraRepository,
            SeguimientoAccionEstudianteRepository accionEstudianteRepository,
            AuditoriaInSituSeaRepository auditoriaInSituSeaRepository,
            SeaCarreraRepository seaCarreraRepository,
            SeaMateriaRepository seaMateriaRepository,
            SeaGrupoRepository seaGrupoRepository) {
        this.sedeRepository = sedeRepository;
        this.campusRepository = campusRepository;
        this.carreraRepository = carreraRepository;
        this.asignaturaRepository = asignaturaRepository;
        this.gestionRepository = gestionRepository;
        this.usuarioRepository = usuarioRepository;
        this.asignacionDocenteRepository = asignacionDocenteRepository;
        this.programaAnaliticoRepository = programaAnaliticoRepository;
        this.pacRepository = pacRepository;
        this.planDeClaseRepository = planDeClaseRepository;
        this.seguimientoClaseRepository = seguimientoClaseRepository;
        this.asistenciaSesionRepository = asistenciaSesionRepository;
        this.accionCarreraRepository = accionCarreraRepository;
        this.accionEstudianteRepository = accionEstudianteRepository;
        this.auditoriaInSituSeaRepository = auditoriaInSituSeaRepository;
        this.seaCarreraRepository = seaCarreraRepository;
        this.seaMateriaRepository = seaMateriaRepository;
        this.seaGrupoRepository = seaGrupoRepository;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getEstado() {
        long pacs = countBySeedTag("pacs");
        long programas = countBySeedTag("programas_analiticos");
        long planes = countBySeedTag("planes_clase");
        long seguimientos = countBySeedTag("seguimientos_clases");
        long asistencias = countBySeedTag("asistencias_sesiones");
        long accionesCar = countBySeedTag("seguimiento_acciones_carrera");
        long accionesEst = countBySeedTag("seguimiento_acciones_estudiantiles");
        long auditorias = countBySeedTag("auditorias_in_situ_sea");
        long total = pacs + programas + planes + seguimientos + asistencias + accionesCar + accionesEst + auditorias;

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("seedTag", SEED_TAG);
        out.put("activo", total > 0);
        out.put("totalRegistrosPrueba", total);
        out.put("pacs", pacs);
        out.put("programasAnaliticos", programas);
        out.put("planesClase", planes);
        out.put("seguimientos", seguimientos);
        out.put("sesionesAsistencia", asistencias);
        out.put("accionesCarrera", accionesCar);
        out.put("accionesEstudiantiles", accionesEst);
        out.put("auditoriasInSitu", auditorias);
        return out;
    }

    @Transactional
    public Map<String, Object> limpiar() {
        int delAud = deleteBySeedTag("auditorias_in_situ_sea");
        int delAccCar = deleteBySeedTag("seguimiento_acciones_carrera");
        int delAccEst = deleteBySeedTag("seguimiento_acciones_estudiantiles");
        int delAsist = deleteBySeedTag("asistencias_sesiones");
        int delSeg = deleteBySeedTag("seguimientos_clases");
        int delPlanes = deleteBySeedTag("planes_clase");
        int delPacs = deleteBySeedTag("pacs");
        int delProg = deleteBySeedTag("programas_analiticos");
        int delAsig = deleteBySeedTag("asignaciones_docentes");

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "cleaned");
        out.put("seedTag", SEED_TAG);
        out.put("auditoriasEliminadas", delAud);
        out.put("accionesCarreraEliminadas", delAccCar);
        out.put("accionesEstudiantilesEliminadas", delAccEst);
        out.put("asistenciasEliminadas", delAsist);
        out.put("seguimientosEliminados", delSeg);
        out.put("planesEliminados", delPlanes);
        out.put("pacsEliminados", delPacs);
        out.put("programasEliminados", delProg);
        out.put("asignacionesEliminadas", delAsig);
        return out;
    }

    @Transactional
    public Map<String, Object> ejecutar() {
        return ejecutar("HAROLD ROJAS");
    }

    @Transactional
    public Map<String, Object> ejecutar(String docenteQuery) {
        limpiar();
        if (this.entityManager != null) {
            this.entityManager.flush();
        }

        String normalizedDocenteQuery = hasText(docenteQuery) ? docenteQuery.trim() : "HAROLD ROJAS";
        Gestion gestion = resolveOrCreateActiveGestion();
        String gestionCod = gestion.getCodigo();

        List<SeaCarrera> allSeaCarreras = this.seaCarreraRepository.findAll();
        List<SeaMateria> allSeaMaterias = this.seaMateriaRepository.findAll();
        List<SeaGrupo> allSeaGrupos = this.seaGrupoRepository.findAll();

        Map<String, SeaCarrera> seaCarById = new HashMap<>();
        for (SeaCarrera sc : allSeaCarreras) {
            if (sc.getId() != null) seaCarById.put(sc.getId(), sc);
        }
        Map<String, SeaMateria> seaMatById = new HashMap<>();
        for (SeaMateria sm : allSeaMaterias) {
            if (sm.getId() != null) seaMatById.put(sm.getId(), sm);
        }

        // Index real SEA groups by materiaId and career
        Map<String, List<SeaGrupo>> gruposByMatId = new LinkedHashMap<>();
        for (SeaGrupo g : allSeaGrupos) {
            if (g.getMateriaId() != null) {
                gruposByMatId.computeIfAbsent(g.getMateriaId(), k -> new ArrayList<>()).add(g);
            }
        }

        FeaturedTeacherSelection featured = findTeacherTargets(
                normalizedDocenteQuery, gestionCod, allSeaCarreras, allSeaMaterias, gruposByMatId, seaCarById);
        List<SeedSubjectTarget> targets = selectSeedTargets(
                featured, gestionCod, allSeaCarreras, allSeaMaterias, gruposByMatId, seaCarById);
        if (targets.isEmpty()) {
            targets = createFallbackLocalTargets();
        }

        int pacsCreados = 0;
        int planesCreados = 0;
        int seguimientosCreados = 0;
        int asistenciasCreadas = 0;
        int accionesCarreraCreadas = 0;
        int accionesEstCreadas = 0;
        int auditoriasCreadas = 0;

        LocalDate today = LocalDate.now();
        List<SeedStudent> cohort = buildStudentCohort();
        List<SeedSubjectTarget> attendanceTargets = new ArrayList<>();

        for (int idx = 0; idx < targets.size(); idx++) {
            SeedSubjectTarget t = targets.get(idx);
            // Alternate realistic Traffic Light profiles:
            // 0 = VERDE (up-to-date, APROBADO PAC + 14 followups)
            // 1 = AMARILLO (moderate lag, 9 followups with difficulty reasons + preventive career action)
            // 2 = ROJO (critical lag + OBSERVADO PAC + no recent attendance + escalado a Dir. Academica)
            // 3+ = MULTI-DOCENTE TEORICO + PRACTICO (dual PAC + dual plans + dual followups)
            int profile = idx % 4;
            if (t.dualMode) profile = 3;

            Usuario docenteUser = resolveOrFallbackDocente(t.teoricoCi, t.teoricoNombre);
            Carrera carreraEntity = resolveOrCreateCarrera(t.carreraCodigo, t.carreraNombre);
            Sede sedeEntity = resolveSedeByCode(t.sedeCodigo);
            Campus campusEntity = resolveOrCreateCampus(sedeEntity, t.campus);
            Asignatura asigEntity = resolveOrCreateAsignatura(carreraEntity, t.materiaCodigo, t.materiaNombre, t.semestre);

            AsignacionDocente asigDoc = new AsignacionDocente();
            asigDoc.setGestion(gestion);
            asigDoc.setCarrera(carreraEntity);
            asigDoc.setAsignatura(asigEntity);
            asigDoc.setDocente(docenteUser);
            asigDoc.setCampus(campusEntity);
            asigDoc.setGrupoParalelo(t.teoricoGrupo);
            asigDoc.setTurno(TurnoClase.MANANA);
            asigDoc.setAula(t.teoricoAula);
            asigDoc.setDiasSemana("LUNES,MIERCOLES");
            asigDoc.setHorarioInicio(LocalTime.of(8, 0));
            asigDoc.setHorarioFin(LocalTime.of(10, 15));
            asigDoc.setActivo(true);
            asigDoc.setCourseType(t.dualMode ? "TEORICO_PRACTICA" : "TEORICA");
            asigDoc.setComponentType("TEO");
            asigDoc.setSeedTag(SEED_TAG);
            asigDoc = this.asignacionDocenteRepository.save(asigDoc);

            if (this.programaAnaliticoRepository.findByAsignacionId(asigDoc.getId()).isEmpty()) {
                ProgramaAnalitico prog = buildProgramaAnalitico(asigDoc, t,
                        profile == 2 ? EstadoPlanificacion.OBSERVADO : EstadoPlanificacion.APROBADO);
                this.programaAnaliticoRepository.save(prog);
            }

            EstadoPlanificacion pacEstado = switch (profile) {
                case 2 -> EstadoPlanificacion.OBSERVADO;
                default -> EstadoPlanificacion.APROBADO;
            };
            Pac pacTeo = buildPac(asigDoc, t, "TEORICO", t.teoricoCi, t.teoricoNombre, pacEstado, 20);
            if (profile == 2) {
                pacTeo.setObservacionesRevision("[Prueba BD] Completar instrumentos de evaluación formativa en semanas 12-16.");
            }
            pacTeo = this.pacRepository.save(pacTeo);
            pacsCreados++;

            int plansToCreate = (idx == 0) ? pacTeo.getSesiones().size() : ((profile == 2) ? 1 : 4);
            Set<Integer> planIndices = new LinkedHashSet<>();
            for (int pIdx = 0; pIdx < Math.min(plansToCreate, pacTeo.getSesiones().size()); pIdx++) {
                planIndices.add(pIdx);
            }
            // Also create a PlanDeClase for today's scheduled session (index 12 -> semana 13) so Auditoría en Aula shows didactic moments live
            if (profile != 2 && pacTeo.getSesiones().size() > 12) {
                planIndices.add(12);
            }
            for (Integer pIdx : planIndices) {
                SesionMatriz7 ses = pacTeo.getSesiones().get(pIdx);
                PlanDeClase pc = buildPlanDeClase(ses, "TEORICO",
                        profile == 2 ? EstadoPlanificacion.BORRADOR : EstadoPlanificacion.APROBADO);
                this.planDeClaseRepository.save(pc);
                planesCreados++;
            }

            // Practical PAC if subject has practice groups or is the featured QA showcase subject (idx == 0)
            Pac pacPra = null;
            if (t.practicoGrupo != null || idx == 0) {
                String praDocCi = hasText(t.practicoCi) ? t.practicoCi : t.teoricoCi;
                String praDocNom = hasText(t.practicoNombre) ? t.practicoNombre : t.teoricoNombre;
                pacPra = buildPac(null, t, "PRACTICO", praDocCi, praDocNom, EstadoPlanificacion.APROBADO, 20);
                pacPra = this.pacRepository.save(pacPra);
                pacsCreados++;
                int pracPlansTarget = (idx == 0) ? pacPra.getSesiones().size() : Math.min(4, pacPra.getSesiones().size());
                for (int pIdx = 0; pIdx < pracPlansTarget; pIdx++) {
                    PlanDeClase pcPra = buildPlanDeClase(pacPra.getSesiones().get(pIdx), "PRACTICO", EstadoPlanificacion.APROBADO);
                    this.planDeClaseRepository.save(pcPra);
                    planesCreados++;
                }
            }

            // Follow-up records matching profile
            int segCount = switch (profile) {
                case 0 -> 14; // 70% vs 65% planned -> VERDE
                case 1 -> 10; // ~45% vs 65% planned -> AMARILLO
                case 2 -> 4;  // ~15% vs 65% planned -> ROJO
                default -> 13; // ~65% vs 65% planned -> VERDE Teo + Pra
            };
            for (int sIdx = 0; sIdx < segCount && sIdx < pacTeo.getSesiones().size(); sIdx++) {
                SesionMatriz7 sm = pacTeo.getSesiones().get(sIdx);
                LocalDate fechaExec = today.minusDays((segCount - sIdx) * 3L);
                if (this.seguimientoClaseRepository.findByMateriaCodigoAndFechaEjecucionAndTipoClaseAndComision(
                        t.materiaCodigo, fechaExec, TipoSesion.TEORICA, t.teoricoGrupo).isPresent()) {
                    continue;
                }
                EstadoCumplimientoTema est;
                if (idx == 0) {
                    // Varied class follow-ups for featured teacher across multiple sessions
                    if (sIdx == 5 || sIdx == 10) {
                        est = EstadoCumplimientoTema.PARCIALMENTE_CUMPLIDO;
                    } else if (sIdx == 7) {
                        est = EstadoCumplimientoTema.NO_CUMPLIDO;
                    } else {
                        est = EstadoCumplimientoTema.TOTALMENTE_CUMPLIDO;
                    }
                } else if (profile == 0 || profile == 3) {
                    est = (sIdx == segCount - 1 && profile == 3)
                            ? EstadoCumplimientoTema.PARCIALMENTE_CUMPLIDO
                            : EstadoCumplimientoTema.TOTALMENTE_CUMPLIDO;
                } else if (profile == 1) {
                    est = (sIdx % 3 == 0) ? EstadoCumplimientoTema.PARCIALMENTE_CUMPLIDO : EstadoCumplimientoTema.TOTALMENTE_CUMPLIDO;
                } else {
                    est = (sIdx % 2 == 0) ? EstadoCumplimientoTema.NO_CUMPLIDO : EstadoCumplimientoTema.PARCIALMENTE_CUMPLIDO;
                }
                SeguimientoClase seg = buildSeguimiento(sm, t.materiaCodigo, t.carreraCodigo,
                        t.teoricoCi, fechaExec, TipoSesion.TEORICA, t.teoricoGrupo, est);
                this.seguimientoClaseRepository.save(seg);
                seguimientosCreados++;
            }

            if (pacPra != null) {
                for (int sIdx = 0; sIdx < 11 && sIdx < pacPra.getSesiones().size(); sIdx++) {
                    SesionMatriz7 sm = pacPra.getSesiones().get(sIdx);
                    LocalDate fechaExec = today.minusDays((11 - sIdx) * 4L + 1);
                    if (this.seguimientoClaseRepository.findByMateriaCodigoAndFechaEjecucionAndTipoClaseAndComision(
                            t.materiaCodigo, fechaExec, TipoSesion.PRACTICA, t.practicoGrupo).isPresent()) {
                        continue;
                    }
                    EstadoCumplimientoTema est = (sIdx % 4 == 0)
                            ? EstadoCumplimientoTema.PARCIALMENTE_CUMPLIDO
                            : EstadoCumplimientoTema.TOTALMENTE_CUMPLIDO;
                    SeguimientoClase seg = buildSeguimiento(sm, t.materiaCodigo, t.carreraCodigo,
                            t.practicoCi, fechaExec, TipoSesion.PRACTICA, t.practicoGrupo, est);
                    this.seguimientoClaseRepository.save(seg);
                    seguimientosCreados++;
                }
            }

            // Attendance sessions (omit recent marks on profile 2 so missed/late roll-call alerts fire!)
            if (profile != 2) {
                int sesNum = 4;
                for (int aIdx = 0; aIdx < sesNum; aIdx++) {
                    LocalDate fechaAsist = today.minusDays((sesNum - aIdx) * 3L);
                    if (this.asistenciaSesionRepository.findByMateriaCodigoAndFechaAndTipoClaseAndComision(
                            t.materiaCodigo, fechaAsist, "TEORICA", t.teoricoGrupo).isPresent()) {
                        continue;
                    }
                    Long m7Id = aIdx < pacTeo.getSesiones().size() ? pacTeo.getSesiones().get(aIdx).getId() : null;
                    AsistenciaSesion ses = buildAttendanceSession(
                            t.materiaCodigo, t.materiaNombre, gestionCod, fechaAsist,
                            "TEORICA", t.teoricoGrupo, t.teoricoCi, t.teoricoNombre, t.carreraCodigo,
                            t.carreraNombre, m7Id, aIdx, cohort);
                    this.asistenciaSesionRepository.save(ses);
                    asistenciasCreadas++;
                }
                if (pacPra != null) {
                    LocalDate fechaPra = today.minusDays(2);
                    if (this.asistenciaSesionRepository.findByMateriaCodigoAndFechaAndTipoClaseAndComision(
                            t.materiaCodigo, fechaPra, "PRACTICA", t.practicoGrupo).isEmpty()) {
                        Long m7PraId = !pacPra.getSesiones().isEmpty() ? pacPra.getSesiones().get(0).getId() : null;
                        AsistenciaSesion sesPra = buildAttendanceSession(
                                t.materiaCodigo, t.materiaNombre, gestionCod, fechaPra,
                                "PRACTICA", t.practicoGrupo, t.practicoCi, t.practicoNombre, t.carreraCodigo,
                                t.carreraNombre, m7PraId, 1, cohort);
                        this.asistenciaSesionRepository.save(sesPra);
                        asistenciasCreadas++;
                    }
                }
                attendanceTargets.add(t);
            } else {
                // One stale attendance session 8 days ago to trigger delayed roll-call alert
                LocalDate staleDate = today.minusDays(8);
                if (this.asistenciaSesionRepository.findByMateriaCodigoAndFechaAndTipoClaseAndComision(
                        t.materiaCodigo, staleDate, "TEORICA", t.teoricoGrupo).isEmpty()) {
                    Long m7Id = !pacTeo.getSesiones().isEmpty() ? pacTeo.getSesiones().get(0).getId() : null;
                    AsistenciaSesion ses = buildAttendanceSession(
                            t.materiaCodigo, t.materiaNombre, gestionCod, staleDate,
                            "TEORICA", t.teoricoGrupo, t.teoricoCi, t.teoricoNombre, t.carreraCodigo,
                            t.carreraNombre, m7Id, 0, cohort);
                    this.asistenciaSesionRepository.save(ses);
                    asistenciasCreadas++;
                }
            }

            // Career Actions & Escalations
            if (idx == 0) {
                this.accionCarreraRepository.save(buildAccionCarrera(
                        t, sedeEntity.getId(), gestionCod,
                        "EXHORTO_PREVENTIVO", "ATENCION",
                        "Seguimiento preventivo de clase reprogramada en " + t.materiaNombre,
                        "Verificación de reposición de sesión parcial/reprogramada con respaldo de evidencias en aula.",
                        false, "EN_SEGUIMIENTO"));
                accionesCarreraCreadas++;
            }
            if (profile == 1) {
                this.accionCarreraRepository.save(buildAccionCarrera(
                        t, sedeEntity.getId(), gestionCod,
                        "EXHORTO_PREVENTIVO", "ATENCION",
                        "Desfase moderado respecto a semana de corte",
                        "Se solicita reprogramar evaluación formativa en " + t.materiaNombre,
                        false, "EN_SEGUIMIENTO"));
                accionesCarreraCreadas++;
            } else if (profile == 2) {
                SeguimientoAccionCarrera esc = buildAccionCarrera(
                        t, sedeEntity.getId(), gestionCod,
                        "ESCALAR_REINCIDENCIA", "REINCIDENCIA_GRAVE",
                        "Incumplimiento reiterado de secuencia didáctica y registro de lista",
                        "Desfase crítico acumulado en " + t.materiaNombre + "; se solicita verificación en aula por Dirección Académica.",
                        true, "ESCALADO");
                esc = this.accionCarreraRepository.save(esc);
                accionesCarreraCreadas++;

                // Audit against escalated case + another conforme spot-check
                this.auditoriaInSituSeaRepository.save(buildAuditoriaSea(
                        t, sedeEntity, "OBSERVADO", "ATRASO_LEVE", false, true, false,
                        "Se constató inicio tardío y falta de instrumento de evaluación planificado.",
                        esc.getId(), OffsetDateTime.now().minusHours(5)));
                auditoriasCreadas++;
            } else {
                this.auditoriaInSituSeaRepository.save(buildAuditoriaSea(
                        t, sedeEntity, "CONFORME", "PUNTUAL", true, true, true,
                        "Desarrollo normal acorde al PAC Matriz 7 y participación activa.",
                        null, OffsetDateTime.now().minusDays(profile + 1L)));
                auditoriasCreadas++;
            }
        }

        // Seed Student Support Actions on real at-risk seeded students
        if (!attendanceTargets.isEmpty()) {
            SeedSubjectTarget mainMat = attendanceTargets.get(0);
            SeedStudent criticalEst = cohort.get(1); // >= 4 consecutive absences
            this.accionEstudianteRepository.save(buildAccionEstudiantil(
                    mainMat, gestionCod, criticalEst, "CRITICO", "CITACION_TUTORIA",
                    "Citación preventiva por faltas consecutivas y riesgo de inhabilitación (< 80%).", "ABIERTO"));
            accionesEstCreadas++;

            SeedStudent warnEst = cohort.get(2); // recurrent tardiness
            this.accionEstudianteRepository.save(buildAccionEstudiantil(
                    mainMat, gestionCod, warnEst, "PREVENTIVO", "ENTREVISTA_APOYO",
                    "Seguimiento por atrasos recurrentes en bloque matutino.", "EN_SEGUIMIENTO"));
            accionesEstCreadas++;
        }

        // 3 CARSIS targets (VERDE, AMARILLO, ROJO + ESCALACION) + 2 CARMED multi-docente Teo/Pra + cross-branch audits
        auditoriasCreadas += seedCrossBranchAudits(gestionCod, allSeaCarreras, seaMatById, gruposByMatId, allSeaGrupos);

        List<Map<String, Object>> featuredMaterias = new ArrayList<>();
        for (SeedSubjectTarget ft : featured.targets()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("codigo", ft.materiaCodigo());
            m.put("nombre", ft.materiaNombre());
            m.put("carrera", ft.carreraCodigo());
            m.put("campus", ft.campus());
            m.put("comision", ft.teoricoGrupo());
            featuredMaterias.add(m);
        }
        SeedSubjectTarget primaryFeatured = featured.targets().isEmpty() ? targets.get(0) : featured.targets().get(0);
        Map<String, Object> docenteDestacado = new LinkedHashMap<>();
        docenteDestacado.put("query", normalizedDocenteQuery);
        docenteDestacado.put("encontradoEnSea", featured.foundInSea());
        docenteDestacado.put("docenteNombre", primaryFeatured.teoricoNombre());
        docenteDestacado.put("docenteCi", primaryFeatured.teoricoCi());
        docenteDestacado.put("materias", featuredMaterias);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("status", "seeded");
        summary.put("seedTag", SEED_TAG);
        summary.put("gestionCodigo", gestionCod);
        summary.put("docenteDestacado", docenteDestacado);
        summary.put("materiasSembradas", targets.size());
        summary.put("pacsCreados", pacsCreados);
        summary.put("planesClaseCreados", planesCreados);
        summary.put("seguimientosCreados", seguimientosCreados);
        summary.put("sesionesAsistenciaCreadas", asistenciasCreadas);
        summary.put("accionesCarreraCreadas", accionesCarreraCreadas);
        summary.put("accionesEstudiantilesCreadas", accionesEstCreadas);
        summary.put("auditoriasInSituCreadas", auditoriasCreadas);
        return summary;
    }

    private FeaturedTeacherSelection findTeacherTargets(
            String docenteQuery,
            String gestionCod,
            List<SeaCarrera> seaCarreras,
            List<SeaMateria> allMats,
            Map<String, List<SeaGrupo>> gruposByMatId,
            Map<String, SeaCarrera> seaCarById) {

        List<SeedSubjectTarget> found = new ArrayList<>();
        Set<String> seenCodes = new HashSet<>();
        boolean foundInSea = false;
        List<String> tokens = tokenizeQuery(docenteQuery);

        if (!tokens.isEmpty() && this.grupoCatalogService != null) {
            List<String> careerCodes = new ArrayList<>();
            careerCodes.add("CARSIS");
            careerCodes.add("CARMED");
            for (SeaCarrera sc : seaCarreras) {
                if (sc != null && hasText(sc.getCodigo())) {
                    String cc = sc.getCodigo().trim().toUpperCase();
                    if (!careerCodes.contains(cc)) careerCodes.add(cc);
                }
            }
            int scannedCareers = 0;
            for (String carCod : careerCodes) {
                if (found.size() >= 2 || foundInSea || scannedCareers++ >= 5) break;
                List<ScuGrupoCatalogService.GrupoDocenteCatalogItem> catalog = safeCatalogList(carCod, gestionCod);
                Map<String, List<ScuGrupoCatalogService.GrupoDocenteCatalogItem>> byMat = new LinkedHashMap<>();
                for (ScuGrupoCatalogService.GrupoDocenteCatalogItem item : catalog) {
                    if (matchesTeacherTokens(item.docenteNombre(), item.docenteCi(), tokens) && hasText(item.materiaCodigo())) {
                        byMat.computeIfAbsent(item.materiaCodigo().trim().toUpperCase(), k -> new ArrayList<>()).add(item);
                    }
                }
                for (Map.Entry<String, List<ScuGrupoCatalogService.GrupoDocenteCatalogItem>> e : byMat.entrySet()) {
                    if (found.size() >= 2) break;
                    if (seenCodes.add(e.getKey())) {
                        List<ScuGrupoCatalogService.GrupoDocenteCatalogItem> grpItems = e.getValue();
                        boolean dual = isDualCatalogGroup(grpItems);
                        String carNom = seaCarreras.stream()
                                .filter(sc -> sc != null && carCod.equalsIgnoreCase(sc.getCodigo()))
                                .map(SeaCarrera::getNombre)
                                .filter(ScuTestDataSeederService::hasText)
                                .findFirst()
                                .orElse("Carrera " + carCod);
                        found.add(toTargetFromCatalog(grpItems, carCod, carNom, dual));
                        foundInSea = true;
                    }
                }
            }
        }

        if (!tokens.isEmpty() && found.size() < 2) {
            for (SeaMateria m : allMats) {
                if (found.size() >= 2) break;
                if (m.getId() == null || !hasText(m.getCodigo())) continue;
                String codeKey = m.getCodigo().trim().toUpperCase();
                if (seenCodes.contains(codeKey)) continue;
                List<SeaGrupo> grps = gruposByMatId.getOrDefault(m.getId(), Collections.emptyList());
                List<SeaGrupo> matching = grps.stream()
                        .filter(g -> matchesTeacherTokens(g.getDocenteNombre(), g.getDocenteCi(), tokens))
                        .toList();
                if (!matching.isEmpty()) {
                    boolean hasTeo = grps.stream().anyMatch(g -> !isPractice(g.getTipoClase(), g.getCodigoGrupo()));
                    boolean hasPra = grps.stream().anyMatch(g -> isPractice(g.getTipoClase(), g.getCodigoGrupo()));
                    found.add(toTarget(m, seaCarById.get(m.getCarreraId()), matching, hasTeo && hasPra));
                    seenCodes.add(codeKey);
                    foundInSea = true;
                }
            }
        }

        if (found.isEmpty()) {
            String displayName = toTitleCase(docenteQuery);
            String fallbackCi = tokens.isEmpty() ? "DOC-HAROLD-ROJAS" : ("DOC-" + String.join("-", tokens));
            found.add(new SeedSubjectTarget(
                    "SIS-113", "PROGRAMACIÓN I", 1, "CARSIS", "Licenciatura en Ingeniería de Sistemas",
                    "CBB", "Campus Juan Pablo II", null, "TA-01", "Aula 302", "Lun/Mie 08:00-10:15",
                    fallbackCi, displayName, null, "PA-01", fallbackCi, displayName, true));
        }

        return new FeaturedTeacherSelection(found, foundInSea);
    }

    private List<SeedSubjectTarget> selectSeedTargets(
            FeaturedTeacherSelection featured,
            String gestionCod,
            List<SeaCarrera> seaCarreras,
            List<SeaMateria> allMats,
            Map<String, List<SeaGrupo>> gruposByMatId,
            Map<String, SeaCarrera> seaCarById) {

        List<SeedSubjectTarget> selected = new ArrayList<>();
        Set<String> seenCodes = new HashSet<>();
        if (featured != null && featured.targets() != null) {
            for (SeedSubjectTarget ft : featured.targets()) {
                if (seenCodes.add(ft.materiaCodigo())) {
                    selected.add(ft);
                }
            }
        }

        if (this.grupoCatalogService != null) {
            List<ScuGrupoCatalogService.GrupoDocenteCatalogItem> carsisCatalog = safeCatalogList("CARSIS", gestionCod);
            Map<String, List<ScuGrupoCatalogService.GrupoDocenteCatalogItem>> byMatCarsis = new LinkedHashMap<>();
            for (ScuGrupoCatalogService.GrupoDocenteCatalogItem item : carsisCatalog) {
                if (hasText(item.materiaCodigo())) {
                    byMatCarsis.computeIfAbsent(item.materiaCodigo().trim().toUpperCase(), k -> new ArrayList<>()).add(item);
                }
            }
            for (Map.Entry<String, List<ScuGrupoCatalogService.GrupoDocenteCatalogItem>> e : byMatCarsis.entrySet()) {
                if (selected.size() >= 3) break;
                if (seenCodes.add(e.getKey())) {
                    selected.add(toTargetFromCatalog(e.getValue(), "CARSIS", "Licenciatura en Ingeniería de Sistemas", false));
                }
            }

            List<ScuGrupoCatalogService.GrupoDocenteCatalogItem> carmedCatalog = safeCatalogList("CARMED", gestionCod);
            Map<String, List<ScuGrupoCatalogService.GrupoDocenteCatalogItem>> byMatCarmed = new LinkedHashMap<>();
            for (ScuGrupoCatalogService.GrupoDocenteCatalogItem item : carmedCatalog) {
                if (hasText(item.materiaCodigo())) {
                    byMatCarmed.computeIfAbsent(item.materiaCodigo().trim().toUpperCase(), k -> new ArrayList<>()).add(item);
                }
            }
            List<Map.Entry<String, List<ScuGrupoCatalogService.GrupoDocenteCatalogItem>>> sortedCarmed = new ArrayList<>(byMatCarmed.entrySet());
            sortedCarmed.sort((a, b) -> {
                boolean aDual = isDualCatalogGroup(a.getValue());
                boolean bDual = isDualCatalogGroup(b.getValue());
                if (aDual != bDual) return aDual ? -1 : 1;
                boolean aMulti = a.getValue().stream().anyMatch(ScuGrupoCatalogService.GrupoDocenteCatalogItem::multiDocenteMateria);
                boolean bMulti = b.getValue().stream().anyMatch(ScuGrupoCatalogService.GrupoDocenteCatalogItem::multiDocenteMateria);
                return Boolean.compare(bMulti, aMulti);
            });
            int medAdded = 0;
            for (Map.Entry<String, List<ScuGrupoCatalogService.GrupoDocenteCatalogItem>> e : sortedCarmed) {
                if (medAdded >= 2) break;
                if (seenCodes.add(e.getKey())) {
                    selected.add(toTargetFromCatalog(e.getValue(), "CARMED", "Licenciatura en Medicina", true));
                    medAdded++;
                }
            }
            if (!selected.isEmpty()) {
                return selected;
            }
        }

        // Local SeaMateria / SeaGrupo fallback (e.g. unit tests without catalog service)
        List<SeaMateria> carsisMats = new ArrayList<>();
        List<SeaMateria> carmedMultiMats = new ArrayList<>();
        List<SeaMateria> otherMats = new ArrayList<>();

        for (SeaMateria m : allMats) {
            if (m.getId() == null || !hasText(m.getCodigo())) continue;
            List<SeaGrupo> grps = gruposByMatId.getOrDefault(m.getId(), Collections.emptyList());
            if (grps.isEmpty()) continue;
            SeaCarrera sc = m.getCarreraId() != null ? seaCarById.get(m.getCarreraId()) : null;
            String carCod = sc != null && hasText(sc.getCodigo()) ? sc.getCodigo().trim().toUpperCase() : "";
            String sedeCod = resolveSedeKeyFromCampus(grps.get(0).getCampus(), sc);

            boolean hasTeo = grps.stream().anyMatch(g -> !isPractice(g.getTipoClase(), g.getCodigoGrupo()));
            boolean hasPra = grps.stream().anyMatch(g -> isPractice(g.getTipoClase(), g.getCodigoGrupo()));

            if (("CARSIS".equals(carCod) || "SIS".equals(carCod)) && "CBB".equals(sedeCod)) {
                carsisMats.add(m);
            } else if ("CARMED".equals(carCod) && "CBB".equals(sedeCod) && hasTeo && hasPra) {
                long distinctCis = grps.stream().map(SeaGrupo::getDocenteCi).filter(ScuTestDataSeederService::hasText).distinct().count();
                if (distinctCis > 1) carmedMultiMats.add(0, m);
                else carmedMultiMats.add(m);
            } else if (hasTeo) {
                otherMats.add(m);
            }
        }

        for (SeaMateria m : carsisMats) {
            if (selected.size() >= 3) break;
            if (seenCodes.add(m.getCodigo().trim().toUpperCase())) {
                selected.add(toTarget(m, seaCarById.get(m.getCarreraId()), gruposByMatId.get(m.getId()), false));
            }
        }
        int medAdded = 0;
        for (SeaMateria m : carmedMultiMats) {
            if (medAdded >= 2) break;
            if (seenCodes.add(m.getCodigo().trim().toUpperCase())) {
                selected.add(toTarget(m, seaCarById.get(m.getCarreraId()), gruposByMatId.get(m.getId()), true));
                medAdded++;
            }
        }
        int otherAdded = 0;
        for (SeaMateria m : otherMats) {
            if (otherAdded >= 2) break;
            if (seenCodes.add(m.getCodigo().trim().toUpperCase())) {
                selected.add(toTarget(m, seaCarById.get(m.getCarreraId()), gruposByMatId.get(m.getId()), false));
                otherAdded++;
            }
        }
        return selected;
    }

    private List<ScuGrupoCatalogService.GrupoDocenteCatalogItem> safeCatalogList(String carCode, String gestionCod) {
        try {
            Long cbbId = this.sedeRepository.findByCodigo("CBB").map(Sede::getId).orElse(1L);
            ScuGrupoCatalogService.ReportScope scope = this.grupoCatalogService.resolveReportScope(cbbId, carCode);
            List<ScuGrupoCatalogService.GrupoDocenteCatalogItem> list =
                    this.grupoCatalogService.loadGroupsForScope(scope, carCode, gestionCod);
            return list != null ? list : Collections.emptyList();
        } catch (Exception ex) {
            log.warn("Seeder fallback skipping catalog query for {}: {}", carCode, ex.getMessage());
            return Collections.emptyList();
        }
    }

    private static boolean isDualCatalogGroup(List<ScuGrupoCatalogService.GrupoDocenteCatalogItem> list) {
        boolean hasTeo = list.stream().anyMatch(i -> !"PRACTICA".equalsIgnoreCase(i.tipoClase()));
        boolean hasPra = list.stream().anyMatch(i -> "PRACTICA".equalsIgnoreCase(i.tipoClase()));
        return hasTeo && hasPra;
    }

    private SeedSubjectTarget toTargetFromCatalog(
            List<ScuGrupoCatalogService.GrupoDocenteCatalogItem> items,
            String fallbackCarCod, String fallbackCarNom, boolean forceDual) {
        ScuGrupoCatalogService.GrupoDocenteCatalogItem teo = items.stream()
                .filter(i -> !"PRACTICA".equalsIgnoreCase(i.tipoClase()))
                .findFirst().orElse(items.get(0));
        ScuGrupoCatalogService.GrupoDocenteCatalogItem pra = items.stream()
                .filter(i -> "PRACTICA".equalsIgnoreCase(i.tipoClase()))
                .findFirst().orElse(null);

        String carCod = hasText(teo.carreraCodigo()) ? teo.carreraCodigo().trim().toUpperCase() : fallbackCarCod;
        String campus = hasText(teo.campus()) ? teo.campus().trim() : "Campus Juan Pablo II";
        String sedeCod = resolveSedeKeyFromCampus(campus, null);
        return new SeedSubjectTarget(
                teo.materiaCodigo().trim().toUpperCase(),
                hasText(teo.materiaNombre()) ? teo.materiaNombre() : teo.materiaCodigo(),
                teo.semestre() > 0 ? teo.semestre() : 1,
                carCod,
                fallbackCarNom,
                sedeCod,
                campus,
                teo.syllabusCourseId(),
                hasText(teo.comision()) ? teo.comision() : "TA-01",
                "Aula SEA",
                hasText(teo.horario()) ? teo.horario() : "Lun/Mie 08:00-10:15",
                hasText(teo.docenteCi()) ? teo.docenteCi() : "DOC-SEED-1",
                hasText(teo.docenteNombre()) ? teo.docenteNombre() : "Docente Titular",
                pra != null ? pra.syllabusCourseId() : null,
                pra != null ? pra.comision() : (forceDual ? "PA-01" : null),
                pra != null && hasText(pra.docenteCi()) ? pra.docenteCi() : (forceDual ? "DOC-SEED-PRA" : null),
                pra != null && hasText(pra.docenteNombre()) ? pra.docenteNombre() : (forceDual ? "Docente Práctica Prueba" : null),
                forceDual
        );
    }

    private SeedSubjectTarget toTarget(SeaMateria m, SeaCarrera sc, List<SeaGrupo> grps, boolean forceDual) {
        SeaGrupo teo = grps.stream().filter(g -> !isPractice(g.getTipoClase(), g.getCodigoGrupo())).findFirst().orElse(grps.get(0));
        SeaGrupo pra = forceDual
                ? grps.stream().filter(g -> isPractice(g.getTipoClase(), g.getCodigoGrupo())).findFirst().orElse(null)
                : null;

        String carCod = sc != null && hasText(sc.getCodigo()) ? sc.getCodigo().trim().toUpperCase() : "CARSIS";
        String carNom = sc != null && hasText(sc.getNombre()) ? sc.getNombre() : "Ingeniería de Sistemas";
        String sedeCod = resolveSedeKeyFromCampus(teo.getCampus(), sc);

        return new SeedSubjectTarget(
                m.getCodigo().trim().toUpperCase(),
                m.getNombre(),
                m.getSemestre() != null ? m.getSemestre().intValue() : 1,
                carCod,
                carNom,
                sedeCod,
                hasText(teo.getCampus()) ? teo.getCampus() : "Campus Central",
                teo.getId(),
                hasText(teo.getCodigoGrupo()) ? teo.getCodigoGrupo() : "TA-01",
                hasText(teo.getAula()) ? teo.getAula() : "Aula 101",
                hasText(teo.getHorario()) ? teo.getHorario() : "Lun/Mie 08:00-10:15",
                hasText(teo.getDocenteCi()) ? teo.getDocenteCi() : "DOC-SEED-1",
                hasText(teo.getDocenteNombre()) ? teo.getDocenteNombre() : "Docente Titular",
                pra != null ? pra.getId() : null,
                pra != null ? pra.getCodigoGrupo() : null,
                pra != null ? pra.getDocenteCi() : null,
                pra != null ? pra.getDocenteNombre() : null,
                forceDual
        );
    }

    private List<SeedSubjectTarget> createFallbackLocalTargets() {
        return List.of(
                new SeedSubjectTarget("TEST-101", "Materia Prueba I (Verde)", 1, "CARSIS", "Ingeniería de Sistemas", "CBB", "Campus Juan Pablo II",
                        null, "TA-01", "Aula 201", "Lun/Mie 08:00-10:15", "TEST-DOC-1", "Docente Prueba Uno",
                        null, null, null, null, false),
                new SeedSubjectTarget("TEST-102", "Materia Prueba II (Amarillo)", 2, "CARSIS", "Ingeniería de Sistemas", "CBB", "Campus Juan Pablo II",
                        null, "TA-01", "Aula 202", "Mar/Jue 10:30-12:45", "TEST-DOC-1", "Docente Prueba Uno",
                        null, null, null, null, false),
                new SeedSubjectTarget("TEST-103", "Materia Prueba III (Rojo)", 3, "CARSIS", "Ingeniería de Sistemas", "CBB", "Campus Juan Pablo II",
                        null, "TA-01", "Aula 203", "Vie 08:00-10:15", "TEST-DOC-2", "Docente Prueba Dos",
                        null, null, null, null, false),
                new SeedSubjectTarget("TEST-201", "Materia Dual Teo/Pra (CARMED)", 4, "CARMED", "Medicina Humana", "CBB", "Campus Florida",
                        null, "TA-01", "Aula 301", "Lun 08:00-10:15", "TEST-DOC-1", "Docente Prueba Uno",
                        null, "PA-01", "TEST-DOC-2", "Docente Prueba Dos", true)
        );
    }

    private int seedCrossBranchAudits(
            String gestionCod,
            List<SeaCarrera> seaCarreras,
            Map<String, SeaMateria> seaMatById,
            Map<String, List<SeaGrupo>> gruposByMatId,
            List<SeaGrupo> allSeaGrupos) {
        int created = 0;
        Set<String> coveredSedes = new HashSet<>();
        coveredSedes.add("CBB");
        coveredSedes.add("CBA");

        if (this.grupoCatalogService != null) {
            List<Map.Entry<Sede, SeedSubjectTarget>> prefetched = new ArrayList<>();
            for (String secCode : List.of("LPZ", "EAL", "CBJ", "STC", "IVI")) {
                Optional<Sede> optSede = this.sedeRepository.findByCodigo(secCode);
                if (optSede.isEmpty()) continue;
                Sede sede = optSede.get();
                try {
                    ScuGrupoCatalogService.ReportScope scScope = this.grupoCatalogService.resolveReportScope(sede.getId(), null);
                    List<ScuGrupoCatalogService.GrupoDocenteCatalogItem> secGroups =
                            this.grupoCatalogService.loadGroupsForScope(scScope, null, gestionCod);
                    if (secGroups != null && !secGroups.isEmpty()) {
                        ScuGrupoCatalogService.GrupoDocenteCatalogItem g = secGroups.get(0);
                        SeedSubjectTarget target = toTargetFromCatalog(
                                List.of(g),
                                hasText(g.carreraCodigo()) ? g.carreraCodigo() : "CARMED",
                                "Carrera Sede " + secCode,
                                false);
                        prefetched.add(Map.entry(sede, target));
                    }
                } catch (Exception ex) {
                    log.debug("Skipping cross-branch catalog seed for {}: {}", secCode, ex.getMessage());
                }
            }
            for (Map.Entry<Sede, SeedSubjectTarget> entry : prefetched) {
                Sede sede = entry.getKey();
                SeedSubjectTarget target = entry.getValue();
                this.auditoriaInSituSeaRepository.save(buildAuditoriaSea(
                        target, sede,
                        created % 2 == 0 ? "CONFORME" : "OBSERVADO",
                        created % 2 == 0 ? "PUNTUAL" : "ATRASO_LEVE",
                        true, created % 2 == 0, true,
                        "Auditoría in situ de prueba multisede en " + (hasText(target.campus) ? target.campus : sede.getNombre()),
                        null, OffsetDateTime.now().minusDays(created + 1L)));
                created++;
            }
            if (created > 0) {
                return created;
            }
        }

        Map<String, SeaCarrera> byId = new HashMap<>();
        for (SeaCarrera sc : seaCarreras) {
            if (sc.getId() != null) byId.put(sc.getId(), sc);
        }

        for (SeaGrupo g : allSeaGrupos) {
            SeaMateria mat = g.getMateriaId() != null ? seaMatById.get(g.getMateriaId()) : null;
            if (mat == null) continue;
            SeaCarrera sc = mat.getCarreraId() != null ? byId.get(mat.getCarreraId()) : null;
            String sCode = resolveSedeKeyFromCampus(g.getCampus(), sc);
            if (!hasText(sCode) || coveredSedes.contains(sCode)) continue;

            Sede sede = resolveSedeByCode(sCode);
            SeedSubjectTarget target = toTarget(mat, sc, List.of(g), false);
            this.auditoriaInSituSeaRepository.save(buildAuditoriaSea(
                    target, sede,
                    created % 2 == 0 ? "CONFORME" : "OBSERVADO",
                    created % 2 == 0 ? "PUNTUAL" : "ATRASO_LEVE",
                    true, created % 2 == 0, true,
                    "Auditoría in situ de prueba multisede en " + (hasText(g.getCampus()) ? g.getCampus() : sede.getNombre()),
                    null, OffsetDateTime.now().minusDays(created + 1L)));
            coveredSedes.add(sCode);
            created++;
            if (created >= 4) break;
        }
        return created;
    }

    private static String resolveSedeKeyFromCampus(String campusName, SeaCarrera sc) {
        if (sc != null && hasText(sc.getSedeCodigo())) {
            return normalizeSedeKey(sc.getSedeCodigo());
        }
        if (!hasText(campusName)) return "CBB";
        String up = campusName.trim().toUpperCase();
        if (up.contains("MIRAFLORES") || up.contains("LA PAZ")) return "LPZ";
        if (up.contains("CANDELARIA") || up.contains("CLINICA") || up.contains("PARA") || up.contains("VILLA ADELA") || up.contains("EL ALTO")) return "EAL";
        if (up.contains("AMISTAD") || up.contains("COBIJA")) return "CBJ";
        if (up.contains("CACHUELA") || up.contains("MAMORE") || up.contains("GUAYARAMER")) return "GUA";
        if (up.contains("MAYO") || up.contains("IVIRGARZAMA")) return "IVI";
        if (up.contains("PANTANAL") || up.contains("TUYUYU") || up.contains("QUIJARRO")) return "PTO";
        if (up.contains("PROGRESO") || up.contains("SANTA CRUZ")) return "STC";
        if (up.contains("CARANAVI")) return "CVI";
        return "CBB";
    }

    private ProgramaAnalitico buildProgramaAnalitico(AsignacionDocente asigDoc, SeedSubjectTarget t, EstadoPlanificacion estado) {
        ProgramaAnalitico prog = new ProgramaAnalitico();
        prog.setAsignacion(asigDoc);
        prog.setEstado(estado);
        prog.setCaracterizacion("Asignatura curricular de formación profesional en " + t.carreraNombre + ".");
        prog.setMacroCompetencia("Aplica fundamentos teóricos y metodológicos en " + t.materiaNombre + " con rigor académico.");
        prog.setSistemaEvaluacion("Evaluación continua diagnóstica, formativa y sumativa por hitos institucionales.");
        prog.setSeedTag(SEED_TAG);

        for (int uIdx = 1; uIdx <= 4; uIdx++) {
            UnidadAprendizaje u = new UnidadAprendizaje();
            u.setNumeroUnidad(uIdx);
            u.setTitulo("Unidad " + uIdx + ": Fundamentos y Aplicación de " + t.materiaNombre);
            u.setSaberesConceptuales("Bases conceptuales y marco teórico aplicado (Unidad " + uIdx + ").");
            u.setSaberesProcedimentales("Resolución guiada de casos y prácticas aplicadas (Unidad " + uIdx + ").");
            u.setSaberesActitudinales("Responsabilidad ética, puntualidad y trabajo colaborativo.");
            u.setCriteriosDesempeno("Demuestra dominio conceptual y aplicación práctica verificable.");
            u.setHorasAcademicas(20);
            prog.addUnidad(u);
        }

        Bibliografia b = new Bibliografia();
        b.setTipo("BASICA");
        b.setAutor("UNITEPC");
        b.setAnio(2026);
        b.setTitulo("Texto Guía Oficial de " + t.materiaNombre);
        b.setCitaApa("UNITEPC (2026). Texto Guía Oficial de " + t.materiaNombre + ". Cochabamba: Editorial Académica.");
        prog.addBibliografia(b);

        Bibliografia bc = new Bibliografia();
        bc.setTipo("COMPLEMENTARIA");
        bc.setAutor("Pressman, R. & Sommerville, I.");
        bc.setAnio(2025);
        bc.setTitulo("Compendio Metodológico Aplicado a " + t.materiaNombre);
        bc.setCitaApa("Pressman, R. & Sommerville, I. (2025). Compendio Metodológico Aplicado a " + t.materiaNombre + ". McGraw-Hill Education.");
        prog.addBibliografia(bc);
        return prog;
    }

    private Pac buildPac(
            AsignacionDocente asig, SeedSubjectTarget t, String pacType,
            String docCi, String docNombre, EstadoPlanificacion estado, int totalSemanas) {
        Pac p = new Pac();
        p.setAsignacion(asig);
        p.setPacType(pacType);
        p.setMateriaCodigo(t.materiaCodigo);
        p.setDocenteCi(docCi);
        p.setCarreraCodigo(t.carreraCodigo);
        p.setEstado(estado);
        p.setSeedTag(SEED_TAG);

        Map<String, Object> sec = new LinkedHashMap<>();
        sec.put("carrera", t.carreraNombre);
        sec.put("asignatura", t.materiaNombre);
        sec.put("codigo", t.materiaCodigo);
        sec.put("docente", docNombre);
        sec.put("semestre", t.semestre + "º");
        sec.put("justificacion", "Esta asignatura fortalece las capacidades analíticas y prácticas en " + t.materiaNombre + ".");
        sec.put("propositoGeneral", "Formar competencias profesionales integrales mediante proyectos y sesiones aplicadas.");
        sec.put("competenciaGlobal", "Diseña, implementa y valida soluciones técnicas de calidad en " + t.materiaNombre + ".");
        sec.put("unidadCompetencia", "Aplica metodologías, estándares e instrumentos de verificación académica.");
        sec.put("metodologiaAula", "Aprendizaje Basado en Problemas (ABP), estudio de casos y talleres guiados.");
        sec.put("sistemaEvaluacion", "Evaluación diagnóstica, formativa continua y sumativa en tres hitos.");
        sec.put("normativaCurso", "Asistencia mínima del 80%, entrega puntual de evidencias y ética académica.");
        if ("PRACTICO".equals(pacType)) {
            sec.put("pracEscenario", "Ambiente Práctico / Taller Académico de " + t.materiaNombre);
            sec.put("pracBioseguridad", "Uso responsable de equipamiento, respaldo de versiones y protocolo de sala.");
            sec.put("pracEquipamiento", "Estaciones de trabajo, red local, proyector e instrumental académico.");
            sec.put("pracFase1Prep", "Revisión de guía previa, objetivos y requisitos técnicos de ingreso.");
            sec.put("pracFase2Guiada", "Demostración modelada del procedimiento por el docente titular.");
            sec.put("pracFase3Autonoma", "Desarrollo autónomo de la práctica por equipos con acompañamiento.");
            sec.put("pracFase4Cierre", "Verificación de productos mediante lista de cotejo y retroalimentación.");
            sec.put("pracEvalCriterios", "Calidad técnica del producto, precisión metodológica y trabajo colaborativo.");
            sec.put("pracEvalInstrumentos", "Lista de cotejo procedimental, rúbrica analítica y guía de observación.");
        }
        p.setSeccionesIdentificacion(sec);
        p.setEstrategiasMetodologicas(List.of("Aprendizaje Basado en Problemas (ABP)", "Prácticas guiadas con rúbrica"));
        p.setRecursosDidacticos(List.of("Pizarra acrílica", "Proyector multimedia", "Guía de práctica"));
        p.setNormasCurso(List.of("Asistencia mínima institucional vigente", "Puntualidad y ética académica"));

        LocalDate baseDate = LocalDate.now().minusWeeks(12);
        for (int sem = 1; sem <= totalSemanas; sem++) {
            SesionMatriz7 sm = new SesionMatriz7();
            sm.setSemana(sem);
            sm.setNroSesion(sem);
            sm.setFechaProgramada(baseDate.plusWeeks(sem - 1L));
            sm.setTipoSesion("PRACTICO".equals(pacType) ? TipoSesion.PRACTICA : TipoSesion.TEORICA);
            sm.setUnidadTematica("Unidad " + ((sem - 1) / 5 + 1) + ": " + t.materiaNombre + " (" + pacType + ")");
            sm.setContenidoEspecifico("Contenido planificado semana " + sem + " [" + pacType + "] - " + t.materiaNombre);
            sm.setSaberConceptual("Dominio conceptual de la semana " + sem);
            sm.setSaberProcedimental("Ejecución práctica / resolución de casos semana " + sem);
            sm.setSaberActitudinal("Participación activa y responsabilidad en aula");
            sm.setCriterioDesempeno("Cumple el desempeño esperado en semana " + sem);
            sm.setEvidenciaAprendizaje("Producto formativo semana " + sem);
            sm.setInstrumentoEvaluacion("PRACTICO".equals(pacType) ? InstrumentoEvaluacion.LISTA_COTEJO : InstrumentoEvaluacion.RUBRICA);
            sm.setHitoEvaluativo(sem == 7 ? HitoEvaluativo.PRIMER_PARCIAL
                    : (sem == 14 ? HitoEvaluativo.SEGUNDO_PARCIAL
                    : (sem == 20 ? HitoEvaluativo.EXAMEN_FINAL : HitoEvaluativo.REGULAR)));
            p.addSesion(sm);
        }
        return p;
    }

    private PlanDeClase buildPlanDeClase(SesionMatriz7 sesion, String planType, EstadoPlanificacion estado) {
        PlanDeClase pc = new PlanDeClase();
        pc.setSesion(sesion);
        pc.setPlanType(planType);
        pc.setEstado(estado);
        pc.setDuracionTotalMin(90);
        pc.setObjetivoSesion("Lograr el dominio de " + sesion.getContenidoEspecifico());
        pc.setRecursosDidacticos(List.of("Pizarra", "Presentación didáctica", "Instrumento evaluativo"));
        pc.setSeedTag(SEED_TAG);

        MomentoPedagogico m1 = new MomentoPedagogico();
        m1.setTipoMomento(TipoMomentoPedagogico.INICIO);
        m1.setDuracionMin(20);
        m1.setActividadesDocente("Encuadre de sesión y recuperación de saberes previos.");
        m1.setActividadesEstudiante("Responde preguntas diagnósticas iniciales.");
        m1.setIndicadorEvaluacion("Identifica conceptos previos vinculados al tema.");
        pc.addMomento(m1);

        MomentoPedagogico m2 = new MomentoPedagogico();
        m2.setTipoMomento(TipoMomentoPedagogico.DESARROLLO);
        m2.setDuracionMin(50);
        m2.setActividadesDocente("Explicación estructurada y modelado práctico en " + planType + ".");
        m2.setActividadesEstudiante("Resuelve actividades guiadas y colaborativas.");
        m2.setIndicadorEvaluacion("Aplica correctamente los procedimientos de la sesión.");
        pc.addMomento(m2);

        MomentoPedagogico m3 = new MomentoPedagogico();
        m3.setTipoMomento(TipoMomentoPedagogico.CIERRE);
        m3.setDuracionMin(20);
        m3.setActividadesDocente("Síntesis integradora y aplicación de " + sesion.getInstrumentoEvaluacion().name() + ".");
        m3.setActividadesEstudiante("Socializa conclusiones y entrega evidencia.");
        m3.setIndicadorEvaluacion("Demuestra logro del criterio de desempeño.");
        pc.addMomento(m3);
        return pc;
    }

    private SeguimientoClase buildSeguimiento(
            SesionMatriz7 sm, String materiaCodigo, String carreraCodigo, String docCi,
            LocalDate fecha, TipoSesion tipo, String comision, EstadoCumplimientoTema estado) {
        SeguimientoClase s = new SeguimientoClase();
        s.setSesionMatriz7(sm);
        s.setMateriaCodigo(trunc(materiaCodigo, 30));
        s.setCarreraCodigo(trunc(hasText(carreraCodigo) ? carreraCodigo : "CARSIS", 30));
        s.setDocenteCi(trunc(hasText(docCi) ? docCi : "DOC-SEED", 30));
        s.setFechaEjecucion(fecha);
        s.setTipoClase(tipo);
        s.setComision(trunc(hasText(comision) ? comision : "TA-01", 20));
        s.setTemaOficial(trunc(sm.getContenidoEspecifico(), 500));
        s.setTemaEjecutado(trunc(estado == EstadoCumplimientoTema.NO_CUMPLIDO
                ? "Sesión reprogramada por contingencia académica"
                : sm.getContenidoEspecifico(), 500));
        s.setRecursosPlanificados(List.of("Pizarra", "Guía didáctica", "Instrumento evaluativo"));
        s.setRecursosUtilizados(estado == EstadoCumplimientoTema.NO_CUMPLIDO
                ? List.of()
                : List.of("Pizarra", "Guía didáctica"));
        boolean full = estado == EstadoCumplimientoTema.TOTALMENTE_CUMPLIDO;
        boolean none = estado == EstadoCumplimientoTema.NO_CUMPLIDO;
        s.setMomentoInicioCumplido(!none);
        s.setMomentoDesarrolloCumplido(!none);
        s.setMomentoCierreCumplido(full);
        s.setSecuenciaIntroduccion(!none);
        s.setSecuenciaResultados(!none);
        s.setSecuenciaContenidos(!none);
        s.setSecuenciaCuerpo(!none);
        s.setSecuenciaCierre(full);
        s.setSaberesCumplidos(!none);
        s.setInstrumentosCumplidos(full);
        int nro = (sm != null && sm.getNroSesion() != null) ? sm.getNroSesion() : 1;
        s.setInteraccionSocial(!none && (nro % 4 == 0));
        s.setInternacionalizacion(!none && (nro % 5 == 0));
        s.setInvestigacion(!none && (nro % 3 == 0));
        s.setEstadoCumplimiento(estado);
        s.setCumplimientoScore(estado.getScore());
        s.setMotivoDificultad(full ? null : (none ? "Inasistencia o suspensión de jornada" : "Tiempo insuficiente para el cierre evaluativo"));
        s.setObservacionesDocente(full ? "Sesión ejecutada conforme a planificación." : "Se requiere refuerzo en próxima sesión.");
        s.setSeedTag(SEED_TAG);
        return s;
    }

    private AsistenciaSesion buildAttendanceSession(
            String matCod, String matNom, String gestionCod, LocalDate fecha,
            String tipoClase, String comision, String docCi, String docNombre,
            String carCod, String carNom, Long m7Id, int sesionIdx, List<SeedStudent> cohort) {
        AsistenciaSesion ses = new AsistenciaSesion();
        ses.setMateriaCodigo(trunc(matCod, 30));
        ses.setMateriaNombre(trunc(hasText(matNom) ? matNom : matCod, 250));
        ses.setGestionCodigo(trunc(gestionCod, 20));
        ses.setFecha(fecha);
        ses.setTipoClase(trunc(tipoClase, 20));
        ses.setComision(trunc(hasText(comision) ? comision : "TA-01", 20));
        ses.setDocenteCi(trunc(hasText(docCi) ? docCi : "DOC-SEED", 30));
        ses.setDocenteNombre(trunc(hasText(docNombre) ? docNombre : "Docente Titular", 200));
        ses.setCarreraCodigo(trunc(hasText(carCod) ? carCod : "CARSIS", 30));
        ses.setSesionMatriz7Id(m7Id);
        ses.setTema(trunc("Sesión " + (sesionIdx + 1) + " • " + matNom + " (" + tipoClase + ")", 500));
        ses.setRegistradoPor(trunc(hasText(docCi) ? docCi : "seeder", 100));
        ses.setObservaciones("Registro de prueba generado por seeder BD.");
        ses.setSeedTag(SEED_TAG);

        for (int i = 0; i < cohort.size(); i++) {
            SeedStudent st = cohort.get(i);
            AsistenciaEstudiante est = new AsistenciaEstudiante();
            est.setEstudianteCodigo(st.codigo);
            est.setEstudianteNombre(st.nombre);
            est.setCarreraCodigo(trunc(hasText(carCod) ? carCod : "CARSIS", 30));
            est.setCarreraNombre(trunc(hasText(carNom) ? carNom : "Carrera", 250));
            EstadoAsistencia mark;
            if (i == 1) {
                mark = EstadoAsistencia.FALTA; // EST-SEED-002 always absent -> 100% triggers critical consecutive alert!
            } else if (i == 2) {
                mark = (sesionIdx % 4 == 3) ? EstadoAsistencia.FALTA : EstadoAsistencia.ATRASO; // EST-SEED-003 recurrent tardiness -> triggers preventive alert!
            } else if (i == 3 && sesionIdx % 2 == 0) {
                mark = EstadoAsistencia.LICENCIA;
            } else {
                mark = EstadoAsistencia.PRESENTE;
            }
            est.setEstado(mark);
            ses.addEstudiante(est);
        }
        return ses;
    }

    private SeguimientoAccionCarrera buildAccionCarrera(
            SeedSubjectTarget t, Long sedeId, String gestionCod, String tipoAccion, String severidad,
            String motivo, String detalle, boolean escalado, String estado) {
        SeguimientoAccionCarrera a = new SeguimientoAccionCarrera();
        a.setCarreraCodigo(trunc(t.carreraCodigo, 30));
        a.setMateriaCodigo(trunc(t.materiaCodigo, 30));
        a.setMateriaNombre(trunc(t.materiaNombre, 200));
        a.setDocenteCi(trunc(t.teoricoCi, 30));
        a.setDocenteNombre(trunc(t.teoricoNombre, 200));
        a.setSedeId(sedeId);
        a.setGestionCodigo(trunc(gestionCod, 20));
        a.setTipoAccion(trunc(tipoAccion, 60));
        a.setSeveridad(trunc(severidad, 30));
        a.setMotivoResumen(trunc(motivo, 250));
        a.setDetalle(detalle);
        a.setEscaladoDirAcademica(escalado);
        a.setEstado(trunc(estado, 30));
        a.setFechaCompromiso(LocalDate.now().plusDays(7));
        a.setRegistradoPorUsername("seeder");
        a.setRegistradoPorNombre("Seeder Pruebas SISA");
        a.setRegistradoPorRol("ROLE_ADMIN");
        a.setSeedTag(SEED_TAG);
        return a;
    }

    private SeguimientoAccionEstudiante buildAccionEstudiantil(
            SeedSubjectTarget t, String gestionCod, SeedStudent st,
            String tipoAlerta, String tipoAccion, String detalle, String estado) {
        SeguimientoAccionEstudiante a = new SeguimientoAccionEstudiante();
        a.setMateriaCodigo(trunc(t.materiaCodigo, 30));
        a.setMateriaNombre(trunc(t.materiaNombre, 200));
        a.setCarreraCodigo(trunc(t.carreraCodigo, 30));
        a.setGestionCodigo(trunc(gestionCod, 20));
        a.setEstudianteCodigo(st.codigo);
        a.setEstudianteNombre(st.nombre);
        a.setTipoAlerta(trunc(tipoAlerta, 30));
        a.setTipoAccion(trunc(tipoAccion, 60));
        a.setDetalle(detalle);
        a.setEstado(trunc(estado, 30));
        a.setRegistradoPorUsername("seeder");
        a.setRegistradoPorNombre("Seeder Pruebas SISA");
        a.setRegistradoPorRol("ROLE_ADMIN");
        a.setSeedTag(SEED_TAG);
        return a;
    }

    private AuditoriaInSituSea buildAuditoriaSea(
            SeedSubjectTarget t, Sede sede, String resultado, String puntualidad,
            boolean saberes, boolean secuencia, boolean instrumentos, String hallazgos,
            Long accionCarreraId, OffsetDateTime fechaHora) {
        AuditoriaInSituSea a = new AuditoriaInSituSea();
        a.setSedeId(sede.getId());
        a.setSedeCodigo(trunc(sede.getCodigo(), 20));
        a.setCampus(trunc(hasText(t.campus) ? t.campus : "Campus " + sede.getCodigo(), 100));
        a.setAula(trunc(hasText(t.teoricoAula) ? t.teoricoAula : "Aula SEA", 80));
        a.setSeaGrupoId(trunc(t.teoricoGrupoId, 64));
        a.setCodigoGrupo(trunc(hasText(t.teoricoGrupo) ? t.teoricoGrupo : "TA-01", 30));
        a.setTipoClase("TEORICA");
        a.setCarreraCodigo(trunc(t.carreraCodigo, 30));
        a.setMateriaCodigo(trunc(t.materiaCodigo, 40));
        a.setMateriaNombre(trunc(hasText(t.materiaNombre) ? t.materiaNombre : t.materiaCodigo, 200));
        a.setDocenteCi(trunc(hasText(t.teoricoCi) ? t.teoricoCi : "DOC-SEED", 30));
        a.setDocenteNombre(trunc(hasText(t.teoricoNombre) ? t.teoricoNombre : "Docente SEA", 200));
        a.setHorarioClase(trunc(hasText(t.teoricoHorario) ? t.teoricoHorario : "08:00-10:15", 80));
        a.setAccionCarreraId(accionCarreraId);
        a.setAuditorUsername("seeder");
        a.setAuditorNombre("Auditoría Prueba SISA");
        a.setFechaHoraAuditoria(fechaHora);
        a.setDocentePresente(!"AUSENTE".equals(puntualidad));
        a.setPuntualidad(trunc(puntualidad, 30));
        a.setCumpleSaberes(saberes);
        a.setCumpleSecuencia(secuencia);
        a.setCumpleInstrumentos(instrumentos);
        a.setConcordanciaTema(saberes ? "CONFORME" : "DESFASE_PARCIAL");
        a.setMomentoObservado("DESARROLLO");
        a.setRecursosVerificados(List.of("Pizarra acrílica", "Proyector multimedia"));
        a.setEstudiantesPresentes(24);
        a.setEstudiantesInscritos(28);
        a.setResultado(trunc(resultado, 30));
        a.setHallazgos(hallazgos);
        a.setHashFirmaDigital(sha256(sede.getCodigo() + "|" + t.materiaCodigo + "|" + fechaHora + "|" + SEED_TAG));
        a.setSeedTag(SEED_TAG);
        return a;
    }

    private static String trunc(String s, int maxLen) {
        if (s == null) return null;
        return s.length() <= maxLen ? s : s.substring(0, maxLen);
    }

    private List<SeedStudent> buildStudentCohort() {
        return List.of(
                new SeedStudent("EST-SEED-001", "Condori Mamani Lucía Fernanda"),
                new SeedStudent("EST-SEED-002", "Quispe Torrico Diego Alejandro"),
                new SeedStudent("EST-SEED-003", "Rojas Flores Valeria Alejandra"),
                new SeedStudent("EST-SEED-004", "Vargas Morales Andrés Mauricio"),
                new SeedStudent("EST-SEED-005", "Alarcón Paredes Sofía Belén"),
                new SeedStudent("EST-SEED-006", "Gutiérrez Arce Gabriel Eduardo"),
                new SeedStudent("EST-SEED-007", "Mendoza Silva Camila Andrea"),
                new SeedStudent("EST-SEED-008", "Salinas Romero Mateo Nicolás")
        );
    }

    private Gestion resolveOrCreateActiveGestion() {
        return this.gestionRepository.findByEstado(EstadoGestion.EN_CURSO).stream().findFirst()
                .or(() -> this.gestionRepository.findByCodigo("2-2026"))
                .orElseGet(() -> {
                    Gestion g = new Gestion();
                    g.setCodigo("2-2026");
                    g.setFechaInicio(LocalDate.of(2026, 8, 3));
                    g.setFechaFin(LocalDate.of(2026, 12, 18));
                    g.setEstado(EstadoGestion.EN_CURSO);
                    return this.gestionRepository.save(g);
                });
    }

    private Usuario resolveOrFallbackDocente(String ci, String nombre) {
        if (hasText(ci)) {
            Optional<Usuario> found = this.usuarioRepository.findByCi(ci.trim())
                    .or(() -> this.usuarioRepository.findByUsername(ci.trim()));
            if (found.isPresent()) return found.get();
        }
        return this.usuarioRepository.findAll().stream()
                .filter(u -> u.hasRole(RolUsuario.ROLE_DOCENTE))
                .findFirst()
                .orElseGet(() -> this.usuarioRepository.findAll().stream().findFirst().orElseThrow());
    }

    private Sede resolveSedeByCode(String rawCode) {
        String key = normalizeSedeKey(rawCode);
        return this.sedeRepository.findByCodigo(key)
                .or(() -> this.sedeRepository.findByCodigo("CBB"))
                .orElseGet(() -> this.sedeRepository.findAll().stream().findFirst().orElseThrow());
    }

    private Campus resolveOrCreateCampus(Sede sede, String campusName) {
        List<Campus> existing = this.campusRepository.findBySedeId(sede.getId());
        if (!existing.isEmpty()) return existing.get(0);
        Campus c = new Campus();
        c.setSede(sede);
        c.setNombre(hasText(campusName) ? campusName : "Campus " + sede.getCodigo());
        c.setDireccion("UNITEPC");
        c.setActivo(true);
        return this.campusRepository.save(c);
    }

    private Carrera resolveOrCreateCarrera(String code, String name) {
        String cleanCode = code.trim().toUpperCase();
        Optional<Carrera> opt = this.carreraRepository.findByCodigo(cleanCode);
        if (opt.isPresent()) return opt.get();
        for (String alias : ScuAccionCarreraService.resolveCarreraCodes(cleanCode)) {
            opt = this.carreraRepository.findByCodigo(alias);
            if (opt.isPresent()) return opt.get();
        }
        Carrera c = new Carrera(cleanCode, hasText(name) ? name : "Carrera " + cleanCode, "Facultad UNITEPC");
        return this.carreraRepository.save(c);
    }

    private Asignatura resolveOrCreateAsignatura(Carrera carrera, String codigo, String nombre, int semestre) {
        Optional<Asignatura> existing = this.asignaturaRepository.findByCodigo(codigo);
        if (existing.isPresent()) return existing.get();
        Asignatura a = new Asignatura();
        a.setCarrera(carrera);
        a.setCodigo(codigo.length() > 20 ? codigo.substring(0, 20) : codigo);
        a.setNombre(nombre.length() > 150 ? nombre.substring(0, 150) : nombre);
        a.setSemestre(Math.max(1, Math.min(10, semestre)));
        a.setTipoPeriodo(TipoPeriodo.SEMESTRAL);
        a.setCreditos(4);
        a.setHorasTeoricas(4);
        a.setHorasPracticas(2);
        a.setActivo(true);
        return this.asignaturaRepository.save(a);
    }

    private long countBySeedTag(String table) {
        if (this.entityManager == null) return 0L;
        Object res = this.entityManager.createNativeQuery(
                "SELECT COUNT(*) FROM " + table + " WHERE seed_tag = :tag")
                .setParameter("tag", SEED_TAG)
                .getSingleResult();
        return res instanceof Number ? ((Number) res).longValue() : 0L;
    }

    private int deleteBySeedTag(String table) {
        if (this.entityManager == null) return 0;
        return this.entityManager.createNativeQuery(
                "DELETE FROM " + table + " WHERE seed_tag = :tag")
                .setParameter("tag", SEED_TAG)
                .executeUpdate();
    }

    private static boolean isPractice(String tipoClase, String codigoGrupo) {
        String upTipo = tipoClase != null ? tipoClase.trim().toUpperCase() : "";
        String upGrupo = codigoGrupo != null ? codigoGrupo.trim().toUpperCase() : "";
        return upTipo.startsWith("P") || upTipo.contains("LAB") || upTipo.contains("TALL")
                || upGrupo.startsWith("P") || upGrupo.startsWith("LAB");
    }

    private static String normalizeSedeKey(String code) {
        if (code == null) return "CBB";
        String up = code.trim().toUpperCase();
        if ("CBA".equals(up) || "CBBA".equals(up)) return "CBB";
        if ("SCZ".equals(up)) return "STC";
        return up;
    }

    private static String sha256(String input) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return "0".repeat(64);
        }
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    private static List<String> tokenizeQuery(String q) {
        if (!hasText(q)) return List.of();
        String norm = normalizeSearch(q);
        List<String> out = new ArrayList<>();
        for (String tok : norm.split("\\s+")) {
            if (!tok.isBlank()) out.add(tok);
        }
        return out;
    }

    private static boolean matchesTeacherTokens(String nombre, String ci, List<String> tokens) {
        if (tokens.isEmpty()) return false;
        String normCi = normalizeSearch(ci);
        if (tokens.size() == 1 && !normCi.isEmpty() && normCi.equals(tokens.get(0))) {
            return true;
        }
        String normName = normalizeSearch(nombre);
        if (normName.isEmpty()) return false;
        for (String tok : tokens) {
            if (!normName.contains(tok)) return false;
        }
        return true;
    }

    private static String normalizeSearch(String s) {
        if (s == null) return "";
        String nfd = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD);
        return nfd.replaceAll("\\p{M}", "").toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9\\s]", " ").trim();
    }

    private static String toTitleCase(String s) {
        if (!hasText(s)) return "Harold Rojas";
        String[] parts = s.trim().toLowerCase(Locale.ROOT).split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.toString();
    }

    private record FeaturedTeacherSelection(List<SeedSubjectTarget> targets, boolean foundInSea) {}

    private record SeedStudent(String codigo, String nombre) {}

    private record SeedSubjectTarget(
            String materiaCodigo,
            String materiaNombre,
            int semestre,
            String carreraCodigo,
            String carreraNombre,
            String sedeCodigo,
            String campus,
            String teoricoGrupoId,
            String teoricoGrupo,
            String teoricoAula,
            String teoricoHorario,
            String teoricoCi,
            String teoricoNombre,
            String practicoGrupoId,
            String practicoGrupo,
            String practicoCi,
            String practicoNombre,
            boolean dualMode) {}
}
