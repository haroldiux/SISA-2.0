package bo.edu.unitepc.sisa.service.command;

import bo.edu.unitepc.sisa.api.dto.AsistenciaCarreraReporteDto;
import bo.edu.unitepc.sisa.api.dto.AsistenciaCarreraReporteDto.*;
import bo.edu.unitepc.sisa.api.dto.ParametroConfiguracionDto;
import bo.edu.unitepc.sisa.domain.enums.EstadoAsistencia;
import bo.edu.unitepc.sisa.domain.model.*;
import bo.edu.unitepc.sisa.domain.repository.*;
import bo.edu.unitepc.sisa.service.ParametroConfiguracionService;
import bo.edu.unitepc.sisa.service.ScuAccionCarreraService;
import bo.edu.unitepc.sisa.service.ScuGrupoCatalogService;
import bo.edu.unitepc.sisa.service.ScuGrupoCatalogService.GrupoDocenteCatalogItem;
import bo.edu.unitepc.sisa.service.ScuGrupoCatalogService.ReportScope;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Command for calculating career-level student attendance metrics, compliance with the 80% rule,
 * multi-teacher/component (Theory vs Practice) accountability, and teacher roll-call delays.
 */
@Service
public class ScuGetAsistenciaCarreraCmd {

    private final AsistenciaSesionRepository sesionRepository;
    private final AsistenciaEstudianteRepository estudianteRepository;
    private final CarreraRepository carreraRepository;
    private final AsignaturaRepository asignaturaRepository;
    private final SeaCarreraRepository seaCarreraRepository;
    private final SeaMateriaRepository seaMateriaRepository;
    private final ParametroConfiguracionService parametroService;
    private final SeguimientoAccionEstudianteRepository accionEstudianteRepository;
    private final ScuGrupoCatalogService grupoCatalogService;

    public ScuGetAsistenciaCarreraCmd(
            AsistenciaSesionRepository sesionRepository,
            AsistenciaEstudianteRepository estudianteRepository,
            CarreraRepository carreraRepository,
            AsignaturaRepository asignaturaRepository,
            SeaCarreraRepository seaCarreraRepository,
            SeaMateriaRepository seaMateriaRepository,
            ParametroConfiguracionService parametroService) {
        this(sesionRepository, estudianteRepository, carreraRepository, asignaturaRepository,
                seaCarreraRepository, seaMateriaRepository, parametroService, null, null);
    }

    public ScuGetAsistenciaCarreraCmd(
            AsistenciaSesionRepository sesionRepository,
            AsistenciaEstudianteRepository estudianteRepository,
            CarreraRepository carreraRepository,
            AsignaturaRepository asignaturaRepository,
            SeaCarreraRepository seaCarreraRepository,
            SeaMateriaRepository seaMateriaRepository,
            ParametroConfiguracionService parametroService,
            SeguimientoAccionEstudianteRepository accionEstudianteRepository) {
        this(sesionRepository, estudianteRepository, carreraRepository, asignaturaRepository,
                seaCarreraRepository, seaMateriaRepository, parametroService, accionEstudianteRepository, null);
    }

    @Autowired
    public ScuGetAsistenciaCarreraCmd(
            AsistenciaSesionRepository sesionRepository,
            AsistenciaEstudianteRepository estudianteRepository,
            CarreraRepository carreraRepository,
            AsignaturaRepository asignaturaRepository,
            SeaCarreraRepository seaCarreraRepository,
            SeaMateriaRepository seaMateriaRepository,
            ParametroConfiguracionService parametroService,
            SeguimientoAccionEstudianteRepository accionEstudianteRepository,
            ScuGrupoCatalogService grupoCatalogService) {
        this.sesionRepository = sesionRepository;
        this.estudianteRepository = estudianteRepository;
        this.carreraRepository = carreraRepository;
        this.asignaturaRepository = asignaturaRepository;
        this.seaCarreraRepository = seaCarreraRepository;
        this.seaMateriaRepository = seaMateriaRepository;
        this.parametroService = parametroService;
        this.accionEstudianteRepository = accionEstudianteRepository;
        this.grupoCatalogService = grupoCatalogService;
    }

    @Transactional(readOnly = true)
    public AsistenciaCarreraReporteDto execute(String carreraCodigo, String gestionCodigo) {
        return execute(carreraCodigo, gestionCodigo, null);
    }

