package bo.edu.unitepc.sisa.api.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * DTO representing a Career Director follow-up action or escalation to Academic Directorate.
 */
public record SeguimientoAccionCarreraDto(
        Long id,
        String carreraCodigo,
        String materiaCodigo,
        String materiaNombre,
        String docenteCi,
        String docenteNombre,
        Long sedeId,
        String gestionCodigo,
        String tipoAccion,
        String severidad,
        String motivoResumen,
        String detalle,
        String estado,
        boolean escaladoDirAcademica,
        LocalDate fechaCompromiso,
        String respuestaSeguimiento,
        String registradoPorUsername,
        String registradoPorNombre,
        String registradoPorRol,
        OffsetDateTime creadoEn,
        OffsetDateTime actualizadoEn
) {}
