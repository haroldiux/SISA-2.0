package bo.edu.unitepc.sisa.service;

import bo.edu.unitepc.sisa.api.dto.AsistenciaEstudianteDto;
import bo.edu.unitepc.sisa.api.dto.AsistenciaSesionDto;
import bo.edu.unitepc.sisa.api.dto.ParametroConfiguracionDto;
import bo.edu.unitepc.sisa.domain.enums.EstadoAsistencia;
import bo.edu.unitepc.sisa.domain.enums.TipoSesion;
import bo.edu.unitepc.sisa.domain.model.*;
import bo.edu.unitepc.sisa.domain.repository.*;
import bo.edu.unitepc.sisa.service.ScuGrupoCatalogService.GrupoDocenteCatalogItem;
import bo.edu.unitepc.sisa.service.ScuGrupoCatalogService.ReportScope;
import bo.edu.unitepc.sisa.service.command.ScuSaveAsistenciaCmd;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Service powering transverse Academic Reports (within role-based scope):
 * 1. Materia Session Inspector linking attendance + follow-up to Theoretical vs Practical PAC planning.
 * 2. Transverse Student Attendance Report across all courses in scope.
 * 3. Transverse Teacher Academic Compliance Report across all assigned courses/groups in scope.
 */
@Service
public class ScuReportesService {

    private final ScuGrupoCatalogService grupoCatalogService;
    private final AsistenciaSesionRepository asistenciaSesionRepository;
    private final AsistenciaEstudianteRepository asistenciaEstudianteRepository;
    private final SeguimientoClaseRepository seguimientoClaseRepository;
    private final PacRepository pacRepository;
    private final SesionMatriz7Repository sesionMatriz7Repository;
    private final SeguimientoAccionCarreraRepository accionCarreraRepository;
    private final SeguimientoAccionEstudianteRepository accionEstudianteRepository;
    private final ParametroConfiguracionService parametroService;
    private final UsuarioRepository usuarioRepository;