    @Transactional(readOnly = true)
    public AsistenciaCarreraReporteDto execute(String carreraCodigo, String gestionCodigo, Long requestedSedeId) {
        String cleanCarrera = (carreraCodigo != null && !carreraCodigo.isBlank())
                ? carreraCodigo.trim().toUpperCase()
                : "CARSIS";
        String cleanGestion = (gestionCodigo != null && !gestionCodigo.isBlank())
                ? gestionCodigo.trim()
                : "2-2026";

        String carreraNombre = resolveCarreraNombre(cleanCarrera);

        // 1. Resolve hierarchical parameters (CARRERA -> SEDE -> GLOBAL)
        ParametroConfiguracionDto params = this.parametroService.resolveEffectiveConfig(cleanCarrera, null);
        double asistenciaMinimaPct = (params != null && params.asistenciaMinimaPct() != null)
                ? params.asistenciaMinimaPct().doubleValue() : 80.0;
        double asistenciaAlertaPct = (params != null && params.asistenciaAlertaPct() != null)
                ? params.asistenciaAlertaPct().doubleValue() : 85.0;
        int faltasConsecutivasAlerta = (params != null && params.faltasConsecutivasAlerta() != null)
                ? params.faltasConsecutivasAlerta() : 3;
        int horasGracia = (params != null && params.horasGraciaRegistroDocente() != null)
                ? params.horasGraciaRegistroDocente() : 24;

        // 2. Batch-load all attendance sessions and student marks for the active term (0 N+1)
        List<AsistenciaSesion> todasSesiones = this.sesionRepository
                .findAllWithEstudiantesByGestionCodigo(cleanGestion);
        Map<String, List<AsistenciaSesion>> sesionesPorMateria = todasSesiones.stream()
                .filter(s -> s.getMateriaCodigo() != null)
                .collect(Collectors.groupingBy(s -> s.getMateriaCodigo().trim().toUpperCase()));

        // 3. Load real course/group/teacher units (supporting multi-teacher Theory vs Practice)
        List<GrupoDocenteCatalogItem> catalogo = resolveGruposCatalogo(cleanCarrera, cleanGestion, requestedSedeId, sesionesPorMateria);
        Map<String, String> legacyAliases = ScuGrupoCatalogService.buildLegacyCodeAliasMap(catalogo);
        for (Map.Entry<String, String> e : legacyAliases.entrySet()) {
            List<AsistenciaSesion> legacyList = sesionesPorMateria.get(e.getKey());
            if (legacyList != null && !legacyList.isEmpty()) {
                sesionesPorMateria.computeIfAbsent(e.getValue(), k -> new ArrayList<>()).addAll(legacyList);
            }
        }

        Map<String, Integer> accionesEstPorClave = new HashMap<>();
        if (this.accionEstudianteRepository != null) {
            List<String> aliases = ScuAccionCarreraService.resolveCarreraCodes(cleanCarrera);
            List<SeguimientoAccionEstudiante> accList = this.accionEstudianteRepository
                    .findByCarreraCodigoInAndGestionCodigoOrderByCreadoEnDesc(aliases, cleanGestion);
            if (accList != null) {
                for (SeguimientoAccionEstudiante ae : accList) {
                    String k = (ae.getEstudianteCodigo() + "::" + ae.getMateriaCodigo()).toUpperCase();
                    accionesEstPorClave.merge(k, 1, Integer::sum);
                }
            }
        }

        List<AlertaAsistenciaDocenteDto> alertasDocentes = new ArrayList<>();
        List<AlertaEstudianteRiesgoDto> alertasEstudiantes = new ArrayList<>();
        List<AsistenciaMateriaSupervisionDto> materiasDto = new ArrayList<>();

        int totalSesionesAcumuladas = 0;
        double sumaPorcentajes = 0.0;
        int gruposConRegistro = 0;
        int gruposAlDia = 0;
        int atrasosRecurrentesCount = 0;
        int alertasPreventivasCount = 0;
        Set<String> riesgoKeysSeen = new LinkedHashSet<>();

        LocalDate hoy = LocalDate.now();

        for (GrupoDocenteCatalogItem g : catalogo) {
            List<AsistenciaSesion> candidateSessions = sesionesPorMateria
                    .getOrDefault(g.materiaCodigo().trim().toUpperCase(), Collections.emptyList());

            List<AsistenciaSesion> sesionesDelGrupo = candidateSessions.stream()
                    .filter(s -> ScuGrupoCatalogService.matchesSessionToGroup(
                            legacyAliases.getOrDefault(
                                    s.getMateriaCodigo() != null ? s.getMateriaCodigo().trim().toUpperCase() : "",
                                    s.getMateriaCodigo()),
                            s.getTipoClase(), s.getComision(), s.getDocenteCi(), g))
                    .sorted(Comparator.comparing(AsistenciaSesion::getFecha).reversed())
                    .toList();

            int totalSesiones = sesionesDelGrupo.size();
            LocalDate ultimaFecha = null;
            double porcentajeAsistencia = 0.0;
            int totalInscritos = 0;
            int estudiantesEnRiesgoCount = 0;
            String estadoNormativo = "SIN_REGISTRO";
            String estadoPlazo = "SIN_REGISTRO";

            if (!sesionesDelGrupo.isEmpty()) {
                ultimaFecha = sesionesDelGrupo.get(0).getFecha();

                // Iterate chronologically ASC so consecutive absences are measured accurately
                List<AsistenciaEstudiante> todasMarcas = new ArrayList<>();
                for (int idx = sesionesDelGrupo.size() - 1; idx >= 0; idx--) {
                    List<AsistenciaEstudiante> ests = sesionesDelGrupo.get(idx).getEstudiantes();
                    if (ests != null && !ests.isEmpty()) {
                        todasMarcas.addAll(ests);
                    }
                }

                Map<String, List<AsistenciaEstudiante>> marcasPorEstudiante = todasMarcas.stream()
                        .collect(Collectors.groupingBy(AsistenciaEstudiante::getEstudianteCodigo, LinkedHashMap::new, Collectors.toList()));

                totalInscritos = marcasPorEstudiante.size();
                double sumaEstudiantes = 0.0;

                for (Map.Entry<String, List<AsistenciaEstudiante>> entry : marcasPorEstudiante.entrySet()) {
                    String codEst = entry.getKey();
                    List<AsistenciaEstudiante> marks = entry.getValue();
                    String nombreEst = marks.get(0).getEstudianteNombre();

                    int presentes = 0;
                    int faltas = 0;
                    int atrasos = 0;
                    int licencias = 0;

                    for (AsistenciaEstudiante mark : marks) {
                        if (mark.getEstado() == EstadoAsistencia.PRESENTE) presentes++;
                        else if (mark.getEstado() == EstadoAsistencia.FALTA) faltas++;
                        else if (mark.getEstado() == EstadoAsistencia.ATRASO) atrasos++;
                        else if (mark.getEstado() == EstadoAsistencia.LICENCIA) licencias++;
                    }

                    int totalEval = Math.max(totalSesiones, marks.size());
                    double weighted = presentes + (0.5 * atrasos) + licencias;
                    double pctEst = totalEval > 0
                            ? BigDecimal.valueOf((weighted / totalEval) * 100.0)
                                    .setScale(2, RoundingMode.HALF_UP).doubleValue()
                            : 100.0;

                    sumaEstudiantes += pctEst;

                    int faltasConsecutivas = 0;
                    for (int i = marks.size() - 1; i >= 0; i--) {
                        if (marks.get(i).getEstado() == EstadoAsistencia.FALTA) {
                            faltasConsecutivas++;
                        } else {
                            break;
                        }
                    }

                    boolean riesgoPct = pctEst < asistenciaMinimaPct;
                    boolean riesgoFaltas = faltasConsecutivas >= faltasConsecutivasAlerta;
                    boolean atrasosRecurrentes = atrasos >= 3;
                    boolean riesgoPreventivo = pctEst < asistenciaAlertaPct || faltasConsecutivas >= 2 || atrasosRecurrentes;

                    if (atrasosRecurrentes) {
                        atrasosRecurrentesCount++;
                    }

                    if (riesgoPct || riesgoFaltas || riesgoPreventivo) {
                        boolean esCritico = riesgoPct || riesgoFaltas || (atrasos >= 4 && pctEst < asistenciaAlertaPct);
                        if (esCritico) {
                            estudiantesEnRiesgoCount++;
                        } else {
                            alertasPreventivasCount++;
                        }

                        String nivelAlerta = esCritico ? "CRITICO" : "ATENCION";
                        String tipoRiesgo = (riesgoPct && riesgoFaltas) ? "AMBOS"
                                : (riesgoPct ? "PORCENTAJE_CRITICO"
                                : (riesgoFaltas ? "FALTAS_CONSECUTIVAS"
                                : (atrasosRecurrentes ? "ATRASOS_RECURRENTES" : "PREVENTIVO")));

                        List<String> detalles = new ArrayList<>();
                        detalles.add("Grupo " + g.comision() + " (" + g.componenteGeneral() + ")");
                        if (riesgoPct) {
                            detalles.add(String.format("Asistencia %.1f%% < %.1f%%", pctEst, asistenciaMinimaPct));
                        } else if (pctEst < asistenciaAlertaPct) {
                            detalles.add(String.format("Preventivo: %.1f%% < %.1f%%", pctEst, asistenciaAlertaPct));
                        }
                        if (faltasConsecutivas >= 2) {
                            detalles.add(String.format("%d faltas consecutivas", faltasConsecutivas));
                        }
                        if (atrasosRecurrentes) {
                            detalles.add(String.format("%d atrasos recurrentes", atrasos));
                        }

                        String msg = String.join(" · ", detalles);
                        int accionesCount = accionesEstPorClave.getOrDefault((codEst + "::" + g.materiaCodigo()).toUpperCase(), 0);
                        String uniqueRiskKey = codEst + "::" + g.materiaCodigo() + "::" + g.comision();
                        if (riesgoKeysSeen.add(uniqueRiskKey)) {
                            alertasEstudiantes.add(new AlertaEstudianteRiesgoDto(
                                    codEst,
                                    nombreEst,
                                    g.materiaCodigo(),
                                    g.materiaNombre(),
                                    pctEst,
                                    faltasConsecutivas,
                                    tipoRiesgo,
                                    msg,
                                    atrasos,
                                    nivelAlerta,
                                    accionesCount
                            ));
                        }
                    }
                }

                porcentajeAsistencia = totalInscritos > 0
                        ? BigDecimal.valueOf(sumaEstudiantes / totalInscritos).setScale(2, RoundingMode.HALF_UP).doubleValue()
                        : 100.0;

                long diasDesdeUltima = ChronoUnit.DAYS.between(ultimaFecha, hoy);
                long horasAprox = Math.max(0, diasDesdeUltima * 24);

                if (horasAprox > horasGracia) {
                    estadoPlazo = "VENCIDO";
                    int horasRetraso = (int) (horasAprox - horasGracia);
                    alertasDocentes.add(new AlertaAsistenciaDocenteDto(
                            g.materiaCodigo(),
                            g.materiaNombre(),
                            g.docenteNombre(),
                            ultimaFecha,
                            horasRetraso,
                            1,
                            "CRITICO",
                            String.format("[%s] Llamado de lista fuera de plazo por %d horas (Plazo: %d hrs)",
                                    g.comision(), horasRetraso, horasGracia),
                            g.tipoClase(),
                            g.comision(),
                            g.docenteCi()
                    ));
                } else if (horasAprox > (horasGracia * 0.75)) {
                    estadoPlazo = "PROXIMO_A_VENCER";
                } else {
                    estadoPlazo = "A_TIEMPO";
                }

                if (porcentajeAsistencia >= asistenciaAlertaPct && "A_TIEMPO".equals(estadoPlazo)) {
                    estadoNormativo = "AL_DIA";
                    gruposAlDia++;
                } else if (porcentajeAsistencia >= asistenciaMinimaPct && !"VENCIDO".equals(estadoPlazo)) {
                    estadoNormativo = "EN_OBSERVACION";
                } else {
                    estadoNormativo = "CRITICO";
                }
            }

            totalSesionesAcumuladas += totalSesiones;
            if (totalSesiones > 0) {
                sumaPorcentajes += porcentajeAsistencia;
                gruposConRegistro++;
            }

            String docenteDisplay = (g.docenteNombre() != null && !g.docenteNombre().isBlank())
                    ? g.docenteNombre()
                    : (!sesionesDelGrupo.isEmpty() && sesionesDelGrupo.get(0).getDocenteNombre() != null
                        ? sesionesDelGrupo.get(0).getDocenteNombre()
                        : (!sesionesDelGrupo.isEmpty() ? sesionesDelGrupo.get(0).getRegistradoPor() : "Docente por asignar"));

            String docenteCiDisplay = (g.docenteCi() != null && !g.docenteCi().isBlank())
                    ? g.docenteCi()
                    : (!sesionesDelGrupo.isEmpty() ? sesionesDelGrupo.get(0).getDocenteCi() : null);

            materiasDto.add(AsistenciaMateriaSupervisionDto.builder()
                    .materiaCodigo(g.materiaCodigo())
                    .materiaNombre(g.materiaNombre())
                    .semestre(g.semestre())
                    .docenteNombre(docenteDisplay)
                    .docenteCi(docenteCiDisplay)
                    .carreraCodigo(g.carreraCodigo())
                    .tipoClase(g.tipoClase())
                    .comision(g.comision())
                    .campus(g.campus())
                    .horario(g.horario())
                    .multiDocenteMateria(g.multiDocenteMateria())
                    .modoDocenciaMateria(g.modoDocenciaMateria())
                    .totalSesionesRegistradas(totalSesiones)
                    .ultimaFechaRegistro(ultimaFecha)
                    .porcentajeAsistencia(porcentajeAsistencia)
                    .estudiantesInscritos(totalInscritos)
                    .estudiantesEnRiesgoCount(estudiantesEnRiesgoCount)
                    .estadoNormativo(estadoNormativo)
                    .estadoPlazo(estadoPlazo)
                    .build());
        }

        double promedioCarrera = gruposConRegistro > 0
                ? BigDecimal.valueOf(sumaPorcentajes / gruposConRegistro).setScale(2, RoundingMode.HALF_UP).doubleValue()
                : 0.0;

        alertasEstudiantes.sort(Comparator
                .comparing((AlertaEstudianteRiesgoDto a) -> "CRITICO".equals(a.nivelAlerta()) ? 0 : 1)
                .thenComparingDouble(AlertaEstudianteRiesgoDto::porcentajeAsistencia));

        int totalCriticos = (int) alertasEstudiantes.stream().filter(a -> "CRITICO".equals(a.nivelAlerta())).count();
        int distinctMateriasCount = (int) materiasDto.stream()
                .map(m -> m.materiaCodigo().toUpperCase())
                .distinct()
                .count();

        AsistenciaCarreraKpisDto kpis = new AsistenciaCarreraKpisDto(
                distinctMateriasCount,
                totalSesionesAcumuladas,
                promedioCarrera,
                alertasDocentes.size(),
                totalCriticos,
                gruposAlDia,
                alertasPreventivasCount,
                atrasosRecurrentesCount
        );

        return new AsistenciaCarreraReporteDto(
                cleanCarrera,
                carreraNombre,
                cleanGestion,
                params,
                kpis,
                alertasDocentes,
                alertasEstudiantes,
                materiasDto
        );
    }

