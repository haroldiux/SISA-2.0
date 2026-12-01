package bo.edu.unitepc.sisa.api.request;

import jakarta.validation.constraints.NotBlank;

/**
 * Payload for recording an early-support or follow-up action for a student at attendance risk.
 */
public record GuardarAccionEstudiantilRequest(
        @NotBlank String materiaCodigo,
        String materiaNombre,
        String carreraCodigo,
        String gestionCodigo,
        @NotBlank String estudianteCodigo,
        @NotBlank String estudianteNombre,
        String tipoAlerta,
        @NotBlank String tipoAccion,
        @NotBlank String detalle,
        String estado
) {}
