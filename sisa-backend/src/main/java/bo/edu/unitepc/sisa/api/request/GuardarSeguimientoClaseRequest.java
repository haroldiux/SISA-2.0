package bo.edu.unitepc.sisa.api.request;

import bo.edu.unitepc.sisa.domain.enums.EstadoCumplimientoTema;
import bo.edu.unitepc.sisa.domain.enums.TipoSesion;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.util.List;

/**
 * Request payload for saving or updating didactical class tracking in classroom.
 *
 * @author GentleAI SISA Architecture Team
 */
public record GuardarSeguimientoClaseRequest(
        Long sesionMatriz7Id,
        @NotBlank String materiaCodigo,
        String carreraCodigo,
        @NotBlank String docenteCi,
        @NotNull LocalDate fechaEjecucion,
        @NotNull TipoSesion tipoClase,
        @NotBlank String comision,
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
        @NotNull EstadoCumplimientoTema estadoCumplimiento,
        String observacionesDocente,
        Boolean saberesCumplidos,
        Boolean instrumentosCumplidos,
        String motivoDificultad,
        Boolean interaccionSocial,
        Boolean internacionalizacion,
        Boolean investigacion,
        Boolean temaFinalizado,
        String unidadFinalizada,
        String preguntasTexto,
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
    /**
     * Backwards-compatible constructor preserving existing callers and tests (21 args).
     */
    public GuardarSeguimientoClaseRequest(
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
            String observacionesDocente
    ) {
        this(
                sesionMatriz7Id, materiaCodigo, carreraCodigo, docenteCi, fechaEjecucion,
                tipoClase, comision, temaOficial, temaEjecutado, recursosPlanificados,
                recursosUtilizados, momentoInicioCumplido, momentoDesarrolloCumplido,
                momentoCierreCumplido, secuenciaIntroduccion, secuenciaResultados,
                secuenciaContenidos, secuenciaCuerpo, secuenciaCierre, estadoCumplimiento,
                observacionesDocente, Boolean.TRUE, Boolean.TRUE, null,
                Boolean.FALSE, Boolean.FALSE, Boolean.FALSE,
                Boolean.FALSE, null, null,
                null, null, null, null,
                Boolean.FALSE, null, null, null, null, null
        );
    }

    /**
     * Backwards-compatible constructor preserving 24-arg callers without cross-cutting focus axes.
     */
    public GuardarSeguimientoClaseRequest(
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
            String observacionesDocente,
            Boolean saberesCumplidos,
            Boolean instrumentosCumplidos,
            String motivoDificultad
    ) {
        this(
                sesionMatriz7Id, materiaCodigo, carreraCodigo, docenteCi, fechaEjecucion,
                tipoClase, comision, temaOficial, temaEjecutado, recursosPlanificados,
                recursosUtilizados, momentoInicioCumplido, momentoDesarrolloCumplido,
                momentoCierreCumplido, secuenciaIntroduccion, secuenciaResultados,
                secuenciaContenidos, secuenciaCuerpo, secuenciaCierre, estadoCumplimiento,
                observacionesDocente, saberesCumplidos, instrumentosCumplidos, motivoDificultad,
                Boolean.FALSE, Boolean.FALSE, Boolean.FALSE,
                Boolean.FALSE, null, null,
                null, null, null, null,
                Boolean.FALSE, null, null, null, null, null
        );
    }

    /**
     * Backwards-compatible constructor preserving 27-arg callers without finished-topic question fields.
     */
    public GuardarSeguimientoClaseRequest(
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
            String observacionesDocente,
            Boolean saberesCumplidos,
            Boolean instrumentosCumplidos,
            String motivoDificultad,
            Boolean interaccionSocial,
            Boolean internacionalizacion,
            Boolean investigacion
    ) {
        this(
                sesionMatriz7Id, materiaCodigo, carreraCodigo, docenteCi, fechaEjecucion,
                tipoClase, comision, temaOficial, temaEjecutado, recursosPlanificados,
                recursosUtilizados, momentoInicioCumplido, momentoDesarrolloCumplido,
                momentoCierreCumplido, secuenciaIntroduccion, secuenciaResultados,
                secuenciaContenidos, secuenciaCuerpo, secuenciaCierre, estadoCumplimiento,
                observacionesDocente, saberesCumplidos, instrumentosCumplidos, motivoDificultad,
                interaccionSocial, internacionalizacion, investigacion,
                Boolean.FALSE, null, null,
                null, null, null, null,
                Boolean.FALSE, null, null, null, null, null
        );
    }

    /**
     * Backwards-compatible constructor preserving 30-arg callers without checklist detail and reposicion fields.
     */
    public GuardarSeguimientoClaseRequest(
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
            String observacionesDocente,
            Boolean saberesCumplidos,
            Boolean instrumentosCumplidos,
            String motivoDificultad,
            Boolean interaccionSocial,
            Boolean internacionalizacion,
            Boolean investigacion,
            Boolean temaFinalizado,
            String unidadFinalizada,
            String preguntasTexto
    ) {
        this(
                sesionMatriz7Id, materiaCodigo, carreraCodigo, docenteCi, fechaEjecucion,
                tipoClase, comision, temaOficial, temaEjecutado, recursosPlanificados,
                recursosUtilizados, momentoInicioCumplido, momentoDesarrolloCumplido,
                momentoCierreCumplido, secuenciaIntroduccion, secuenciaResultados,
                secuenciaContenidos, secuenciaCuerpo, secuenciaCierre, estadoCumplimiento,
                observacionesDocente, saberesCumplidos, instrumentosCumplidos, motivoDificultad,
                interaccionSocial, internacionalizacion, investigacion,
                temaFinalizado, unidadFinalizada, preguntasTexto,
                null, null, null, null,
                Boolean.FALSE, null, null, null, null, null
        );
    }
}
