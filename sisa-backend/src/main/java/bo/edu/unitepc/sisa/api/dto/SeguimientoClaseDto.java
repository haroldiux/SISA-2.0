package bo.edu.unitepc.sisa.api.dto;

import bo.edu.unitepc.sisa.domain.enums.EstadoCumplimientoTema;
import bo.edu.unitepc.sisa.domain.enums.TipoSesion;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Canonical Data Transfer Object for SeguimientoClase entity.
 *
 * @author GentleAI SISA Architecture Team
 */
public record SeguimientoClaseDto(
        Long id,
        Long sesionMatriz7Id,
        String materiaCodigo,
        String carreraCodigo,
        String docenteCi,
        LocalDate fechaEjecucion,
        TipoSesion tipoClase,
        String comision,
        String temaOficial,
        String temaEjecutado,
        List<String> recursosPlanificados,
        List<String> recursosUtilizados,
        Boolean momentoInicioCumplido,
        Boolean momentoDesarrolloCumplido,
        Boolean momentoCierreCumplido,
        Boolean secuenciaIntroduccion,
        Boolean secuenciaResultados,
        Boolean secuenciaContenidos,
        Boolean secuenciaCuerpo,
        Boolean secuenciaCierre,
        EstadoCumplimientoTema estadoCumplimiento,
        BigDecimal cumplimientoScore,
        String observacionesDocente,
        String planClaseEstadoActualizado,
        OffsetDateTime creadoEn,
        OffsetDateTime actualizadoEn,
        Boolean saberesCumplidos,
        Boolean instrumentosCumplidos,
        String motivoDificultad,
        Boolean interaccionSocial,
        Boolean internacionalizacion,
        Boolean investigacion,
        Boolean temaFinalizado,
        String unidadFinalizada,
        String preguntasTexto,
        String preguntasArchivoNombre,
        String preguntasArchivoTipo,
        Long preguntasArchivoTamano,
        OffsetDateTime preguntasSubidasEn,
        Boolean preguntasCompletas,
        List<String> saberesPlanificados,
        List<String> saberesCumplidosDetalle,
        List<String> instrumentosPlanificados,
        List<String> instrumentosCumplidosDetalle,
        Boolean esReposicion,
        Long seguimientoOrigenId,
        Integer sesionOrigenNumero,
        String estadoReposicion,
        String aulaReposicion,
        String horarioReposicion
) {
    public SeguimientoClaseDto(
            Long id, Long sesionMatriz7Id, String materiaCodigo, String carreraCodigo,
            String docenteCi, LocalDate fechaEjecucion, TipoSesion tipoClase, String comision,
            String temaOficial, String temaEjecutado, List<String> recursosPlanificados,
            List<String> recursosUtilizados, Boolean momentoInicioCumplido,
            Boolean momentoDesarrolloCumplido, Boolean momentoCierreCumplido,
            Boolean secuenciaIntroduccion, Boolean secuenciaResultados,
            Boolean secuenciaContenidos, Boolean secuenciaCuerpo, Boolean secuenciaCierre,
            EstadoCumplimientoTema estadoCumplimiento, BigDecimal cumplimientoScore,
            String observacionesDocente, String planClaseEstadoActualizado,
            OffsetDateTime creadoEn, OffsetDateTime actualizadoEn
    ) {
        this(
                id, sesionMatriz7Id, materiaCodigo, carreraCodigo, docenteCi, fechaEjecucion,
                tipoClase, comision, temaOficial, temaEjecutado, recursosPlanificados,
                recursosUtilizados, momentoInicioCumplido, momentoDesarrolloCumplido,
                momentoCierreCumplido, secuenciaIntroduccion, secuenciaResultados,
                secuenciaContenidos, secuenciaCuerpo, secuenciaCierre, estadoCumplimiento,
                cumplimientoScore, observacionesDocente, planClaseEstadoActualizado,
                creadoEn, actualizadoEn, Boolean.TRUE, Boolean.TRUE, null,
                Boolean.FALSE, Boolean.FALSE, Boolean.FALSE,
                Boolean.FALSE, null, null, null, null, null, null, Boolean.FALSE,
                List.of(), List.of(), List.of(), List.of(),
                Boolean.FALSE, null, null, "NO_APLICA", null, null
        );
    }

    public SeguimientoClaseDto(
            Long id, Long sesionMatriz7Id, String materiaCodigo, String carreraCodigo,
            String docenteCi, LocalDate fechaEjecucion, TipoSesion tipoClase, String comision,
            String temaOficial, String temaEjecutado, List<String> recursosPlanificados,
            List<String> recursosUtilizados, Boolean momentoInicioCumplido,
            Boolean momentoDesarrolloCumplido, Boolean momentoCierreCumplido,
            Boolean secuenciaIntroduccion, Boolean secuenciaResultados,
            Boolean secuenciaContenidos, Boolean secuenciaCuerpo, Boolean secuenciaCierre,
            EstadoCumplimientoTema estadoCumplimiento, BigDecimal cumplimientoScore,
            String observacionesDocente, String planClaseEstadoActualizado,
            OffsetDateTime creadoEn, OffsetDateTime actualizadoEn,
            Boolean saberesCumplidos, Boolean instrumentosCumplidos, String motivoDificultad
    ) {
        this(
                id, sesionMatriz7Id, materiaCodigo, carreraCodigo, docenteCi, fechaEjecucion,
                tipoClase, comision, temaOficial, temaEjecutado, recursosPlanificados,
                recursosUtilizados, momentoInicioCumplido, momentoDesarrolloCumplido,
                momentoCierreCumplido, secuenciaIntroduccion, secuenciaResultados,
                secuenciaContenidos, secuenciaCuerpo, secuenciaCierre, estadoCumplimiento,
                cumplimientoScore, observacionesDocente, planClaseEstadoActualizado,
                creadoEn, actualizadoEn, saberesCumplidos, instrumentosCumplidos, motivoDificultad,
                Boolean.FALSE, Boolean.FALSE, Boolean.FALSE,
                Boolean.FALSE, null, null, null, null, null, null, Boolean.FALSE,
                List.of(), List.of(), List.of(), List.of(),
                Boolean.FALSE, null, null, "NO_APLICA", null, null
        );
    }

    public SeguimientoClaseDto(
            Long id, Long sesionMatriz7Id, String materiaCodigo, String carreraCodigo,
            String docenteCi, LocalDate fechaEjecucion, TipoSesion tipoClase, String comision,
            String temaOficial, String temaEjecutado, List<String> recursosPlanificados,
            List<String> recursosUtilizados, Boolean momentoInicioCumplido,
            Boolean momentoDesarrolloCumplido, Boolean momentoCierreCumplido,
            Boolean secuenciaIntroduccion, Boolean secuenciaResultados,
            Boolean secuenciaContenidos, Boolean secuenciaCuerpo, Boolean secuenciaCierre,
            EstadoCumplimientoTema estadoCumplimiento, BigDecimal cumplimientoScore,
            String observacionesDocente, String planClaseEstadoActualizado,
            OffsetDateTime creadoEn, OffsetDateTime actualizadoEn,
            Boolean saberesCumplidos, Boolean instrumentosCumplidos, String motivoDificultad,
            Boolean interaccionSocial, Boolean internacionalizacion, Boolean investigacion
    ) {
        this(
                id, sesionMatriz7Id, materiaCodigo, carreraCodigo, docenteCi, fechaEjecucion,
                tipoClase, comision, temaOficial, temaEjecutado, recursosPlanificados,
                recursosUtilizados, momentoInicioCumplido, momentoDesarrolloCumplido,
                momentoCierreCumplido, secuenciaIntroduccion, secuenciaResultados,
                secuenciaContenidos, secuenciaCuerpo, secuenciaCierre, estadoCumplimiento,
                cumplimientoScore, observacionesDocente, planClaseEstadoActualizado,
                creadoEn, actualizadoEn, saberesCumplidos, instrumentosCumplidos, motivoDificultad,
                interaccionSocial, internacionalizacion, investigacion,
                Boolean.FALSE, null, null, null, null, null, null, Boolean.FALSE,
                List.of(), List.of(), List.of(), List.of(),
                Boolean.FALSE, null, null, "NO_APLICA", null, null
        );
    }
}
