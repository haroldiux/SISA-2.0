package bo.edu.unitepc.sisa.service.command;

import bo.edu.unitepc.sisa.api.request.ScuMomentoPedagogicoDto;
import bo.edu.unitepc.sisa.api.request.ScuPlanClaseDto;
import bo.edu.unitepc.sisa.api.request.ScuPlanClaseRequest;
import bo.edu.unitepc.sisa.api.response.ScuPlanClaseResponse;
import bo.edu.unitepc.sisa.domain.enums.EstadoPlanificacion;
import bo.edu.unitepc.sisa.domain.enums.TipoMomentoPedagogico;
import bo.edu.unitepc.sisa.domain.model.MomentoPedagogico;
import bo.edu.unitepc.sisa.domain.model.PlanDeClase;
import bo.edu.unitepc.sisa.domain.model.SesionMatriz7;
import bo.edu.unitepc.sisa.domain.repository.PlanDeClaseRepository;
import bo.edu.unitepc.sisa.domain.repository.SesionMatriz7Repository;
import bo.edu.unitepc.sisa.exception.ScuException;
import bo.edu.unitepc.sisa.exception.ScuPlanDurationMismatchException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Command for saving Plan de Clases with mandatory 3-moment duration arithmetic validation.
 *
 * @author GentleAI SISA Architecture Team
 */
@Service
public class ScuSavePlanClaseCmd {

    private final PlanDeClaseRepository planRepository;
    private final SesionMatriz7Repository sesionRepository;

    public ScuSavePlanClaseCmd(
            PlanDeClaseRepository planRepository,
            SesionMatriz7Repository sesionRepository) {
        this.planRepository = planRepository;
        this.sesionRepository = sesionRepository;
    }

