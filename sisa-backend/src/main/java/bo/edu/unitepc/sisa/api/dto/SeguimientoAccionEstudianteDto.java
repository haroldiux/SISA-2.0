package bo.edu.unitepc.sisa.api.dto;

import java.time.OffsetDateTime;

/**
 * DTO representing an early-support student follow-up action.
 */
public record SeguimientoAccionEstudianteDto(
        Long id,
        String materiaCodigo,
        String materiaNombre,
        String carreraCodigo,
        String gestionCodigo,
        String estudianteCodigo,
        String estudianteNombre,
        String tipoAlerta,
        String tipoAccion,
        String detalle,
        String estado,
        String registradoPorUsername,
        String registradoPorNombre,
        String registradoPorRol,
        OffsetDateTime creadoEn,
        OffsetDateTime actualizadoEn
) {}
