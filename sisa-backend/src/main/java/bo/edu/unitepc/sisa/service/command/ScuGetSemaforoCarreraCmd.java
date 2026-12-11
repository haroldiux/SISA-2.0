package bo.edu.unitepc.sisa.service.command;

import bo.edu.unitepc.sisa.api.dto.ParametroConfiguracionDto;
import bo.edu.unitepc.sisa.api.dto.SemaforoCarreraResponse;
import bo.edu.unitepc.sisa.api.dto.SemaforoCarreraResponse.MomentosStatsDto;
import bo.edu.unitepc.sisa.api.dto.SemaforoCarreraResponse.SemaforoKpisDto;
import bo.edu.unitepc.sisa.api.dto.SemaforoCarreraResponse.SemaforoMateriaDto;
import bo.edu.unitepc.sisa.domain.enums.ColorSemaforo;
import bo.edu.unitepc.sisa.domain.model.*;
import bo.edu.unitepc.sisa.domain.repository.*;
import bo.edu.unitepc.sisa.domain.repository.projection.MateriaSeguimientoAggregation;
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
import java.util.*;

/**
 * Command for computing career-wide tri-color curricular traffic light using real
 * SEA/SISA group-teacher assignments (Theory vs Practice), lesson plan checks, and class follow-up metrics.
 */
@Service
public class ScuGetSemaforoCarreraCmd {

    private final SeguimientoClaseRepository seguimientoRepository;
    private final PlanDeClaseRepository planDeClaseRepository;
    private final CarreraRepository carreraRepository;
    private final AsignaturaRepository asignaturaRepository;
    private final SeaMateriaRepository seaMateriaRepository;
    private final SeaCarreraRepository seaCarreraRepository;
    private final ParametroConfiguracionService parametroService;
    private final SeguimientoAccionCarreraRepository accionCarreraRepository;
    private final ScuGrupoCatalogService grupoCatalogService;

    @Autowired(required = false)
    private PacRepository pacRepository;

    public ScuGetSemaforoCarreraCmd(
            SeguimientoClaseRepository seguimientoRepository,
            PlanDeClaseRepository planDeClaseRepository,
            CarreraRepository carreraRepository,
            AsignaturaRepository asignaturaRepository,
            SeaMateriaRepository seaMateriaRepository,
            SeaCarreraRepository seaCarreraRepository,
            ParametroConfiguracionService parametroService) {
        this(seguimientoRepository, planDeClaseRepository, carreraRepository, asignaturaRepository,
                seaMateriaRepository, seaCarreraRepository, parametroService, null, null);
    }

    public ScuGetSemaforoCarreraCmd(
            SeguimientoClaseRepository seguimientoRepository,
            PlanDeClaseRepository planDeClaseRepository,
            CarreraRepository carreraRepository,
            AsignaturaRepository asignaturaRepository,
            SeaMateriaRepository seaMateriaRepository,
            SeaCarreraRepository seaCarreraRepository,
            ParametroConfiguracionService parametroService,
            SeguimientoAccionCarreraRepository accionCarreraRepository) {
        this(seguimientoRepository, planDeClaseRepository, carreraRepository, asignaturaRepository,
                seaMateriaRepository, seaCarreraRepository, parametroService, accionCarreraRepository, null);
    }

    @Autowired
    public ScuGetSemaforoCarreraCmd(
            SeguimientoClaseRepository seguimientoRepository,
            PlanDeClaseRepository planDeClaseRepository,
            CarreraRepository carreraRepository,
            AsignaturaRepository asignaturaRepository,
            SeaMateriaRepository seaMateriaRepository,
            SeaCarreraRepository seaCarreraRepository,
            ParametroConfiguracionService parametroService,
            SeguimientoAccionCarreraRepository accionCarreraRepository,
            ScuGrupoCatalogService grupoCatalogService) {
        this.seguimientoRepository = seguimientoRepository;
        this.planDeClaseRepository = planDeClaseRepository;
        this.carreraRepository = carreraRepository;
        this.asignaturaRepository = asignaturaRepository;
        this.seaMateriaRepository = seaMateriaRepository;
        this.seaCarreraRepository = seaCarreraRepository;
        this.parametroService = parametroService;
        this.accionCarreraRepository = accionCarreraRepository;
        this.grupoCatalogService = grupoCatalogService;
    }

    @Transactional(readOnly = true)
    public SemaforoCarreraResponse execute(
            String carreraCodigo,
            String gestionCodigo,
            Integer semanaCorteParam) {
        return execute(carreraCodigo, gestionCodigo, semanaCorteParam, null);
    }