    @Transactional
    public ScuPlanClaseResponse execute(ScuPlanClaseRequest request) {
        SesionMatriz7 sesion = null;
        if (request.getSesionId() != null) {
            sesion = this.sesionRepository.findById(request.getSesionId()).orElse(null);
            if (sesion == null) {
                int nro = request.getSesionId().intValue();
                sesion = this.sesionRepository.findAll().stream()
                        .filter(s -> s.getNroSesion() != null && s.getNroSesion() == nro)
                        .findFirst()
                        .orElse(null);
            }
        }
        if (sesion == null) {
            sesion = this.sesionRepository.findAll().stream().findFirst().orElse(null);
        }
        if (sesion == null) {
            throw new ScuException("SESION_NOT_FOUND", "Sesión Matriz 7 no encontrada: " + request.getSesionId(), HttpStatus.NOT_FOUND);
        }

        // Partition timed DB moments (INICIO/DESARROLLO/CIERRE) from untimed didactic sequence texts
        if (request.getMomentos() == null || request.getMomentos().isEmpty()) {
            throw new ScuPlanDurationMismatchException("El plan de clase debe contener los 3 momentos pedagógicos.");
        }

        Map<TipoMomentoPedagogico, ScuMomentoPedagogicoDto> timedMomentos = new LinkedHashMap<>();
        String secuenciaResultados = null;
        String secuenciaContenidos = null;
        Integer secuenciaResultadosDur = null;
        Integer secuenciaContenidosDur = null;
        boolean hasResultados = false;
        boolean hasContenidos = false;

        for (ScuMomentoPedagogicoDto m : request.getMomentos()) {
            if (m == null || m.getTipoMomento() == null) continue;
            TipoMomentoPedagogico rawTipo = m.getTipoMomento();
            if (rawTipo == TipoMomentoPedagogico.RESULTADOS_LOGROS) {
                hasResultados = true;
                secuenciaResultados = m.getActividadesDocente() != null ? m.getActividadesDocente().trim() : null;
                if (m.getDuracionMin() != null && m.getDuracionMin() >= 0) {
                    secuenciaResultadosDur = m.getDuracionMin();
                }
                continue;
            }
            if (rawTipo == TipoMomentoPedagogico.CONTENIDOS) {
                hasContenidos = true;
                secuenciaContenidos = m.getActividadesDocente() != null ? m.getActividadesDocente().trim() : null;
                if (m.getDuracionMin() != null && m.getDuracionMin() >= 0) {
                    secuenciaContenidosDur = m.getDuracionMin();
                }
                continue;
            }
            TipoMomentoPedagogico canonical = switch (rawTipo) {
                case INTRODUCCION, INICIO -> TipoMomentoPedagogico.INICIO;
                case CUERPO, DESARROLLO -> TipoMomentoPedagogico.DESARROLLO;
                case CONCLUSION, CIERRE -> TipoMomentoPedagogico.CIERRE;
                default -> null;
            };
            if (canonical != null && (!timedMomentos.containsKey(canonical) || rawTipo == canonical)) {
                timedMomentos.put(canonical, m);
            }
        }

        int extraDurs = (secuenciaResultadosDur != null ? secuenciaResultadosDur : 0)
                + (secuenciaContenidosDur != null ? secuenciaContenidosDur : 0);
        int totalMomentsDuration = timedMomentos.values().stream()
                .mapToInt(m -> (m.getDuracionMin() != null ? m.getDuracionMin() : 0))
                .sum() + extraDurs;

        if (totalMomentsDuration != request.getDuracionTotalMin()) {
            throw new ScuPlanDurationMismatchException(
                    "La sumatoria de los momentos pedagógicos (" + totalMomentsDuration +
                    " min) no coincide con la duración total de la clase (" + request.getDuracionTotalMin() + " min)."
            );
        }

        // Verify all 3 moments are represented: INICIO, DESARROLLO, CIERRE
        Set<TipoMomentoPedagogico> presentMoments = EnumSet.noneOf(TipoMomentoPedagogico.class);
        presentMoments.addAll(timedMomentos.keySet());
        if (!presentMoments.contains(TipoMomentoPedagogico.INICIO) ||
            !presentMoments.contains(TipoMomentoPedagogico.DESARROLLO) ||
            !presentMoments.contains(TipoMomentoPedagogico.CIERRE)) {
            throw new ScuPlanDurationMismatchException("El plan debe incluir obligatoriamente los momentos: INICIO, DESARROLLO y CIERRE.");
        }

        PlanDeClase plan = this.planRepository.findBySesionId(sesion.getId())
                .orElse(new PlanDeClase());

        Map<String, Object> prevMeta = plan.getMetadata();
        if (!hasResultados && prevMeta != null) {
            if (prevMeta.get("secuenciaResultados") instanceof String prevRes) secuenciaResultados = prevRes;
            if (prevMeta.get("secuenciaResultadosDur") instanceof Number prevResDur) secuenciaResultadosDur = prevResDur.intValue();
        }
        if (!hasContenidos && prevMeta != null) {
            if (prevMeta.get("secuenciaContenidos") instanceof String prevCont) secuenciaContenidos = prevCont;
            if (prevMeta.get("secuenciaContenidosDur") instanceof Number prevContDur) secuenciaContenidosDur = prevContDur.intValue();
        }

        plan.setSesion(sesion);
        plan.setEstado(EstadoPlanificacion.BORRADOR);
        plan.setDuracionTotalMin(request.getDuracionTotalMin());
        plan.setObjetivoSesion(request.getObjetivoSesion() != null ? request.getObjetivoSesion() : "Sesión pedagógica");
        plan.setRecursosDidacticos(request.getRecursosDidacticos() != null ? request.getRecursosDidacticos() : new java.util.ArrayList<>());
        plan.setPlanType(request.getTemplateType() != null ? request.getTemplateType() : "TEORICO");
        plan.setMetadata(buildMetadata(request, secuenciaResultados, secuenciaContenidos, secuenciaResultadosDur, secuenciaContenidosDur));
        plan.setActualizadoEn(OffsetDateTime.now());

        // Update momentos in place to preserve IDs and prevent uq_plan_momento unique constraint violations
        Map<TipoMomentoPedagogico, MomentoPedagogico> existingMap = plan.getMomentos().stream()
                .filter(m -> m.getTipoMomento() != null)
                .collect(Collectors.toMap(MomentoPedagogico::getTipoMomento, Function.identity(), (a, b) -> a));

        Set<TipoMomentoPedagogico> incomingTipos = EnumSet.noneOf(TipoMomentoPedagogico.class);

        for (Map.Entry<TipoMomentoPedagogico, ScuMomentoPedagogicoDto> entry : timedMomentos.entrySet()) {
            TipoMomentoPedagogico tipo = entry.getKey();
            ScuMomentoPedagogicoDto mDto = entry.getValue();
            incomingTipos.add(tipo);

            MomentoPedagogico m = existingMap.get(tipo);
            if (m == null) {
                m = new MomentoPedagogico();
                m.setTipoMomento(tipo);
                plan.addMomento(m);
            }
            m.setDuracionMin(mDto.getDuracionMin() != null && mDto.getDuracionMin() > 0 ? mDto.getDuracionMin() : 10);
            m.setActividadesDocente(mDto.getActividadesDocente() != null && !mDto.getActividadesDocente().isBlank()
                    ? mDto.getActividadesDocente().trim() : "Orientación y explicación del docente");
            m.setActividadesEstudiante(mDto.getActividadesEstudiante() != null && !mDto.getActividadesEstudiante().isBlank()
                    ? mDto.getActividadesEstudiante().trim() : "Participación activa y desarrollo de actividades");
            m.setIndicadorEvaluacion(mDto.getIndicadorEvaluacion() != null && !mDto.getIndicadorEvaluacion().isBlank()
                    ? mDto.getIndicadorEvaluacion().trim() : "Verificación de comprensión y logro de objetivos");
        }

        plan.getMomentos().removeIf(m -> !incomingTipos.contains(m.getTipoMomento()));

        PlanDeClase saved = this.planRepository.save(plan);
        return this._mapToResponse(saved);
    }

