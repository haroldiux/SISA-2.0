package bo.edu.unitepc.sisa.api.request;

import jakarta.validation.constraints.NotBlank;

import java.time.LocalDate;

/**
 * Payload for recording a Career Director action or recurrence escalation against a subject/teacher.
 */
public record GuardarAccionCarreraRequest(
        @NotBlank String carreraCodigo,
        @NotBlank String materiaCodigo,
        String materiaNombre,
        String docenteCi,
        String docenteNombre,
        String gestionCodigo,
        @NotBlank String tipoAccion,
        String severidad,
        @NotBlank String motivoResumen,
        @NotBlank String detalle,
        Boolean escaladoDirAcademica,
        LocalDate fechaCompromiso
) {}
