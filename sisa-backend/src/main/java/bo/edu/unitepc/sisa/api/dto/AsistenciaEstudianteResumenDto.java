package bo.edu.unitepc.sisa.api.dto;

/**
 * Data transfer record representing cumulative semester attendance metrics and early-warning alerts for a single student.
 *
 * @author GentleAI SISA Architecture Team
 */
public record AsistenciaEstudianteResumenDto(
        String estudianteCodigo,
        String estudianteNombre,
        String carreraCodigo,
        String carreraNombre,
        int totalSesiones,
        int presentes,
        int faltas,
        int atrasos,
        int licencias,
        double porcentajeAsistencia,
        boolean cumpleNormativa80Pct,
        int faltasConsecutivas,
        boolean atrasosRecurrentes,
        String nivelAlerta,
        String motivoAlerta,
        int accionesCount
) {
    /**
     * Backwards-compatible constructor preserving existing callers and unit tests.
     */
    public AsistenciaEstudianteResumenDto(
            String estudianteCodigo,
            String estudianteNombre,
            String carreraCodigo,
            String carreraNombre,
            int totalSesiones,
            int presentes,
            int faltas,
            int atrasos,
            int licencias,
            double porcentajeAsistencia,
            boolean cumpleNormativa80Pct
    ) {
        this(
                estudianteCodigo,
                estudianteNombre,
                carreraCodigo,
                carreraNombre,
                totalSesiones,
                presentes,
                faltas,
                atrasos,
                licencias,
                porcentajeAsistencia,
                cumpleNormativa80Pct,
                0,
                atrasos >= 3,
                !cumpleNormativa80Pct ? "CRITICO" : (atrasos >= 3 ? "ATENCION" : "NORMAL"),
                !cumpleNormativa80Pct ? "Asistencia menor al mínimo reglamentario" : "",
                0
        );
    }
}