    @Transactional
    public int deletePlansForSesions(List<Long> sesionIds) {
        if (sesionIds == null || sesionIds.isEmpty()) {
            return 0;
        }
        return this.planRepository.deleteBySesionIdIn(sesionIds);
    }

    private Map<String, Object> buildMetadata(
            ScuPlanClaseRequest req,
            String secuenciaResultados,
            String secuenciaContenidos,
            Integer secuenciaResultadosDur,
            Integer secuenciaContenidosDur) {
        Map<String, Object> meta = new LinkedHashMap<>();
        putMeta(meta, "secuenciaResultados", secuenciaResultados);
        putMeta(meta, "secuenciaContenidos", secuenciaContenidos);
        if (secuenciaResultadosDur != null) meta.put("secuenciaResultadosDur", secuenciaResultadosDur);
        if (secuenciaContenidosDur != null) meta.put("secuenciaContenidosDur", secuenciaContenidosDur);
        putMeta(meta, "nombreHoja", req.getNombreHoja());
        putMeta(meta, "unidadTitulo", req.getUnidadTitulo());
        putMeta(meta, "contenidoTema", req.getContenidoTema());
        putMeta(meta, "nombreAsignatura", req.getNombreAsignatura());
        putMeta(meta, "carrera", req.getCarrera());
        putMeta(meta, "nombreDocente", req.getNombreDocente());
        putMeta(meta, "fecha", req.getFecha());
        putMeta(meta, "semestre", req.getSemestre());
        putMeta(meta, "elementoCompetencia", req.getElementoCompetencia());
        putMeta(meta, "logrosEsperados", req.getLogrosEsperados());
        putMeta(meta, "indicadoresLogro", req.getIndicadoresLogro());
        putMeta(meta, "saberConceptual", req.getSaberConceptual());
        putMeta(meta, "saberProcedimental", req.getSaberProcedimental());
        putMeta(meta, "saberActitudinal", req.getSaberActitudinal());
        putMeta(meta, "estrategiaEnsenanza", req.getEstrategiaEnsenanza());
        putMeta(meta, "estrategiaAprendizaje", req.getEstrategiaAprendizaje());
        putMeta(meta, "recursosEnsenanza", req.getRecursosEnsenanza());
        putMeta(meta, "evaluacionFormativaActividad", req.getEvaluacionFormativaActividad());
        putMeta(meta, "evaluacionFormativaInstrumento", req.getEvaluacionFormativaInstrumento());
        putMeta(meta, "evaluacionFormativaEvidencia", req.getEvaluacionFormativaEvidencia());
        putMeta(meta, "evaluacionSumativaActividad", req.getEvaluacionSumativaActividad());
        putMeta(meta, "evaluacionSumativaInstrumento", req.getEvaluacionSumativaInstrumento());
        putMeta(meta, "evaluacionSumativaEvidencia", req.getEvaluacionSumativaEvidencia());
        putMeta(meta, "tituloPractica", req.getTituloPractica());
        putMeta(meta, "fechaPractica", req.getFecha());
        putMeta(meta, "duracionPractica", req.getDuracionPractica());
        putMeta(meta, "ambiente", req.getAmbiente());
        putMeta(meta, "nroEstudiantes", req.getNroEstudiantes());
        putMeta(meta, "objetivoAprendizaje", req.getObjetivoAprendizaje());
        putMeta(meta, "resultadosBloom", req.getResultadosBloom());
        putMeta(meta, "preparacionMateriales", req.getPreparacionMateriales());
        putMeta(meta, "equipamiento", req.getEquipamiento());
        putMeta(meta, "equipo", req.getEquipo());

        if (req.getFasesMetodologicas() != null && !req.getFasesMetodologicas().isEmpty()) {
            List<Map<String, Object>> fasesList = new ArrayList<>();
            for (ScuPlanClaseDto.FaseMetodologicaDto f : req.getFasesMetodologicas()) {
                Map<String, Object> fm = new LinkedHashMap<>();
                fm.put("fase", f.getFase());
                fm.put("finalidad", f.getFinalidad());
                fm.put("actividadDocente", f.getActividadDocente());
                fm.put("actividadEstudiante", f.getActividadEstudiante());
                fm.put("duracionMin", f.getDuracionMin());
                fasesList.add(fm);
            }
            meta.put("fasesMetodologicas", fasesList);
        }
        if (req.getPasosDesarrollo() != null && !req.getPasosDesarrollo().isEmpty()) {
            List<Map<String, Object>> pasosList = new ArrayList<>();
            for (ScuPlanClaseDto.DesarrolloPasoDto dp : req.getPasosDesarrollo()) {
                Map<String, Object> pm = new LinkedHashMap<>();
                pm.put("pasoNro", dp.getPasoNro());
                pm.put("faseComun", dp.getFaseComun());
                pm.put("tiempoMin", dp.getTiempoMin());
                pm.put("actividad", dp.getActividad());
                pm.put("recursos", dp.getRecursos());
                pm.put("otraInformacion", dp.getOtraInformacion());
                pasosList.add(pm);
            }
            meta.put("pasosDesarrollo", pasosList);
        }
        return meta;
    }