    @Transactional(readOnly = true)
    public SemaforoCarreraResponse execute(
            String carreraCodigo,
            String gestionCodigo,
            Integer semanaCorteParam,
            Long requestedSedeId) {

        String cleanCarrera = (carreraCodigo != null && !carreraCodigo.isBlank())
                ? carreraCodigo.trim().toUpperCase()
                : "CARSIS";
        String cleanGestion = (gestionCodigo != null && !gestionCodigo.isBlank())
                ? gestionCodigo.trim()
                : "2-2026";
        int semanaCorte = (semanaCorteParam != null && semanaCorteParam > 0 && semanaCorteParam <= 20)
                ? semanaCorteParam
                : 13;

        String carreraNombre = resolveCarreraNombre(cleanCarrera);

        // 1. Load real follow-up aggregations + detailed rows for exact group/component matching
        List<MateriaSeguimientoAggregation> aggregations =
                this.seguimientoRepository.aggregateByCarrera(cleanCarrera);
        Map<String, MateriaSeguimientoAggregation> aggMap = new LinkedHashMap<>();
        if (aggregations != null) {
            for (MateriaSeguimientoAggregation a : aggregations) {
                if (a.getMateriaCodigo() != null) {
                    aggMap.put(a.getMateriaCodigo().trim().toUpperCase(), a);
                }
            }
        }

        List<SeguimientoClase> seguimientosDetalle = new ArrayList<>();
        for (String alias : ScuAccionCarreraService.resolveCarreraCodes(cleanCarrera)) {
            List<SeguimientoClase> found = this.seguimientoRepository.findByCarreraCodigoIgnoreCaseOrderByFechaEjecucionDesc(alias);
            if (found != null) seguimientosDetalle.addAll(found);
        }
        Map<String, List<SeguimientoClase>> seguimientosPorMateria = new LinkedHashMap<>();
        for (SeguimientoClase sc : seguimientosDetalle) {
            if (sc.getMateriaCodigo() != null) {
                seguimientosPorMateria
                        .computeIfAbsent(sc.getMateriaCodigo().trim().toUpperCase(), k -> new ArrayList<>())
                        .add(sc);
            }
        }

        // 2. Load real course/group/teacher units (supporting multi-teacher Theory vs Practice)
        List<GrupoDocenteCatalogItem> gruposCatalogo = resolveGruposCatalogo(
                cleanCarrera, cleanGestion, requestedSedeId, aggMap.keySet(), seguimientosPorMateria);

        // Merge any legacy MAT-* / syllabusCourseId records into their canonical SEA code
        Map<String, String> legacyAliases = ScuGrupoCatalogService.buildLegacyCodeAliasMap(gruposCatalogo);
        for (Map.Entry<String, String> e : legacyAliases.entrySet()) {
            String legacyCod = e.getKey();
            String canonicalCod = e.getValue();
            List<SeguimientoClase> legacySegs = seguimientosPorMateria.get(legacyCod);
            if (legacySegs != null && !legacySegs.isEmpty()) {
                seguimientosPorMateria.computeIfAbsent(canonicalCod, k -> new ArrayList<>()).addAll(legacySegs);
            }
            if (aggMap.containsKey(legacyCod) && !aggMap.containsKey(canonicalCod)) {
                aggMap.put(canonicalCod, aggMap.get(legacyCod));
            }
        }

        // 3. Global expected progress: (W_corte / 20.0) * 100%
        BigDecimal semanasTotal = new BigDecimal("20.00");
        BigDecimal avancePlaneado = BigDecimal.valueOf(semanaCorte)
                .divide(semanasTotal, 4, RoundingMode.HALF_UP)
                .multiply(new BigDecimal("100.00"))
                .setScale(2, RoundingMode.HALF_UP);

        // 4. Institutional parameters
        String sedeCodigoParam = !gruposCatalogo.isEmpty() ? gruposCatalogo.get(0).sedeCodigo() : null;
        ParametroConfiguracionDto params = this.parametroService.resolveEffectiveConfig(cleanCarrera, sedeCodigoParam);
        BigDecimal umbralVerde = (params != null && params.semaforoVerdePct() != null)
                ? params.semaforoVerdePct() : new BigDecimal("-10.00");
        BigDecimal umbralAmarillo = (params != null && params.semaforoAmarilloPct() != null)
                ? params.semaforoAmarilloPct() : new BigDecimal("-25.00");

        List<String> codigosCatalogo = gruposCatalogo.stream()
                .map(g -> g.materiaCodigo().toUpperCase())
                .distinct()
                .toList();
        Map<String, Long> planesPorCodigo = new HashMap<>();
        if (!codigosCatalogo.isEmpty()) {
            List<Object[]> grouped = this.planDeClaseRepository.countPlanesGroupedByCodigos(codigosCatalogo);
            if (grouped != null) {
                for (Object[] row : grouped) {
                    if (row != null && row.length >= 2 && row[0] != null && row[1] != null) {
                        planesPorCodigo.put(String.valueOf(row[0]).toUpperCase(), ((Number) row[1]).longValue());
                    }
                }
            }
        }

        Map<String, List<SeguimientoAccionCarrera>> accionesPorMateria = new HashMap<>();
        if (this.accionCarreraRepository != null) {
            List<String> careerAliases = ScuAccionCarreraService.resolveCarreraCodes(cleanCarrera);
            List<SeguimientoAccionCarrera> acciones = this.accionCarreraRepository
                    .findByCarreraCodigoInAndGestionCodigoOrderByCreadoEnDesc(careerAliases, cleanGestion);
            if (acciones != null) {
                for (SeguimientoAccionCarrera ac : acciones) {
                    if (ac.getMateriaCodigo() != null) {
                        accionesPorMateria
                                .computeIfAbsent(ac.getMateriaCodigo().trim().toUpperCase(), k -> new ArrayList<>())
                                .add(ac);
                    }
                }
            }
        }

        Map<String, Integer> sesionesPacPorMateriaYTipo = new HashMap<>();
        if (this.pacRepository != null && !codigosCatalogo.isEmpty()) {
            List<Object[]> pacCounts = this.pacRepository.countSesionesGroupedByMateriaAndType(codigosCatalogo);
            if (pacCounts != null) {
                for (Object[] row : pacCounts) {
                    if (row != null && row.length >= 3 && row[0] != null && row[1] != null && row[2] != null) {
                        String matKey = String.valueOf(row[0]).toUpperCase();
                        String typeKey = normalizePacTypeForComponent(String.valueOf(row[1]));
                        int countVal = ((Number) row[2]).intValue();
                        if (countVal > 0) {
                            sesionesPacPorMateriaYTipo.merge(matKey + "|" + typeKey, countVal, Math::max);
                        }
                    }
                }
            }
        }

        List<SemaforoMateriaDto> materiasDto = new ArrayList<>();
        int alDiaVerde = 0;
        int atencionAmarillo = 0;
        int criticoRojo = 0;
        int sinPlan = 0;
        BigDecimal sumaAvanceReal = BigDecimal.ZERO;

        for (GrupoDocenteCatalogItem g : gruposCatalogo) {
            String keyUpper = g.materiaCodigo().toUpperCase();
            List<SeguimientoClase> groupSegs = seguimientosPorMateria.getOrDefault(keyUpper, Collections.emptyList()).stream()
                    .filter(s -> ScuGrupoCatalogService.matchesSessionToGroup(
                            legacyAliases.getOrDefault(
                                    s.getMateriaCodigo() != null ? s.getMateriaCodigo().trim().toUpperCase() : "",
                                    s.getMateriaCodigo()),
                            s.getTipoClase() != null ? s.getTipoClase().name() : "TEORICA",
                            s.getComision(),
                            s.getDocenteCi(),
                            g))
                    .toList();

            MateriaSeguimientoAggregation agg = aggMap.get(keyUpper);
            long planesDb = planesPorCodigo.getOrDefault(keyUpper, 0L);
            String targetPacType = "PRACTICA".equalsIgnoreCase(g.tipoClase()) ? "PRACTICO" : "TEORICO";
            Integer plannedPacSessions = sesionesPacPorMateriaYTipo.get(keyUpper + "|" + targetPacType);
            if (plannedPacSessions == null) {
                plannedPacSessions = sesionesPacPorMateriaYTipo.get(keyUpper + "|TEORICO");
            }
            if (plannedPacSessions == null) {
                plannedPacSessions = sesionesPacPorMateriaYTipo.get(keyUpper + "|PRACTICO");
            }
            List<SeguimientoAccionCarrera> accionesMat = accionesPorMateria.getOrDefault(keyUpper, Collections.emptyList());

            SemaforoMateriaDto dto = calcularSemaforoGrupo(
                    g, avancePlaneado, agg, groupSegs, planesDb, plannedPacSessions, umbralVerde, umbralAmarillo, accionesMat);
            materiasDto.add(dto);

            if (dto.colorSemaforo() == ColorSemaforo.VERDE) alDiaVerde++;
            else if (dto.colorSemaforo() == ColorSemaforo.AMARILLO) atencionAmarillo++;
            else criticoRojo++;

            if (!dto.tienePlanClase()) sinPlan++;
            sumaAvanceReal = sumaAvanceReal.add(dto.avanceRealPorcentaje());
        }

        BigDecimal avanceRealPromedio = materiasDto.isEmpty()
                ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : sumaAvanceReal.divide(BigDecimal.valueOf(materiasDto.size()), 2, RoundingMode.HALF_UP);

        SemaforoKpisDto kpis = new SemaforoKpisDto(
                materiasDto.size(),
                alDiaVerde,
                atencionAmarillo,
                criticoRojo,
                sinPlan,
                avanceRealPromedio
        );

        return new SemaforoCarreraResponse(
                cleanCarrera,
                carreraNombre,
                cleanGestion,
                semanaCorte,
                avancePlaneado,
                kpis,
                materiasDto
        );
    }