    private List<GrupoDocenteCatalogItem> resolveGruposCatalogo(
            String carreraCodigo,
            String gestionCodigo,
            Long requestedSedeId,
            Map<String, List<AsistenciaSesion>> sesionesPorMateria) {

        List<GrupoDocenteCatalogItem> base = new ArrayList<>();
        if (this.grupoCatalogService != null) {
            ReportScope scope = safeResolveScope(requestedSedeId, carreraCodigo);
            base.addAll(this.grupoCatalogService.loadGroupsForScope(scope, carreraCodigo, gestionCodigo));
        } else {
            // Direct JPA fallback when constructed directly inside lightweight unit tests
            Map<String, GrupoDocenteCatalogItem> fallbackMap = new LinkedHashMap<>();
            List<String> aliases = ScuAccionCarreraService.resolveCarreraCodes(carreraCodigo);
            for (String code : aliases) {
                Optional<Carrera> carOpt = this.carreraRepository.findByCodigo(code);
                if (carOpt.isPresent()) {
                    for (Asignatura a : this.asignaturaRepository.findByCarreraId(carOpt.get().getId())) {
                        String key = a.getCodigo().toUpperCase() + "::TA-01";
                        fallbackMap.putIfAbsent(key, new GrupoDocenteCatalogItem(
                                a.getCodigo().toUpperCase(), a.getNombre(),
                                a.getSemestre() != null ? a.getSemestre() : 1,
                                carreraCodigo, "CBB", "TA-01", "TEORICA", "TEORICA",
                                "", "Docente por asignar", "", "", "",
                                false, "UNICO_DOCENTE", 1, Collections.emptyList()
                        ));
                    }
                }
                List<SeaCarrera> seaCars = this.seaCarreraRepository != null ? this.seaCarreraRepository.findByCodigo(code) : Collections.emptyList();
                if (seaCars != null) {
                    for (SeaCarrera sc : seaCars) {
                        if (sc.getId() == null) continue;
                        for (SeaMateria sm : this.seaMateriaRepository.findByCarreraId(sc.getId())) {
                            String key = sm.getCodigo().toUpperCase() + "::TA-01";
                            fallbackMap.putIfAbsent(key, new GrupoDocenteCatalogItem(
                                    sm.getCodigo().toUpperCase(), sm.getNombre(),
                                    sm.getSemestre() != null ? sm.getSemestre().intValue() : 1,
                                    carreraCodigo, "CBB", "TA-01", "TEORICA", "TEORICA",
                                    "", "Docente por asignar", "", "", sm.getSyllabusCourseId(),
                                    false, "UNICO_DOCENTE", 1, Collections.emptyList()
                            ));
                        }
                    }
                }
            }
            base.addAll(fallbackMap.values());
        }

        // Also ensure any real recorded attendance sessions for this career appear even if SEA group cache missed them
        Set<String> careerAliases = new LinkedHashSet<>(ScuAccionCarreraService.resolveCarreraCodes(carreraCodigo));
        Map<String, String> legacyAliases = ScuGrupoCatalogService.buildLegacyCodeAliasMap(base);
        Set<String> presentKeys = new HashSet<>();
        for (GrupoDocenteCatalogItem g : base) {
            presentKeys.add(g.materiaCodigo().toUpperCase() + "::" + g.comision().toUpperCase());
        }

        for (Map.Entry<String, List<AsistenciaSesion>> e : sesionesPorMateria.entrySet()) {
            String matCode = legacyAliases.getOrDefault(e.getKey(), e.getKey());
            for (AsistenciaSesion s : e.getValue()) {
                String sesCarrera = s.getCarreraCodigo();
                boolean belongs = !hasText(sesCarrera)
                        || ScuGrupoCatalogService.matchesAnyAlias(sesCarrera, careerAliases)
                        || base.stream().anyMatch(g -> g.materiaCodigo().equalsIgnoreCase(matCode));
                if (!belongs) continue;

                boolean alreadyCovered = base.stream().anyMatch(g -> ScuGrupoCatalogService.matchesSessionToGroup(
                        matCode, s.getTipoClase(), s.getComision(), s.getDocenteCi(), g));
                if (!alreadyCovered) {
                    String com = hasText(s.getComision()) ? s.getComision().trim().toUpperCase() : "TA-01";
                    String key = matCode + "::" + com;
                    if (presentKeys.add(key)) {
                        String normTipo = ScuGrupoCatalogService.normalizeTipoClase(s.getTipoClase(), com);
                        String comp = ScuGrupoCatalogService.resolveComponente(normTipo, com);
                        base.add(new GrupoDocenteCatalogItem(
                                matCode,
                                hasText(s.getMateriaNombre()) ? s.getMateriaNombre() : matCode,
                                1,
                                hasText(sesCarrera) ? sesCarrera : carreraCodigo,
                                "CBB",
                                com,
                                normTipo,
                                comp,
                                s.getDocenteCi() != null ? s.getDocenteCi() : "",
                                hasText(s.getDocenteNombre()) ? s.getDocenteNombre()
                                        : (hasText(s.getRegistradoPor()) ? s.getRegistradoPor() : "Docente Titular"),
                                "",
                                "",
                                "",
                                false,
                                "UNICO_DOCENTE",
                                1,
                                Collections.emptyList()
                        ));
                    }
                }
            }
        }

        return base;
    }

    private ReportScope safeResolveScope(Long requestedSedeId, String carreraCodigo) {
        try {
            return this.grupoCatalogService.resolveReportScope(requestedSedeId, carreraCodigo);
        } catch (Exception ignored) {
            Set<String> aliases = new LinkedHashSet<>(ScuAccionCarreraService.resolveCarreraCodes(carreraCodigo));
            return new ReportScope(null, "CARRERA", requestedSedeId != null, true,
                    requestedSedeId, null, null, aliases, aliases, carreraCodigo, carreraCodigo);
        }
    }

    private String resolveCarreraNombre(String carreraCodigo) {
        for (String code : ScuAccionCarreraService.resolveCarreraCodes(carreraCodigo)) {
            Optional<Carrera> car = this.carreraRepository.findByCodigo(code);
            if (car.isPresent()) return car.get().getNombre();
            if (this.seaCarreraRepository != null) {
                Optional<SeaCarrera> sea = this.seaCarreraRepository.findFirstByCodigo(code);
                if (sea.isPresent()) return sea.get().getNombre();
            }
        }
        return "Carrera " + carreraCodigo;
    }

    private static boolean hasText(String s) {
        return s != null && !s.trim().isEmpty();
    }
}
