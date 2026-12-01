package bo.edu.unitepc.sisa.api.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import java.util.List;

/**
 * Request payload for recording an In-Situ Audit performed by Academic Directorate.
 */
public record GuardarAuditoriaSeaRequest(
        Long sedeId,
        String sedeCodigo,
        @NotBlank String campus,
        String aula,
        String seaGrupoId,
        String codigoGrupo,
        String tipoClase,
        String carreraCodigo,
        String materiaCodigo,
        @NotBlank String materiaNombre,
        String docenteCi,
        @NotBlank String docenteNombre,
        String horarioClase,
        Long accionCarreraId,
        Boolean docentePresente,
        String puntualidad,
        Boolean cumpleSaberes,
        Boolean cumpleSecuencia,
        Boolean cumpleInstrumentos,
        String concordanciaTema,
        String momentoObservado,
        List<String> recursosVerificados,
        @Min(0) Integer estudiantesPresentes,
        @Min(0) Integer estudiantesInscritos,
        String resultado,
        String hallazgos
) {}