    private SemaforoMateriaDto calcularSemaforoGrupo(
            GrupoDocenteCatalogItem g,
            BigDecimal planeado,
            MateriaSeguimientoAggregation agg,
            List<SeguimientoClase> groupSegs,
            long planesDb,
            Integer plannedPacSessions,
            BigDecimal umbralVerde,
            BigDecimal umbralAmarillo,
            List<SeguimientoAccionCarrera> accionesMat) {

        int nTotal = (plannedPacSessions != null && plannedPacSessions > 0) ? plannedPacSessions : 36;
        int totalSesionesRegistradas = 0;
        BigDecimal puntajeRealTotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        long countInicio = 0;
        long countDesarrollo = 0;
        long countCierre = 0;
        long countSaberes = 0;
        long countInstrumentos = 0;
        int sesionesConDificultad = 0;
        int temasFinalizadosCount = 0;
        int temasConPreguntasCount = 0;

        if (!groupSegs.isEmpty()) {
            totalSesionesRegistradas = groupSegs.size();
            double sumScore = 0.0;
            for (SeguimientoClase s : groupSegs) {
                sumScore += s.getCumplimientoScore() != null ? s.getCumplimientoScore().doubleValue() : 1.0;
                if (Boolean.TRUE.equals(s.getMomentoInicioCumplido())) countInicio++;
                if (Boolean.TRUE.equals(s.getMomentoDesarrolloCumplido())) countDesarrollo++;
                if (Boolean.TRUE.equals(s.getMomentoCierreCumplido())) countCierre++;
                if (!Boolean.FALSE.equals(s.getSaberesCumplidos())) countSaberes++;
                if (!Boolean.FALSE.equals(s.getInstrumentosCumplidos())) countInstrumentos++;
                if (s.getMotivoDificultad() != null && !s.getMotivoDificultad().isBlank()) sesionesConDificultad++;
                if (Boolean.TRUE.equals(s.getTemaFinalizado())) {
                    temasFinalizadosCount++;
                    if (s.tienePreguntasRegistradas()) {
                        temasConPreguntasCount++;
                    }
                }
            }
            puntajeRealTotal = BigDecimal.valueOf(sumScore).setScale(2, RoundingMode.HALF_UP);
        } else if (agg != null && g.totalGruposMateria() == 1) {
            totalSesionesRegistradas = agg.getTotalSesionesRegistradas() != null
                    ? agg.getTotalSesionesRegistradas().intValue() : 0;
            puntajeRealTotal = agg.getPuntajeTotal() != null
                    ? BigDecimal.valueOf(agg.getPuntajeTotal()).setScale(2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            countInicio = agg.getCountInicio() != null ? agg.getCountInicio() : 0;
            countDesarrollo = agg.getCountDesarrollo() != null ? agg.getCountDesarrollo() : 0;
            countCierre = agg.getCountCierre() != null ? agg.getCountCierre() : 0;
            countSaberes = agg.getCountSaberes() != null ? agg.getCountSaberes() : countDesarrollo;
            countInstrumentos = agg.getCountInstrumentos() != null ? agg.getCountInstrumentos() : countCierre;
            sesionesConDificultad = agg.getCountConDificultad() != null ? agg.getCountConDificultad().intValue() : 0;
            temasFinalizadosCount = agg.getCountTemasFinalizados() != null ? agg.getCountTemasFinalizados().intValue() : 0;
            temasConPreguntasCount = agg.getCountTemasConPreguntas() != null ? agg.getCountTemasConPreguntas().intValue() : 0;
        }

        boolean tienePlanClase = planesDb > 0;
        int totalPlanes = (int) planesDb;

        BigDecimal avanceReal = puntajeRealTotal
                .divide(BigDecimal.valueOf(nTotal), 4, RoundingMode.HALF_UP)
                .multiply(new BigDecimal("100.00"))
                .setScale(2, RoundingMode.HALF_UP);
        if (avanceReal.compareTo(new BigDecimal("100.00")) > 0) {
            avanceReal = new BigDecimal("100.00");
        }

        BigDecimal delta = avanceReal.subtract(planeado).setScale(2, RoundingMode.HALF_UP);

        ColorSemaforo color;
        String motivoAlerta;

        if (!tienePlanClase || totalPlanes == 0) {
            color = ColorSemaforo.ROJO;
            motivoAlerta = "Penalización crítica: Asignatura sin Plan de Clase registrado";
        } else if (delta.compareTo(umbralAmarillo) < 0) {
            color = ColorSemaforo.ROJO;
            motivoAlerta = String.format("Desfase grave (%s%%): retraso crítico en avance de contenidos (umbral %s%%)", delta, umbralAmarillo);
        } else if (delta.compareTo(umbralVerde) < 0) {
            color = ColorSemaforo.AMARILLO;
            motivoAlerta = String.format("Desfase moderado (%s%%): requiere reprogramación de contenidos (umbral %s%%)", delta, umbralVerde);
        } else {
            color = ColorSemaforo.VERDE;
            motivoAlerta = "Avance normal dentro del margen institucional tolerable";
        }

        BigDecimal inicioPct = calcPct(countInicio, totalSesionesRegistradas);
        BigDecimal desarrolloPct = calcPct(countDesarrollo, totalSesionesRegistradas);
        BigDecimal cierrePct = calcPct(countCierre, totalSesionesRegistradas);
        BigDecimal saberesPct = calcPct(countSaberes, totalSesionesRegistradas);
        BigDecimal instrumentosPct = calcPct(countInstrumentos, totalSesionesRegistradas);

        MomentosStatsDto momentos = new MomentosStatsDto(inicioPct, desarrolloPct, cierrePct, saberesPct, instrumentosPct);
        boolean escaladoReincidencia = accionesMat != null && accionesMat.stream()
                .anyMatch(a -> Boolean.TRUE.equals(a.getEscaladoDirAcademica()));
        int accionesCount = accionesMat != null ? accionesMat.size() : 0;

        String docenteCi = (g.docenteCi() != null && !g.docenteCi().isBlank())
                ? g.docenteCi()
                : (!groupSegs.isEmpty() ? groupSegs.get(0).getDocenteCi() : null);

        return SemaforoMateriaDto.builder()
                .materiaCodigo(g.materiaCodigo())
                .materiaNombre(g.materiaNombre())
                .semestre(g.semestre())
                .docenteCi(docenteCi)
                .docenteNombre(g.docenteNombre())
                .carreraCodigo(g.carreraCodigo())
                .tipoClase(g.tipoClase())
                .comision(g.comision())
                .campus(g.campus())
                .horario(g.horario())
                .multiDocenteMateria(g.multiDocenteMateria())
                .modoDocenciaMateria(g.modoDocenciaMateria())
                .tienePlanClase(tienePlanClase)
                .totalPlanesRegistrados(totalPlanes)
                .totalSesionesProgramadas(nTotal)
                .totalSesionesRegistradas(totalSesionesRegistradas)
                .puntajeRealTotal(puntajeRealTotal)
                .avancePlaneadoPorcentaje(planeado)
                .avanceRealPorcentaje(avanceReal)
                .diferenciaPorcentaje(delta)
                .colorSemaforo(color)
                .motivoAlerta(motivoAlerta)
                .momentosCumplimiento(momentos)
                .sesionesConDificultadCount(sesionesConDificultad)
                .accionesCarreraCount(accionesCount)
                .escaladoReincidencia(escaladoReincidencia)
                .temasFinalizadosCount(temasFinalizadosCount)
                .temasConPreguntasCount(temasConPreguntasCount)
                .build();
    }

    private List<GrupoDocenteCatalogItem> resolveGruposCatalogo(
            String carreraCodigo,
            String gestionCodigo,
            Long requestedSedeId,
            Set<String> codigosAggregados,
            Map<String, List<SeguimientoClase>> seguimientosPorMateria) {

        List<GrupoDocenteCatalogItem> list = new ArrayList<>();
        if (this.grupoCatalogService != null) {
            try {
                ReportScope scope = this.grupoCatalogService.resolveReportScope(requestedSedeId, carreraCodigo);
                list.addAll(this.grupoCatalogService.loadGroupsForScope(scope, carreraCodigo, gestionCodigo));
            } catch (Exception ignored) {
                list.addAll(this.grupoCatalogService.loadGroupsForScope(null, carreraCodigo, gestionCodigo));
            }
        } else {
            Map<String, GrupoDocenteCatalogItem> fallbackMap = new LinkedHashMap<>();
            List<String> candidateCodes = ScuAccionCarreraService.resolveCarreraCodes(carreraCodigo);
            for (String code : candidateCodes) {
                Optional<Carrera> carOpt = this.carreraRepository.findByCodigo(code);
                if (carOpt.isPresent()) {
                    for (Asignatura a : this.asignaturaRepository.findByCarreraId(carOpt.get().getId())) {
                        fallbackMap.putIfAbsent(a.getCodigo().toUpperCase(), new GrupoDocenteCatalogItem(
                                a.getCodigo().toUpperCase(), a.getNombre(),
                                a.getSemestre() != null ? a.getSemestre() : 1,
                                carreraCodigo, "CBB", "TA-01", "TEORICA", "TEORICA",
                                "", "Docente por asignar", "", "", "",
                                false, "UNICO_DOCENTE", 1, Collections.emptyList()
                        ));
                    }
                }
                if (this.seaCarreraRepository != null && this.seaMateriaRepository != null) {
                    List<SeaCarrera> seaCarreras = this.seaCarreraRepository.findByCodigo(code);
                    if (seaCarreras != null) {
                        for (SeaCarrera sc : seaCarreras) {
                            if (sc.getId() == null) continue;
                            List<SeaMateria> mats = this.seaMateriaRepository.findByCarreraId(sc.getId());
                            if (mats != null) {
                                for (SeaMateria sm : mats) {
                                    fallbackMap.putIfAbsent(sm.getCodigo().toUpperCase(), new GrupoDocenteCatalogItem(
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
                }
            }
            list.addAll(fallbackMap.values());
        }

        Set<String> existingCodes = new HashSet<>();
        for (GrupoDocenteCatalogItem g : list) {
            existingCodes.add(g.materiaCodigo().toUpperCase());
        }
        Map<String, String> legacyAliases = ScuGrupoCatalogService.buildLegacyCodeAliasMap(list);
        for (String cod : codigosAggregados) {
            String upper = cod.toUpperCase();
            String canonical = legacyAliases.getOrDefault(upper, upper);
            if (!existingCodes.contains(upper) && !existingCodes.contains(canonical)) {
                existingCodes.add(upper);
                list.add(new GrupoDocenteCatalogItem(
                        upper, "Asignatura " + upper, 1, carreraCodigo, "CBB",
                        "TA-01", "TEORICA", "TEORICA", "", "Docente Titular", "", "", "",
                        false, "UNICO_DOCENTE", 1, Collections.emptyList()
                ));
            }
        }
        return list;
    }

    private String normalizePacTypeForComponent(String rawType) {
        if (rawType == null) return "TEORICO";
        String up = rawType.trim().toUpperCase();
        if (up.contains("PRAC") || up.contains("LAB") || up.contains("TALL")) {
            return "PRACTICO";
        }
        return "TEORICO";
    }

    private BigDecimal calcPct(long count, int total) {
        if (total <= 0) return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        return BigDecimal.valueOf(count * 100.0 / total).setScale(2, RoundingMode.HALF_UP);
    }

    private String resolveCarreraNombre(String carreraCodigo) {
        for (String code : ScuAccionCarreraService.resolveCarreraCodes(carreraCodigo)) {
            Optional<Carrera> carreraOpt = this.carreraRepository.findByCodigo(code);
            if (carreraOpt.isPresent()) return carreraOpt.get().getNombre();
            if (this.seaCarreraRepository != null) {
                Optional<SeaCarrera> seaOpt = this.seaCarreraRepository.findFirstByCodigo(code);
                if (seaOpt.isPresent()) return seaOpt.get().getNombre();
            }
        }
        return "Carrera " + carreraCodigo;
    }
}