    public ScuReportesService(
            ScuGrupoCatalogService grupoCatalogService,
            AsistenciaSesionRepository asistenciaSesionRepository,
            AsistenciaEstudianteRepository asistenciaEstudianteRepository,
            SeguimientoClaseRepository seguimientoClaseRepository,
            PacRepository pacRepository,
            SesionMatriz7Repository sesionMatriz7Repository,
            SeguimientoAccionCarreraRepository accionCarreraRepository,
            SeguimientoAccionEstudianteRepository accionEstudianteRepository,
            ParametroConfiguracionService parametroService,
            UsuarioRepository usuarioRepository) {
        this.grupoCatalogService = grupoCatalogService;
        this.asistenciaSesionRepository = asistenciaSesionRepository;
        this.asistenciaEstudianteRepository = asistenciaEstudianteRepository;
        this.seguimientoClaseRepository = seguimientoClaseRepository;
        this.pacRepository = pacRepository;
        this.sesionMatriz7Repository = sesionMatriz7Repository;
        this.accionCarreraRepository = accionCarreraRepository;
        this.accionEstudianteRepository = accionEstudianteRepository;
        this.parametroService = parametroService;
        this.usuarioRepository = usuarioRepository;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getAlcanceUsuario(Long requestedSedeId, String requestedCarreraCodigo) {
        ReportScope scope = this.grupoCatalogService.resolveReportScope(requestedSedeId, requestedCarreraCodigo);
        List<GrupoDocenteCatalogItem> grupos = this.grupoCatalogService.loadGroupsForScope(scope, requestedCarreraCodigo, "2-2026");

        Set<String> carrerasDisponibles = new TreeSet<>();
        for (GrupoDocenteCatalogItem g : grupos) {
            if (hasText(g.carreraCodigo()) && !"GENERAL".equalsIgnoreCase(g.carreraCodigo())) {
                carrerasDisponibles.add(g.carreraCodigo().trim().toUpperCase());
            }
        }
        if (scope.allowedCareerAliases() != null) {
            scope.allowedCareerAliases().stream()
                    .filter(c -> c.startsWith("CAR") || carrerasDisponibles.isEmpty())
                    .forEach(carrerasDisponibles::add);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("role", scope.role() != null ? scope.role().name() : null);
        out.put("alcance", scope.alcance());
        out.put("sedeLocked", scope.sedeLocked());
        out.put("careerLocked", scope.careerLocked());
        out.put("sedeId", scope.sedeId());
        out.put("sedeCodigo", scope.sedeCodigo());
        out.put("sedeNombre", scope.sedeNombre());
        out.put("carrerasDisponibles", new ArrayList<>(carrerasDisponibles));
        out.put("alcanceDescripcion", scope.alcanceDescripcion());
        return out;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getSesionesMateria(
            String materiaCodigo,
            String gestionCodigo,
            Long requestedSedeId,
            String carreraCodigo,
            String comisionFiltro,
            String tipoClaseFiltro,
            String docenteCiFiltro) {

        String cleanMat = materiaCodigo != null ? materiaCodigo.trim().toUpperCase() : "";
        String cleanGestion = hasText(gestionCodigo) ? gestionCodigo.trim() : "2-2026";
        ReportScope scope = this.grupoCatalogService.resolveReportScope(requestedSedeId, carreraCodigo);

        List<GrupoDocenteCatalogItem> scopeGroups = this.grupoCatalogService.loadGroupsForScope(scope, carreraCodigo, cleanGestion)
                .stream()
                .filter(g -> g.materiaCodigo().equalsIgnoreCase(cleanMat))
                .toList();

        List<AsistenciaSesion> asistencias = this.asistenciaSesionRepository
                .findByMateriaCodigoAndGestionCodigoWithEstudiantes(cleanMat, cleanGestion);
        List<SeguimientoClase> seguimientos = this.seguimientoClaseRepository
                .findByMateriaCodigoOrderByFechaEjecucionAsc(cleanMat);

        // Enforce career scope if subject has no matching SEA groups yet
        enforceSubjectAccess(scope, cleanMat, scopeGroups, asistencias, seguimientos);

        List<Pac> pacs = this.pacRepository.findByAsignaturaCodigoIgnoreCase(cleanMat);

        // Count distinct teachers across groups of this subject
        Set<String> docentesMat = scopeGroups.stream()
                .map(GrupoDocenteCatalogItem::docenteCi)
                .filter(ScuReportesService::hasText)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        List<Map<String, Object>> gruposResumen = new ArrayList<>();
        for (GrupoDocenteCatalogItem g : scopeGroups) {
            long asisCount = asistencias.stream().filter(a -> ScuGrupoCatalogService.matchesSessionToGroup(
                    cleanMat, a.getTipoClase(), a.getComision(), a.getDocenteCi(), g)).count();
            long segCount = seguimientos.stream().filter(s -> ScuGrupoCatalogService.matchesSessionToGroup(
                    cleanMat, s.getTipoClase() != null ? s.getTipoClase().name() : "TEORICA", s.getComision(), s.getDocenteCi(), g)).count();

            Map<String, Object> gm = new LinkedHashMap<>();
            gm.put("comision", g.comision());
            gm.put("tipoClase", g.tipoClase());
            gm.put("componenteGeneral", g.componenteGeneral());
            gm.put("docenteCi", g.docenteCi());
            gm.put("docenteNombre", g.docenteNombre());
            gm.put("campus", g.campus());
            gm.put("horario", g.horario());
            gm.put("asistenciasCount", asisCount);
            gm.put("seguimientosCount", segCount);
            gruposResumen.add(gm);
        }

        // Build unified list of executed/attended sessions filtered cleanly
        String cleanCom = hasText(comisionFiltro) && !"ALL".equalsIgnoreCase(comisionFiltro) ? comisionFiltro.trim().toUpperCase() : null;
        String cleanComp = hasText(tipoClaseFiltro) && !"ALL".equalsIgnoreCase(tipoClaseFiltro)
                ? ScuGrupoCatalogService.resolveComponente(tipoClaseFiltro, cleanCom) : null;
        String cleanDoc = hasText(docenteCiFiltro) ? docenteCiFiltro.trim() : null;

        Map<String, SessionListItemAccumulator> merged = new LinkedHashMap<>();
        for (AsistenciaSesion a : asistencias) {
            String com = hasText(a.getComision()) ? a.getComision().trim().toUpperCase() : "TA-01";
            String normTipo = ScuGrupoCatalogService.normalizeTipoClase(a.getTipoClase(), com);
            String comp = ScuGrupoCatalogService.resolveComponente(normTipo, com);
            if (cleanCom != null && !cleanCom.equalsIgnoreCase(com)) continue;
            if (cleanComp != null && !cleanComp.equalsIgnoreCase(comp)) continue;
            if (cleanDoc != null && hasText(a.getDocenteCi()) && !ScuGrupoCatalogService.ciMatches(cleanDoc, a.getDocenteCi())) continue;

            String key = a.getFecha() + "::" + comp + "::" + com;
            SessionListItemAccumulator acc = merged.computeIfAbsent(key, k -> new SessionListItemAccumulator(a.getFecha(), normTipo, comp, com));
            acc.asistencia = a;
            if (!hasText(acc.docenteCi)) acc.docenteCi = a.getDocenteCi();
            if (!hasText(acc.docenteNombre)) acc.docenteNombre = hasText(a.getDocenteNombre()) ? a.getDocenteNombre() : a.getRegistradoPor();
        }
        for (SeguimientoClase s : seguimientos) {
            String com = hasText(s.getComision()) ? s.getComision().trim().toUpperCase() : "TA-01";
            String rawTipo = s.getTipoClase() != null ? s.getTipoClase().name() : "TEORICA";
            String comp = ScuGrupoCatalogService.resolveComponente(rawTipo, com);
            if (cleanCom != null && !cleanCom.equalsIgnoreCase(com)) continue;
            if (cleanComp != null && !cleanComp.equalsIgnoreCase(comp)) continue;
            if (cleanDoc != null && hasText(s.getDocenteCi()) && !ScuGrupoCatalogService.ciMatches(cleanDoc, s.getDocenteCi())) continue;

            String key = s.getFechaEjecucion() + "::" + comp + "::" + com;
            SessionListItemAccumulator acc = merged.computeIfAbsent(key, k -> new SessionListItemAccumulator(s.getFechaEjecucion(), rawTipo, comp, com));
            acc.seguimiento = s;
            if (!hasText(acc.docenteCi)) acc.docenteCi = s.getDocenteCi();
        }

        List<Map<String, Object>> sesionesRegistradas = new ArrayList<>();
        for (SessionListItemAccumulator acc : merged.values()) {
            int presentes = 0, faltas = 0, atrasos = 0, licencias = 0;
            int totalEst = 0;
            if (acc.asistencia != null && acc.asistencia.getEstudiantes() != null) {
                totalEst = acc.asistencia.getEstudiantes().size();
                for (AsistenciaEstudiante e : acc.asistencia.getEstudiantes()) {
                    if (e.getEstado() == EstadoAsistencia.PRESENTE) presentes++;
                    else if (e.getEstado() == EstadoAsistencia.FALTA) faltas++;
                    else if (e.getEstado() == EstadoAsistencia.ATRASO) atrasos++;
                    else if (e.getEstado() == EstadoAsistencia.LICENCIA) licencias++;
                }
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("asistenciaSesionId", acc.asistencia != null ? acc.asistencia.getId() : null);
            row.put("seguimientoId", acc.seguimiento != null ? acc.seguimiento.getId() : null);
            row.put("sesionMatriz7Id", acc.seguimiento != null && acc.seguimiento.getSesionMatriz7() != null
                    ? acc.seguimiento.getSesionMatriz7().getId()
                    : (acc.asistencia != null ? acc.asistencia.getSesionMatriz7Id() : null));
            row.put("fecha", acc.fecha.toString());
            row.put("tipoClase", acc.tipoClase);
            row.put("componenteGeneral", acc.componenteGeneral);
            row.put("comision", acc.comision);
            row.put("docenteCi", acc.docenteCi);
            row.put("docenteNombre", resolveDocenteNameFallback(acc.docenteCi, acc.docenteNombre, scopeGroups));
            row.put("tema", acc.asistencia != null && hasText(acc.asistencia.getTema())
                    ? acc.asistencia.getTema()
                    : (acc.seguimiento != null ? acc.seguimiento.getTemaEjecutado() : null));
            row.put("estadoCumplimiento", acc.seguimiento != null && acc.seguimiento.getEstadoCumplimiento() != null
                    ? acc.seguimiento.getEstadoCumplimiento().name() : null);
            row.put("temaFinalizado", acc.seguimiento != null && Boolean.TRUE.equals(acc.seguimiento.getTemaFinalizado()));
            row.put("unidadFinalizada", acc.seguimiento != null ? acc.seguimiento.getUnidadFinalizada() : null);
            row.put("preguntasCompletas", acc.seguimiento != null && acc.seguimiento.tienePreguntasRegistradas());
            row.put("preguntasArchivoNombre", acc.seguimiento != null ? acc.seguimiento.getPreguntasArchivoNombre() : null);
            row.put("presentes", presentes);
            row.put("faltas", faltas);
            row.put("atrasos", atrasos);
            row.put("licencias", licencias);
            row.put("totalEstudiantes", totalEst);
            sesionesRegistradas.add(row);
        }
        sesionesRegistradas.sort((a, b) -> String.valueOf(b.get("fecha")).compareTo(String.valueOf(a.get("fecha"))));

        // Planned sessions separated explicitly into Theory vs Practice
        List<Map<String, Object>> planTeoria = extractPlannedSessions(pacs, false);
        List<Map<String, Object>> planPractica = extractPlannedSessions(pacs, true);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("materiaCodigo", cleanMat);
        result.put("materiaNombre", !scopeGroups.isEmpty() ? scopeGroups.get(0).materiaNombre()
                : (!asistencias.isEmpty() ? asistencias.get(0).getMateriaNombre() : cleanMat));
        result.put("multiDocenteMateria", docentesMat.size() > 1);
        result.put("grupos", gruposResumen);
        result.put("sesionesRegistradas", sesionesRegistradas);
        result.put("planificacionTeoricaSesiones", planTeoria);
        result.put("planificacionPracticaSesiones", planPractica);
        result.put("alcanceDescripcion", scope.alcanceDescripcion());
        return result;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getSesionDetalle(
            String materiaCodigo,
            Long asistenciaSesionId,
            Long seguimientoId,
            Long sesionMatriz7Id,
            LocalDate fechaParam,
            String tipoClaseParam,
            String comisionParam,
            String docenteCiParam,
            String gestionCodigo,
            Long requestedSedeId,
            String carreraCodigo) {

        String cleanMat = materiaCodigo != null ? materiaCodigo.trim().toUpperCase() : "";
        String cleanGestion = hasText(gestionCodigo) ? gestionCodigo.trim() : "2-2026";
        ReportScope scope = this.grupoCatalogService.resolveReportScope(requestedSedeId, carreraCodigo);

        AsistenciaSesion asistencia = (asistenciaSesionId != null)
                ? this.asistenciaSesionRepository.findByIdWithEstudiantes(asistenciaSesionId).orElse(null)
                : null;

        SeguimientoClase seguimiento = (seguimientoId != null)
                ? this.seguimientoClaseRepository.findById(seguimientoId).orElse(null)
                : null;

        LocalDate effectiveFecha = fechaParam != null ? fechaParam
                : (asistencia != null ? asistencia.getFecha()
                : (seguimiento != null ? seguimiento.getFechaEjecucion() : null));
        String effectiveComision = hasText(comisionParam) ? comisionParam.trim().toUpperCase()
                : (asistencia != null && hasText(asistencia.getComision()) ? asistencia.getComision().trim().toUpperCase()
                : (seguimiento != null && hasText(seguimiento.getComision()) ? seguimiento.getComision().trim().toUpperCase() : "TA-01"));
        String effectiveTipoRaw = hasText(tipoClaseParam) ? tipoClaseParam
                : (asistencia != null ? asistencia.getTipoClase()
                : (seguimiento != null && seguimiento.getTipoClase() != null ? seguimiento.getTipoClase().name() : "TEORICA"));
        String effectiveTipo = ScuGrupoCatalogService.normalizeTipoClase(effectiveTipoRaw, effectiveComision);
        String componente = ScuGrupoCatalogService.resolveComponente(effectiveTipo, effectiveComision);
        boolean isPractica = "PRACTICA".equals(componente);

        if (asistencia == null && effectiveFecha != null) {
            asistencia = this.asistenciaSesionRepository
                    .findByMateriaCodigoAndFechaAndTipoClaseAndComisionWithEstudiantes(
                            cleanMat, effectiveFecha, effectiveTipo, effectiveComision)
                    .orElse(null);
        }
        if (seguimiento == null && effectiveFecha != null) {
            TipoSesion segTipo = isPractica ? TipoSesion.PRACTICA : TipoSesion.TEORICA;
            seguimiento = this.seguimientoClaseRepository
                    .findByMateriaCodigoAndFechaEjecucionAndTipoClaseAndComision(
                            cleanMat, effectiveFecha, segTipo, effectiveComision)
                    .orElse(null);
        }

        // Enforce access scope cleanly
        List<GrupoDocenteCatalogItem> scopeGroups = this.grupoCatalogService.loadGroupsForScope(scope, carreraCodigo, cleanGestion)
                .stream()
                .filter(g -> g.materiaCodigo().equalsIgnoreCase(cleanMat))
                .toList();
        enforceSubjectAccess(scope, cleanMat, scopeGroups,
                asistencia != null ? List.of(asistencia) : Collections.emptyList(),
                seguimiento != null ? List.of(seguimiento) : Collections.emptyList());

        String effectiveDocCi = hasText(docenteCiParam) ? docenteCiParam.trim()
                : (asistencia != null && hasText(asistencia.getDocenteCi()) ? asistencia.getDocenteCi()
                : (seguimiento != null ? seguimiento.getDocenteCi() : null));

        // Resolve matching PAC & SesionMatriz7 strictly matching TEORICA vs PRACTICA
        Long targetMatrizId = sesionMatriz7Id != null ? sesionMatriz7Id
                : (seguimiento != null && seguimiento.getSesionMatriz7() != null ? seguimiento.getSesionMatriz7().getId()
                : (asistencia != null ? asistencia.getSesionMatriz7Id() : null));

        PacMatchResult pacMatch = resolvePlannedSessionForComponent(
                cleanMat, effectiveDocCi, isPractica, targetMatrizId, effectiveFecha);

        Map<String, Object> sesionPlanMap = pacMatch.sesion != null ? serializeMatriz7(pacMatch.sesion) : null;

        Map<String, Object> segMap = null;
        if (seguimiento != null) {
            segMap = new LinkedHashMap<>();
            segMap.put("id", seguimiento.getId());
            segMap.put("fechaEjecucion", seguimiento.getFechaEjecucion() != null ? seguimiento.getFechaEjecucion().toString() : null);
            segMap.put("tipoClase", seguimiento.getTipoClase() != null ? seguimiento.getTipoClase().name() : null);
            segMap.put("comision", seguimiento.getComision());
            segMap.put("docenteCi", seguimiento.getDocenteCi());
            segMap.put("temaOficial", seguimiento.getTemaOficial());
            segMap.put("temaEjecutado", seguimiento.getTemaEjecutado());
            segMap.put("estadoCumplimiento", seguimiento.getEstadoCumplimiento() != null ? seguimiento.getEstadoCumplimiento().name() : null);
            segMap.put("saberesCumplidos", seguimiento.getSaberesCumplidos());
            segMap.put("instrumentosCumplidos", seguimiento.getInstrumentosCumplidos());
            segMap.put("secuenciaIntroduccion", seguimiento.getSecuenciaIntroduccion());
            segMap.put("secuenciaResultados", seguimiento.getSecuenciaResultados());
            segMap.put("secuenciaContenidos", seguimiento.getSecuenciaContenidos());
            segMap.put("secuenciaCuerpo", seguimiento.getSecuenciaCuerpo());
            segMap.put("secuenciaCierre", seguimiento.getSecuenciaCierre());
            segMap.put("recursosUtilizados", seguimiento.getRecursosUtilizados());
            segMap.put("motivoDificultad", seguimiento.getMotivoDificultad());
            segMap.put("observacionesDocente", seguimiento.getObservacionesDocente());
            segMap.put("interaccionSocial", Boolean.TRUE.equals(seguimiento.getInteraccionSocial()));
            segMap.put("internacionalizacion", Boolean.TRUE.equals(seguimiento.getInternacionalizacion()));
            segMap.put("investigacion", Boolean.TRUE.equals(seguimiento.getInvestigacion()));
            segMap.put("temaFinalizado", Boolean.TRUE.equals(seguimiento.getTemaFinalizado()));
            segMap.put("unidadFinalizada", seguimiento.getUnidadFinalizada());
            segMap.put("preguntasTexto", seguimiento.getPreguntasTexto());
            segMap.put("preguntasArchivoNombre", seguimiento.getPreguntasArchivoNombre());
            segMap.put("preguntasArchivoTipo", seguimiento.getPreguntasArchivoTipo());
            segMap.put("preguntasArchivoTamano", seguimiento.getPreguntasArchivoTamano());
            segMap.put("preguntasSubidasEn", seguimiento.getPreguntasSubidasEn());
            segMap.put("preguntasCompletas", seguimiento.tienePreguntasRegistradas());
        }

        AsistenciaSesionDto asistenciaDto = asistencia != null ? ScuSaveAsistenciaCmd.mapToDto(asistencia) : null;

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("materiaCodigo", cleanMat);
        out.put("materiaNombre", !scopeGroups.isEmpty() ? scopeGroups.get(0).materiaNombre()
                : (asistencia != null ? asistencia.getMateriaNombre() : cleanMat));
        out.put("fecha", effectiveFecha != null ? effectiveFecha.toString() : null);
        out.put("comision", effectiveComision);
        out.put("tipoClase", effectiveTipo);
        out.put("componenteGeneral", componente);
        out.put("planificacionTipoAplicado", isPractica ? "PLANIFICACION_PRACTICA" : "PLANIFICACION_TEORICA");
        out.put("pacEstado", pacMatch.pac != null && pacMatch.pac.getEstado() != null ? pacMatch.pac.getEstado().name() : null);
        out.put("pacTypeEncontrado", pacMatch.pac != null ? pacMatch.pac.getPacType() : null);
        out.put("tienePlanificacion", sesionPlanMap != null);
        out.put("sesionPlanificada", sesionPlanMap);
        out.put("seguimientoClase", segMap);
        out.put("asistenciaSesion", asistenciaDto);
        return out;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> buscarEstudiantes(
            String query,
            Long requestedSedeId,
            String carreraCodigo,
            String gestionCodigo) {

        String cleanGestion = hasText(gestionCodigo) ? gestionCodigo.trim() : "2-2026";
        String cleanQ = hasText(query) ? query.trim().toLowerCase() : null;
        ReportScope scope = this.grupoCatalogService.resolveReportScope(requestedSedeId, carreraCodigo);

        Set<String> allowedMaterias = resolveAllowedMateriaCodes(scope, carreraCodigo, cleanGestion);
        List<AsistenciaSesion> sesiones = this.asistenciaSesionRepository.findAllWithEstudiantesByGestionCodigo(cleanGestion);

        Map<String, StudentSearchAcc> byStudent = new LinkedHashMap<>();
        for (AsistenciaSesion s : sesiones) {
            if (!sessionVisibleInScope(s, scope, allowedMaterias)) continue;
            if (s.getEstudiantes() == null) continue;
            for (AsistenciaEstudiante ae : s.getEstudiantes()) {
                if (cleanQ != null) {
                    String hay = (safeStr(ae.getEstudianteCodigo()) + " " + safeStr(ae.getEstudianteNombre())).toLowerCase();
                    if (!hay.contains(cleanQ)) continue;
                }
                StudentSearchAcc acc = byStudent.computeIfAbsent(
                        ae.getEstudianteCodigo().trim().toUpperCase(),
                        k -> new StudentSearchAcc(ae.getEstudianteCodigo().trim(), ae.getEstudianteNombre().trim(), ae.getCarreraCodigo()));
                acc.materias.add(s.getMateriaCodigo().trim().toUpperCase());
                acc.sesiones++;
                if (ae.getEstado() == EstadoAsistencia.PRESENTE) acc.presentes++;
                else if (ae.getEstado() == EstadoAsistencia.FALTA) acc.faltas++;
                else if (ae.getEstado() == EstadoAsistencia.ATRASO) acc.atrasos++;
                else if (ae.getEstado() == EstadoAsistencia.LICENCIA) acc.licencias++;
            }
        }

        List<Map<String, Object>> list = new ArrayList<>();
        for (StudentSearchAcc acc : byStudent.values()) {
            double pct = acc.sesiones > 0
                    ? BigDecimal.valueOf(((acc.presentes + 0.5 * acc.atrasos + acc.licencias) / acc.sesiones) * 100.0)
                            .setScale(1, RoundingMode.HALF_UP).doubleValue()
                    : 100.0;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("estudianteCodigo", acc.codigo);
            m.put("estudianteNombre", acc.nombre);
            m.put("carreraCodigo", acc.carreraCodigo);
            m.put("materiasCount", acc.materias.size());
            m.put("sesionesTotales", acc.sesiones);
            m.put("presentes", acc.presentes);
            m.put("faltas", acc.faltas);
            m.put("atrasos", acc.atrasos);
            m.put("licencias", acc.licencias);
            m.put("porcentajeGlobal", pct);
            list.add(m);
        }
        list.sort(Comparator.comparingDouble(m -> (Double) m.get("porcentajeGlobal")));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("alcance", scope.alcance());
        out.put("alcanceDescripcion", scope.alcanceDescripcion());
        out.put("total", list.size());
        out.put("estudiantes", list);
        return out;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getReporteEstudiante(
            String estudianteCodigo,
            Long requestedSedeId,
            String carreraCodigo,
            String gestionCodigo) {

        String cleanEst = estudianteCodigo != null ? estudianteCodigo.trim() : "";
        String cleanGestion = hasText(gestionCodigo) ? gestionCodigo.trim() : "2-2026";
        ReportScope scope = this.grupoCatalogService.resolveReportScope(requestedSedeId, carreraCodigo);

        Set<String> allowedMaterias = resolveAllowedMateriaCodes(scope, carreraCodigo, cleanGestion);
        List<GrupoDocenteCatalogItem> scopeGroups = this.grupoCatalogService.loadGroupsForScope(scope, carreraCodigo, cleanGestion);

        List<AsistenciaEstudiante> rawMarks = this.asistenciaEstudianteRepository
                .findByEstudianteCodigoAndGestion(cleanEst, cleanGestion);

        List<AsistenciaEstudiante> scopedMarks = rawMarks.stream()
                .filter(ae -> sessionVisibleInScope(ae.getSesion(), scope, allowedMaterias))
                .toList();

        ParametroConfiguracionDto params = this.parametroService.resolveEffectiveConfig(
                hasText(carreraCodigo) ? carreraCodigo : "CARSIS", scope.sedeCodigo());
        double umbralMin = (params != null && params.asistenciaMinimaPct() != null)
                ? params.asistenciaMinimaPct().doubleValue() : 80.0;
        int umbralFaltasConsec = (params != null && params.faltasConsecutivasAlerta() != null)
                ? params.faltasConsecutivasAlerta() : 3;

        // Group marks by (materiaCodigo + "::" + comision + "::" + componenteGeneral)
        Map<String, List<AsistenciaEstudiante>> byCourseGroup = new LinkedHashMap<>();
        for (AsistenciaEstudiante ae : scopedMarks) {
            AsistenciaSesion s = ae.getSesion();
            String com = hasText(s.getComision()) ? s.getComision().trim().toUpperCase() : "TA-01";
            String comp = ScuGrupoCatalogService.resolveComponente(s.getTipoClase(), com);
            String key = s.getMateriaCodigo().trim().toUpperCase() + "::" + com + "::" + comp;
            byCourseGroup.computeIfAbsent(key, k -> new ArrayList<>()).add(ae);
        }

        List<Map<String, Object>> materiasDetalle = new ArrayList<>();
        int gPresentes = 0, gFaltas = 0, gAtrasos = 0, gLicencias = 0, gSesiones = 0, enRiesgoCount = 0;

        for (List<AsistenciaEstudiante> marksDesc : byCourseGroup.values()) {
            // Sort chronologically ASC for trailing absence calculation
            List<AsistenciaEstudiante> marksAsc = new ArrayList<>(marksDesc);
            marksAsc.sort(Comparator.comparing(ae -> ae.getSesion().getFecha()));

            AsistenciaSesion sample = marksAsc.get(0).getSesion();
            String matCode = sample.getMateriaCodigo().trim().toUpperCase();
            String com = hasText(sample.getComision()) ? sample.getComision().trim().toUpperCase() : "TA-01";
            String comp = ScuGrupoCatalogService.resolveComponente(sample.getTipoClase(), com);

            int pres = 0, fal = 0, atr = 0, lic = 0;
            for (AsistenciaEstudiante ae : marksAsc) {
                if (ae.getEstado() == EstadoAsistencia.PRESENTE) pres++;
                else if (ae.getEstado() == EstadoAsistencia.FALTA) fal++;
                else if (ae.getEstado() == EstadoAsistencia.ATRASO) atr++;
                else if (ae.getEstado() == EstadoAsistencia.LICENCIA) lic++;
            }
            int tot = marksAsc.size();
            double pct = tot > 0
                    ? BigDecimal.valueOf(((pres + 0.5 * atr + lic) / tot) * 100.0).setScale(1, RoundingMode.HALF_UP).doubleValue()
                    : 100.0;

            int consec = 0;
            for (int i = marksAsc.size() - 1; i >= 0; i--) {
                if (marksAsc.get(i).getEstado() == EstadoAsistencia.FALTA) consec++;
                else break;
            }
            boolean enRiesgo = pct < umbralMin || consec >= umbralFaltasConsec;
            if (enRiesgo) enRiesgoCount++;

            gPresentes += pres;
            gFaltas += fal;
            gAtrasos += atr;
            gLicencias += lic;
            gSesiones += tot;

            String docNombre = resolveDocenteNameForSession(sample, scopeGroups);
            int accionesCount = this.accionEstudianteRepository != null
                    ? this.accionEstudianteRepository.findByMateriaCodigoAndGestionCodigoAndEstudianteCodigoOrderByCreadoEnDesc(
                            matCode, cleanGestion, cleanEst).size()
                    : 0;

            List<Map<String, Object>> sesionesRows = new ArrayList<>();
            for (int i = marksAsc.size() - 1; i >= 0; i--) {
                AsistenciaEstudiante ae = marksAsc.get(i);
                AsistenciaSesion ses = ae.getSesion();
                Map<String, Object> sr = new LinkedHashMap<>();
                sr.put("asistenciaSesionId", ses.getId());
                sr.put("fecha", ses.getFecha().toString());
                sr.put("comision", ses.getComision());
                sr.put("tipoClase", ses.getTipoClase());
                sr.put("tema", ses.getTema());
                sr.put("estado", ae.getEstado().name());
                sr.put("observacion", ae.getObservacion());
                sesionesRows.add(sr);
            }

            Map<String, Object> m = new LinkedHashMap<>();
            m.put("materiaCodigo", matCode);
            m.put("materiaNombre", sample.getMateriaNombre());
            m.put("carreraCodigo", hasText(sample.getCarreraCodigo()) ? sample.getCarreraCodigo() : marksAsc.get(0).getCarreraCodigo());
            m.put("comision", com);
            m.put("tipoClase", ScuGrupoCatalogService.normalizeTipoClase(sample.getTipoClase(), com));
            m.put("componenteGeneral", comp);
            m.put("docenteCi", sample.getDocenteCi());
            m.put("docenteNombre", docNombre);
            m.put("totalSesiones", tot);
            m.put("presentes", pres);
            m.put("faltas", fal);
            m.put("atrasos", atr);
            m.put("licencias", lic);
            m.put("porcentajeAsistencia", pct);
            m.put("faltasConsecutivas", consec);
            m.put("cumpleNormativa80Pct", pct >= umbralMin);
            m.put("enRiesgo", enRiesgo);
            m.put("accionesCount", accionesCount);
            m.put("sesionesDetalle", sesionesRows);
            materiasDetalle.add(m);
        }

        double pctGlobal = gSesiones > 0
                ? BigDecimal.valueOf(((gPresentes + 0.5 * gAtrasos + gLicencias) / gSesiones) * 100.0)
                        .setScale(1, RoundingMode.HALF_UP).doubleValue()
                : 0.0;

        String estNombre = !scopedMarks.isEmpty() ? scopedMarks.get(0).getEstudianteNombre()
                : (!rawMarks.isEmpty() ? rawMarks.get(0).getEstudianteNombre() : cleanEst);
        String estCarrera = !scopedMarks.isEmpty() ? scopedMarks.get(0).getCarreraCodigo()
                : (!rawMarks.isEmpty() ? rawMarks.get(0).getCarreraCodigo() : "");

        Map<String, Object> kpis = new LinkedHashMap<>();
        kpis.put("totalMateriasGrupos", materiasDetalle.size());
        kpis.put("totalSesiones", gSesiones);
        kpis.put("presentes", gPresentes);
        kpis.put("faltas", gFaltas);
        kpis.put("atrasos", gAtrasos);
        kpis.put("licencias", gLicencias);
        kpis.put("porcentajeGlobal", pctGlobal);
        kpis.put("materiasEnRiesgo", enRiesgoCount);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("estudianteCodigo", cleanEst);
        out.put("estudianteNombre", estNombre);
        out.put("carreraCodigo", estCarrera);
        out.put("gestionCodigo", cleanGestion);
        out.put("alcance", scope.alcance());
        out.put("alcanceDescripcion", scope.alcanceDescripcion());
        out.put("kpis", kpis);
        out.put("materias", materiasDetalle);
        return out;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> buscarDocentes(
            String query,
            Long requestedSedeId,
            String carreraCodigo,
            String gestionCodigo) {

        String cleanGestion = hasText(gestionCodigo) ? gestionCodigo.trim() : "2-2026";
        String cleanQ = hasText(query) ? query.trim().toLowerCase() : null;
        ReportScope scope = this.grupoCatalogService.resolveReportScope(requestedSedeId, carreraCodigo);

        List<GrupoDocenteCatalogItem> grupos = this.grupoCatalogService.loadGroupsForScope(scope, carreraCodigo, cleanGestion);
        List<AsistenciaSesion> asistencias = this.asistenciaSesionRepository.findAllWithEstudiantesByGestionCodigo(cleanGestion);
        List<SeguimientoClase> seguimientos = this.seguimientoClaseRepository.findAll();

        Map<String, TeacherSearchAcc> byTeacher = new LinkedHashMap<>();
        for (GrupoDocenteCatalogItem g : grupos) {
            String key = hasText(g.docenteCi()) ? g.docenteCi().trim().toUpperCase() : normalizeName(g.docenteNombre());
            if (!hasText(key) || "DOCENTE POR ASIGNAR".equals(key)) continue;
            if (cleanQ != null) {
                String hay = (safeStr(g.docenteCi()) + " " + safeStr(g.docenteNombre()) + " " + safeStr(g.materiaNombre()) + " " + safeStr(g.materiaCodigo())).toLowerCase();
                if (!hay.contains(cleanQ)) continue;
            }
            TeacherSearchAcc acc = byTeacher.computeIfAbsent(key, k -> new TeacherSearchAcc(g.docenteCi(), g.docenteNombre()));
            acc.carreras.add(g.carreraCodigo());
            acc.materias.add(g.materiaCodigo());
            if ("PRACTICA".equals(g.componenteGeneral())) acc.gruposPracticos++;
            else acc.gruposTeoricos++;
            acc.grupos.add(g);
        }

        // Attach real attendance & follow-up counters per teacher
        List<Map<String, Object>> list = new ArrayList<>();
        for (TeacherSearchAcc acc : byTeacher.values()) {
            long sesAsis = asistencias.stream().filter(a -> acc.grupos.stream().anyMatch(g ->
                    ScuGrupoCatalogService.matchesSessionToGroup(a.getMateriaCodigo(), a.getTipoClase(), a.getComision(), a.getDocenteCi(), g))).count();
            List<SeguimientoClase> docSegs = seguimientos.stream().filter(s -> acc.grupos.stream().anyMatch(g ->
                    ScuGrupoCatalogService.matchesSessionToGroup(
                            s.getMateriaCodigo(),
                            s.getTipoClase() != null ? s.getTipoClase().name() : "TEORICA",
                            s.getComision(),
                            s.getDocenteCi(),
                            g))).toList();

            double avgScore = docSegs.isEmpty() ? 0.0
                    : BigDecimal.valueOf(docSegs.stream()
                                    .mapToDouble(s -> s.getCumplimientoScore() != null ? s.getCumplimientoScore().doubleValue() * 100.0 : 100.0)
                                    .average().orElse(0.0))
                            .setScale(1, RoundingMode.HALF_UP).doubleValue();

            Map<String, Object> m = new LinkedHashMap<>();
            m.put("docenteCi", acc.ci);
            m.put("docenteNombre", acc.nombre);
            m.put("carreras", new ArrayList<>(acc.carreras));
            m.put("materiasCount", acc.materias.size());
            m.put("gruposTeoricosCount", acc.gruposTeoricos);
            m.put("gruposPracticosCount", acc.gruposPracticos);
            m.put("sesionesAsistenciaCount", sesAsis);
            m.put("seguimientosCount", docSegs.size());
            m.put("cumplimientoPromedioPct", avgScore);
            list.add(m);
        }
        list.sort(Comparator.comparing(m -> String.valueOf(m.get("docenteNombre"))));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("alcance", scope.alcance());
        out.put("alcanceDescripcion", scope.alcanceDescripcion());
        out.put("total", list.size());
        out.put("docentes", list);
        return out;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getReporteDocente(
            String docenteCi,
            Long requestedSedeId,
            String carreraCodigo,
            String gestionCodigo) {

        String cleanDoc = docenteCi != null ? docenteCi.trim() : "";
        String cleanGestion = hasText(gestionCodigo) ? gestionCodigo.trim() : "2-2026";
        ReportScope scope = this.grupoCatalogService.resolveReportScope(requestedSedeId, carreraCodigo);

        List<GrupoDocenteCatalogItem> allScopeGroups = this.grupoCatalogService.loadGroupsForScope(scope, carreraCodigo, cleanGestion);
        List<GrupoDocenteCatalogItem> teacherGroups = allScopeGroups.stream()
                .filter(g -> ScuGrupoCatalogService.ciMatches(cleanDoc, g.docenteCi())
                        || normalizeName(g.docenteNombre()).equals(normalizeName(cleanDoc)))
                .toList();

        List<AsistenciaSesion> docAsisAll = this.asistenciaSesionRepository
                .findByDocenteCiFlexibleAndGestionCodigoWithEstudiantes(cleanDoc, cleanGestion);
        List<SeguimientoClase> docSegAll = this.seguimientoClaseRepository
                .findByDocenteCiFlexibleOrderByFechaEjecucionDesc(cleanDoc);

        // Include any sessions/followups on authorized careers even if SEA didn't match CI directly
        Map<String, List<AsistenciaSesion>> asisByMat = this.asistenciaSesionRepository
                .findAllWithEstudiantesByGestionCodigo(cleanGestion)
                .stream()
                .filter(a -> a.getMateriaCodigo() != null)
                .collect(Collectors.groupingBy(a -> a.getMateriaCodigo().trim().toUpperCase()));

        String docNombre = !teacherGroups.isEmpty() ? teacherGroups.get(0).docenteNombre()
                : this.usuarioRepository.findByCi(cleanDoc).map(Usuario::getNombreCompleto).orElse(cleanDoc);

        List<Map<String, Object>> cargaAcademica = new ArrayList<>();
        Set<String> materiasDistintas = new LinkedHashSet<>();
        Set<String> carrerasDoc = new LinkedHashSet<>();
        int teoCount = 0, pracCount = 0, totalAsisCount = 0, totalSegCount = 0;
        double sumScore = 0.0;

        for (GrupoDocenteCatalogItem g : teacherGroups) {
            materiasDistintas.add(g.materiaCodigo());
            carrerasDoc.add(g.carreraCodigo());
            if ("PRACTICA".equals(g.componenteGeneral())) pracCount++;
            else teoCount++;

            List<AsistenciaSesion> gAsis = asisByMat.getOrDefault(g.materiaCodigo().toUpperCase(), Collections.emptyList()).stream()
                    .filter(a -> ScuGrupoCatalogService.matchesSessionToGroup(
                            g.materiaCodigo(), a.getTipoClase(), a.getComision(), a.getDocenteCi(), g))
                    .toList();
            List<SeguimientoClase> gSeg = docSegAll.stream()
                    .filter(s -> ScuGrupoCatalogService.matchesSessionToGroup(
                            s.getMateriaCodigo(),
                            s.getTipoClase() != null ? s.getTipoClase().name() : "TEORICA",
                            s.getComision(),
                            s.getDocenteCi(),
                            g))
                    .toList();

            totalAsisCount += gAsis.size();
            totalSegCount += gSeg.size();

            double gPctAsis = computeGroupAttendancePct(gAsis);
            double gPctSeg = gSeg.isEmpty() ? 0.0
                    : BigDecimal.valueOf(gSeg.stream()
                                    .mapToDouble(s -> s.getCumplimientoScore() != null ? s.getCumplimientoScore().doubleValue() * 100.0 : 100.0)
                                    .average().orElse(0.0))
                            .setScale(1, RoundingMode.HALF_UP).doubleValue();
            if (!gSeg.isEmpty()) sumScore += gSeg.stream()
                    .mapToDouble(s -> s.getCumplimientoScore() != null ? s.getCumplimientoScore().doubleValue() * 100.0 : 100.0)
                    .sum();

            PacMatchResult teoPac = resolvePlannedSessionForComponent(g.materiaCodigo(), g.docenteCi(), false, null, null);
            PacMatchResult pracPac = resolvePlannedSessionForComponent(g.materiaCodigo(), g.docenteCi(), true, null, null);

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("materiaCodigo", g.materiaCodigo());
            row.put("materiaNombre", g.materiaNombre());
            row.put("carreraCodigo", g.carreraCodigo());
            row.put("campus", g.campus());
            row.put("comision", g.comision());
            row.put("tipoClase", g.tipoClase());
            row.put("componenteGeneral", g.componenteGeneral());
            row.put("horario", g.horario());
            row.put("multiDocenteMateria", g.multiDocenteMateria());
            row.put("modoDocenciaMateria", g.modoDocenciaMateria());
            row.put("otrosDocentesGrupos", g.otrosDocentesGrupos());
            row.put("pacTeoricoEstado", teoPac.pac != null && teoPac.pac.getEstado() != null ? teoPac.pac.getEstado().name() : null);
            row.put("pacPracticoEstado", pracPac.pac != null && pracPac.pac.getEstado() != null ? pracPac.pac.getEstado().name() : null);
            row.put("sesionesAsistenciaCount", gAsis.size());
            row.put("ultimaFechaAsistencia", !gAsis.isEmpty() ? gAsis.get(0).getFecha().toString() : null);
            row.put("porcentajeAsistenciaPromedio", gPctAsis);
            row.put("seguimientosCount", gSeg.size());
            row.put("cumplimientoSeguimientoPct", gPctSeg);
            long temasFin = gSeg.stream().filter(s -> Boolean.TRUE.equals(s.getTemaFinalizado())).count();
            long temasPreg = gSeg.stream().filter(s -> Boolean.TRUE.equals(s.getTemaFinalizado()) && s.tienePreguntasRegistradas()).count();
            row.put("temasFinalizadosCount", temasFin);
            row.put("temasConPreguntasCount", temasPreg);
            cargaAcademica.add(row);
        }

        // Fallback if teacher logged followups/attendance directly without SEA group rows
        if (cargaAcademica.isEmpty() && (!docAsisAll.isEmpty() || !docSegAll.isEmpty())) {
            Set<String> allowedMats = resolveAllowedMateriaCodes(scope, carreraCodigo, cleanGestion);
            for (AsistenciaSesion a : docAsisAll) {
                if (!sessionVisibleInScope(a, scope, allowedMats)) continue;
                materiasDistintas.add(a.getMateriaCodigo());
                totalAsisCount++;
            }
        }

        List<Map<String, Object>> accionesRecientes = new ArrayList<>();
        if (this.accionCarreraRepository != null) {
            List<SeguimientoAccionCarrera> allAcc = this.accionCarreraRepository.findAll();
            for (SeguimientoAccionCarrera ac : allAcc) {
                if (!ScuGrupoCatalogService.ciMatches(cleanDoc, ac.getDocenteCi())) continue;
                if (scope.sedeId() != null && ac.getSedeId() != null && !scope.sedeId().equals(ac.getSedeId())) continue;
                if (scope.effectiveCareerAliases() != null
                        && !ScuGrupoCatalogService.matchesAnyAlias(ac.getCarreraCodigo(), scope.effectiveCareerAliases())) continue;
                Map<String, Object> am = new LinkedHashMap<>();
                am.put("id", ac.getId());
                am.put("materiaCodigo", ac.getMateriaCodigo());
                am.put("materiaNombre", ac.getMateriaNombre());
                am.put("carreraCodigo", ac.getCarreraCodigo());
                am.put("tipoAccion", ac.getTipoAccion());
                am.put("severidad", ac.getSeveridad());
                am.put("estado", ac.getEstado());
                am.put("motivoResumen", ac.getMotivoResumen());
                am.put("escaladoDirAcademica", Boolean.TRUE.equals(ac.getEscaladoDirAcademica()));
                am.put("creadoEn", ac.getCreadoEn());
                accionesRecientes.add(am);
            }
        }

        double promSeg = totalSegCount > 0
                ? BigDecimal.valueOf(sumScore / totalSegCount).setScale(1, RoundingMode.HALF_UP).doubleValue()
                : 0.0;

        Map<String, Object> kpis = new LinkedHashMap<>();
        kpis.put("totalMaterias", materiasDistintas.size());
        kpis.put("totalGrupos", cargaAcademica.size());
        kpis.put("gruposTeoricos", teoCount);
        kpis.put("gruposPracticos", pracCount);
        kpis.put("totalSesionesAsistencia", totalAsisCount);
        kpis.put("totalSeguimientos", totalSegCount);
        kpis.put("cumplimientoSeguimientoPromedioPct", promSeg);
        kpis.put("accionesCarreraCount", accionesRecientes.size());

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("docenteCi", cleanDoc);
        out.put("docenteNombre", docNombre);
        out.put("gestionCodigo", cleanGestion);
        out.put("carreras", new ArrayList<>(carrerasDoc));
        out.put("alcance", scope.alcance());
        out.put("alcanceDescripcion", scope.alcanceDescripcion());
        out.put("kpis", kpis);
        out.put("cargaAcademica", cargaAcademica);
        out.put("accionesCarrera", accionesRecientes);
        return out;
    }

    private PacMatchResult resolvePlannedSessionForComponent(
            String materiaCodigo,
            String docenteCi,
            boolean isPractica,
            Long explicitMatrizId,
            LocalDate targetDate) {

        if (explicitMatrizId != null && this.sesionMatriz7Repository != null) {
            Optional<SesionMatriz7> explicit = this.sesionMatriz7Repository.findById(explicitMatrizId);
            if (explicit.isPresent()) {
                SesionMatriz7 s = explicit.get();
                return new PacMatchResult(s.getPac(), s);
            }
        }

        List<Pac> pacs = this.pacRepository != null
                ? this.pacRepository.findByAsignaturaCodigoIgnoreCase(materiaCodigo)
                : Collections.emptyList();
        if (pacs == null || pacs.isEmpty()) {
            return new PacMatchResult(null, null);
        }

        // Order PACs prioritizing matching teacher & matching pacType (PRACTICO vs TEORICO/REGULAR/GRAL)
        List<Pac> ordered = new ArrayList<>(pacs);
        ordered.sort((a, b) -> Integer.compare(
                scorePacCandidate(b, docenteCi, isPractica),
                scorePacCandidate(a, docenteCi, isPractica)));

        for (Pac p : ordered) {
            List<SesionMatriz7> sesiones = this.sesionMatriz7Repository != null
                    ? this.sesionMatriz7Repository.findByPacIdOrderByNroSesionAsc(p.getId())
                    : Collections.emptyList();
            if (sesiones == null || sesiones.isEmpty()) continue;

            // Filter inside Matriz 7 by matching component type
            List<SesionMatriz7> matchingComponent = sesiones.stream()
                    .filter(s -> isPractica == isTipoSesionPractica(s.getTipoSesion()))
                    .toList();
            if (matchingComponent.isEmpty()) {
                // If PAC explicitly matches desired type (PRACTICO vs TEORICO), accept its sessions
                String pType = p.getPacType() != null ? p.getPacType().toUpperCase() : "TEORICO";
                boolean pacExplicitlyMatches = isPractica ? pType.contains("PRAC") : !pType.contains("PRAC");
                if (!pacExplicitlyMatches) continue;
                matchingComponent = sesiones;
            }

            SesionMatriz7 picked = pickClosestSession(matchingComponent, targetDate);
            if (picked != null) {
                return new PacMatchResult(p, picked);
            }
        }
        return new PacMatchResult(ordered.get(0), null);
    }

    private int scorePacCandidate(Pac p, String docenteCi, boolean isPractica) {
        int score = 0;
        String pType = p.getPacType() != null ? p.getPacType().toUpperCase() : "TEORICO";
        boolean pacIsPrac = pType.contains("PRAC");
        if (isPractica == pacIsPrac) score += 10;

        String pDocCi = hasText(p.getDocenteCi()) ? p.getDocenteCi()
                : (p.getAsignacion() != null && p.getAsignacion().getDocente() != null ? p.getAsignacion().getDocente().getCi() : null);
        if (hasText(docenteCi) && hasText(pDocCi) && ScuGrupoCatalogService.ciMatches(docenteCi, pDocCi)) {
            score += 5;
        }
        return score;
    }

    private List<Map<String, Object>> extractPlannedSessions(List<Pac> pacs, boolean isPractica) {
        if (pacs == null || pacs.isEmpty() || this.sesionMatriz7Repository == null) {
            return Collections.emptyList();
        }
        List<Map<String, Object>> out = new ArrayList<>();
        Set<Long> seenIds = new HashSet<>();
        for (Pac p : pacs) {
            List<SesionMatriz7> sesiones = this.sesionMatriz7Repository.findByPacIdOrderByNroSesionAsc(p.getId());
            if (sesiones == null) continue;
            for (SesionMatriz7 s : sesiones) {
                if (isPractica != isTipoSesionPractica(s.getTipoSesion())) continue;
                if (!seenIds.add(s.getId())) continue;
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", s.getId());
                item.put("pacId", p.getId());
                item.put("pacType", p.getPacType());
                item.put("semana", s.getSemana());
                item.put("nroSesion", s.getNroSesion());
                item.put("fechaProgramada", s.getFechaProgramada() != null ? s.getFechaProgramada().toString() : null);
                item.put("tipoSesion", s.getTipoSesion() != null ? s.getTipoSesion().name() : null);
                item.put("unidadTematica", s.getUnidadTematica());
                item.put("contenidoEspecifico", s.getContenidoEspecifico());
                out.add(item);
            }
        }
        return out;
    }

    private Map<String, Object> serializeMatriz7(SesionMatriz7 s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", s.getId());
        m.put("semana", s.getSemana());
        m.put("nroSesion", s.getNroSesion());
        m.put("fechaProgramada", s.getFechaProgramada() != null ? s.getFechaProgramada().toString() : null);
        m.put("tipoSesion", s.getTipoSesion() != null ? s.getTipoSesion().name() : null);
        m.put("unidadTematica", s.getUnidadTematica());
        m.put("contenidoEspecifico", s.getContenidoEspecifico());
        m.put("saberConceptual", s.getSaberConceptual());
        m.put("saberProcedimental", s.getSaberProcedimental());
        m.put("saberActitudinal", s.getSaberActitudinal());
        m.put("criterioDesempeno", s.getCriterioDesempeno());
        m.put("evidenciaAprendizaje", s.getEvidenciaAprendizaje());
        m.put("instrumentoEvaluacion", s.getInstrumentoEvaluacion() != null ? s.getInstrumentoEvaluacion().name() : null);
        m.put("hitoEvaluativo", s.getHitoEvaluativo() != null ? s.getHitoEvaluativo().name() : null);

        PlanDeClase pc = s.getPlanDeClase();
        if (pc != null) {
            m.put("objetivoSesion", pc.getObjetivoSesion());
            m.put("recursosDidacticos", pc.getRecursosDidacticos());
            m.put("duracionTotalMin", pc.getDuracionTotalMin());
            List<Map<String, Object>> momentos = new ArrayList<>();
            if (pc.getMomentos() != null) {
                for (MomentoPedagogico mp : pc.getMomentos()) {
                    Map<String, Object> mm = new LinkedHashMap<>();
                    mm.put("tipoMomento", mp.getTipoMomento() != null ? mp.getTipoMomento().name() : "");
                    mm.put("duracionMin", mp.getDuracionMin());
                    mm.put("actividadesDocente", mp.getActividadesDocente());
                    mm.put("actividadesEstudiante", mp.getActividadesEstudiante());
                    mm.put("indicadorEvaluacion", mp.getIndicadorEvaluacion());
                    momentos.add(mm);
                }
            }
            m.put("momentos", momentos);
        }
        return m;
    }

    private SesionMatriz7 pickClosestSession(List<SesionMatriz7> list, LocalDate targetDate) {
        if (list.isEmpty()) return null;
        if (targetDate == null) return list.get(0);
        for (SesionMatriz7 s : list) {
            if (targetDate.equals(s.getFechaProgramada())) return s;
        }
        SesionMatriz7 latestBefore = null;
        for (SesionMatriz7 s : list) {
            if (s.getFechaProgramada() != null && !s.getFechaProgramada().isAfter(targetDate)) {
                latestBefore = s;
            }
        }
        return latestBefore != null ? latestBefore : list.get(0);
    }

    private boolean isTipoSesionPractica(TipoSesion ts) {
        return ts == TipoSesion.PRACTICA || ts == TipoSesion.LABORATORIO || ts == TipoSesion.TALLER;
    }

    private void enforceSubjectAccess(
            ReportScope scope,
            String materiaCodigo,
            List<GrupoDocenteCatalogItem> scopeGroups,
            List<AsistenciaSesion> asistencias,
            List<SeguimientoClase> seguimientos) {
        if ("NACIONAL".equals(scope.alcance())) return;
        if (!scopeGroups.isEmpty()) return;
        if (scope.effectiveCareerAliases() == null) return;

        boolean matchAsis = asistencias.stream().anyMatch(a -> hasText(a.getCarreraCodigo())
                && ScuGrupoCatalogService.matchesAnyAlias(a.getCarreraCodigo(), scope.effectiveCareerAliases()));
        boolean matchSeg = seguimientos.stream().anyMatch(s -> hasText(s.getCarreraCodigo())
                && ScuGrupoCatalogService.matchesAnyAlias(s.getCarreraCodigo(), scope.effectiveCareerAliases()));
        if (!matchAsis && !matchSeg && (asistencias.size() + seguimientos.size() > 0)) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "No tiene autorización sobre la asignatura " + materiaCodigo);
        }
    }

    private Set<String> resolveAllowedMateriaCodes(ReportScope scope, String carreraFiltro, String gestionCodigo) {
        List<GrupoDocenteCatalogItem> groups = this.grupoCatalogService.loadGroupsForScope(scope, carreraFiltro, gestionCodigo);
        return groups.stream().map(g -> g.materiaCodigo().trim().toUpperCase()).collect(Collectors.toSet());
    }

    private boolean sessionVisibleInScope(AsistenciaSesion s, ReportScope scope, Set<String> allowedMaterias) {
        if (s == null) return false;
        if ("NACIONAL".equals(scope.alcance()) && scope.effectiveCareerAliases() == null && scope.sedeId() == null) {
            return true;
        }
        if (s.getMateriaCodigo() != null && allowedMaterias.contains(s.getMateriaCodigo().trim().toUpperCase())) {
            return true;
        }
        if (scope.effectiveCareerAliases() != null && hasText(s.getCarreraCodigo())) {
            return ScuGrupoCatalogService.matchesAnyAlias(s.getCarreraCodigo(), scope.effectiveCareerAliases());
        }
        return "SEDE".equals(scope.alcance()) && scope.effectiveCareerAliases() == null;
    }

    private double computeGroupAttendancePct(List<AsistenciaSesion> list) {
        if (list == null || list.isEmpty()) return 0.0;
        double sum = 0.0;
        int marksCount = 0;
        for (AsistenciaSesion s : list) {
            if (s.getEstudiantes() == null) continue;
            for (AsistenciaEstudiante ae : s.getEstudiantes()) {
                marksCount++;
                if (ae.getEstado() == EstadoAsistencia.PRESENTE || ae.getEstado() == EstadoAsistencia.LICENCIA) sum += 100.0;
                else if (ae.getEstado() == EstadoAsistencia.ATRASO) sum += 50.0;
            }
        }
        return marksCount > 0 ? BigDecimal.valueOf(sum / marksCount).setScale(1, RoundingMode.HALF_UP).doubleValue() : 0.0;
    }

    private String resolveDocenteNameForSession(AsistenciaSesion s, List<GrupoDocenteCatalogItem> groups) {
        if (hasText(s.getDocenteNombre())) return s.getDocenteNombre();
        return resolveDocenteNameFallback(s.getDocenteCi(), s.getRegistradoPor(), groups);
    }

    private String resolveDocenteNameFallback(String docCi, String fallbackName, List<GrupoDocenteCatalogItem> groups) {
        if (hasText(docCi) && groups != null) {
            for (GrupoDocenteCatalogItem g : groups) {
                if (ScuGrupoCatalogService.ciMatches(docCi, g.docenteCi()) && hasText(g.docenteNombre())) {
                    return g.docenteNombre();
                }
            }
        }
        return hasText(fallbackName) ? fallbackName : (hasText(docCi) ? "CI " + docCi : "Docente Titular");
    }

    private static String normalizeName(String raw) {
        return raw == null ? "" : raw.trim().toUpperCase().replaceAll("\\s+", " ");
    }

    private static String safeStr(String s) {
        return s == null ? "" : s;
    }

    private static boolean hasText(String s) {
        return s != null && !s.trim().isEmpty();
    }

    private static class SessionListItemAccumulator {
        final LocalDate fecha;
        final String tipoClase;
        final String componenteGeneral;
        final String comision;
        String docenteCi;
        String docenteNombre;
        AsistenciaSesion asistencia;
        SeguimientoClase seguimiento;

        SessionListItemAccumulator(LocalDate fecha, String tipoClase, String componenteGeneral, String comision) {
            this.fecha = fecha;
            this.tipoClase = tipoClase;
            this.componenteGeneral = componenteGeneral;
            this.comision = comision;
        }
    }

    private static class StudentSearchAcc {
        final String codigo;
        final String nombre;
        final String carreraCodigo;
        final Set<String> materias = new LinkedHashSet<>();
        int sesiones = 0;
        int presentes = 0;
        int faltas = 0;
        int atrasos = 0;
        int licencias = 0;

        StudentSearchAcc(String codigo, String nombre, String carreraCodigo) {
            this.codigo = codigo;
            this.nombre = nombre;
            this.carreraCodigo = carreraCodigo;
        }
    }

    private static class TeacherSearchAcc {
        final String ci;
        final String nombre;
        final Set<String> carreras = new LinkedHashSet<>();
        final Set<String> materias = new LinkedHashSet<>();
        final List<GrupoDocenteCatalogItem> grupos = new ArrayList<>();
        int gruposTeoricos = 0;
        int gruposPracticos = 0;

        TeacherSearchAcc(String ci, String nombre) {
            this.ci = ci;
            this.nombre = nombre;
        }
    }

    private record PacMatchResult(Pac pac, SesionMatriz7 sesion) {}
}
