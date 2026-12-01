package bo.edu.unitepc.sisa.api.dto;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * DTO representing a completed In-Situ Audit from SEA classroom supervision.
 */
public record AuditoriaInSituSeaDto(
        Long id,
        Long sedeId,
        String sedeCodigo,
        String campus,
        String aula,
        String seaGrupoId,
        String codigoGrupo,
        String tipoClase,
        String carreraCodigo,
        String materiaCodigo,
        String materiaNombre,
        String docenteCi,
        String docenteNombre,
        String horarioClase,
        Long accionCarreraId,
        String auditorUsername,
        String auditorNombre,
        OffsetDateTime fechaHoraAuditoria,
        boolean docentePresente,
        String puntualidad,
        boolean cumpleSaberes,
        boolean cumpleSecuencia,
        boolean cumpleInstrumentos,
        String concordanciaTema,
        String momentoObservado,
        List<String> recursosVerificados,
        int estudiantesPresentes,
        int estudiantesInscritos,
        String resultado,
        String hallazgos,
        String hashFirmaDigital
) {}