    private void putMeta(Map<String, Object> target, String key, String value) {
        if (value != null && !value.isBlank()) {
            target.put(key, value.trim());
        }
    }

    private ScuPlanClaseResponse _mapToResponse(PlanDeClase p) {
        List<ScuMomentoPedagogicoDto> mDtos = p.getMomentos().stream()
                .map(m -> ScuMomentoPedagogicoDto.builder()
                        .id(m.getId())
                        .tipoMomento(m.getTipoMomento())
                        .duracionMin(m.getDuracionMin())
                        .actividadesDocente(m.getActividadesDocente())
                        .actividadesEstudiante(m.getActividadesEstudiante())
                        .indicadorEvaluacion(m.getIndicadorEvaluacion())
                        .build())
                .collect(Collectors.toList());

        return ScuPlanClaseResponse.builder()
                .id(p.getId())
                .sesionId(p.getSesion().getId())
                .semana(p.getSesion().getSemana())
                .nroSesion(p.getSesion().getNroSesion())
                .unidadTematica(p.getSesion().getUnidadTematica())
                .estado(p.getEstado())
                .duracionTotalMin(p.getDuracionTotalMin())
                .objetivoSesion(p.getObjetivoSesion())
                .recursosDidacticos(p.getRecursosDidacticos())
                .momentos(mDtos)
                .creadoEn(p.getCreadoEn())
                .actualizadoEn(p.getActualizadoEn())
                .build();
    }
}
