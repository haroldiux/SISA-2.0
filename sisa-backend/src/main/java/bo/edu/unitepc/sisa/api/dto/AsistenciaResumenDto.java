package bo.edu.unitepc.sisa.api.dto;

import java.util.List;

/**
 * Data transfer record representing cumulative semester attendance metrics and early alerts for a course.
 *
 * @author GentleAI SISA Architecture Team
 */
public record AsistenciaResumenDto(
        String materiaCodigo,
        String materiaNombre,
        String gestionCodigo,
        int totalSesionesRegistradas,
        int totalEstudiantesInscritos,
        double porcentajeAsistenciaGlobal,
        int estudiantesEnRiesgoCount,
        int estudiantesEnAlertaTempranaCount,
        int estudiantesAtrasosRecurrentesCount,
        List<AsistenciaEstudianteResumenDto> estudiantesResumen
) {
    /**
     * Backwards-compatible constructor preserving existing callers and unit tests.
     */
    public AsistenciaResumenDto(
            String materiaCodigo,
            String materiaNombre,
            String gestionCodigo,
            int totalSesionesRegistradas,
            int totalEstudiantesInscritos,
            double porcentajeAsistenciaGlobal,
            int estudiantesEnRiesgoCount,
            List<AsistenciaEstudianteResumenDto> estudiantesResumen
    ) {
        this(
                materiaCodigo,
                materiaNombre,
                gestionCodigo,
                totalSesionesRegistradas,
                totalEstudiantesInscritos,
                porcentajeAsistenciaGlobal,
                estudiantesEnRiesgoCount,
                0,
                0,
                estudiantesResumen
        );
    }
}
