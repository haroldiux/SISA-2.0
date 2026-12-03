package bo.edu.unitepc.sisa.api.dto;

import lombok.Builder;

import java.time.LocalDate;
import java.util.List;

/**
 * Career-level Student Attendance & Teacher Roll-Call Monitoring Report DTO.
 *
 * @author GentleAI SISA Architecture Team
 */
public record AsistenciaCarreraReporteDto(
        String carreraCodigo,
        String carreraNombre,
        String gestionCodigo,
        ParametroConfiguracionDto parametrosAplicados,
        AsistenciaCarreraKpisDto kpis,
        List<AlertaAsistenciaDocenteDto> alertasDocentes,
        List<AlertaEstudianteRiesgoDto> alertasEstudiantes,
        List<AsistenciaMateriaSupervisionDto> materias
) {

    public record AsistenciaCarreraKpisDto(
            int totalMaterias,
            int totalSesionesRegistradas,
            double porcentajeAsistenciaPromedio,
            int docentesConRetrasoCount,
            int estudiantesEnRiesgoCount,
            int materiasAlDiaCount,
            int alertasPreventivasCount,
            int atrasosRecurrentesCount
    ) {
        public AsistenciaCarreraKpisDto(
                int totalMaterias,
                int totalSesionesRegistradas,
                double porcentajeAsistenciaPromedio,
                int docentesConRetrasoCount,
                int estudiantesEnRiesgoCount,
                int materiasAlDiaCount) {
            this(totalMaterias, totalSesionesRegistradas, porcentajeAsistenciaPromedio,
                    docentesConRetrasoCount, estudiantesEnRiesgoCount, materiasAlDiaCount, 0, 0);
        }
    }

    public record AlertaAsistenciaDocenteDto(
            String materiaCodigo,
            String materiaNombre,
            String docenteNombre,
            LocalDate ultimaFechaSesion,
            int horasRetraso,
            int sesionesSinRegistrar,
            String nivelAlerta, // 'CRITICO', 'ADVERTENCIA'
            String mensaje,
            String tipoClase,
            String comision,
            String docenteCi
    ) {
        public AlertaAsistenciaDocenteDto(
                String materiaCodigo,
                String materiaNombre,
                String docenteNombre,
                LocalDate ultimaFechaSesion,
                int horasRetraso,
                int sesionesSinRegistrar,
                String nivelAlerta,
                String mensaje) {
            this(materiaCodigo, materiaNombre, docenteNombre, ultimaFechaSesion,
                    horasRetraso, sesionesSinRegistrar, nivelAlerta, mensaje,
                    null, null, null);
        }
    }

    public record AlertaEstudianteRiesgoDto(
            String estudianteCodigo,
            String estudianteNombre,
            String materiaCodigo,
            String materiaNombre,
            double porcentajeAsistencia,
            int faltasConsecutivas,
            String tipoRiesgo, // 'PORCENTAJE_CRITICO', 'FALTAS_CONSECUTIVAS', 'AMBOS', 'ATRASOS_RECURRENTES', 'PREVENTIVO'
            String mensaje,
            int atrasos,
            String nivelAlerta, // 'CRITICO', 'ATENCION'
            int accionesCount
    ) {
        public AlertaEstudianteRiesgoDto(
                String estudianteCodigo,
                String estudianteNombre,
                String materiaCodigo,
                String materiaNombre,
                double porcentajeAsistencia,
                int faltasConsecutivas,
                String tipoRiesgo,
                String mensaje) {
            this(estudianteCodigo, estudianteNombre, materiaCodigo, materiaNombre,
                    porcentajeAsistencia, faltasConsecutivas, tipoRiesgo, mensaje,
                    0, "CRITICO", 0);
        }
    }

    @Builder
    public record AsistenciaMateriaSupervisionDto(
            String materiaCodigo,
            String materiaNombre,
            Integer semestre,
            String docenteNombre,
            int totalSesionesRegistradas,
            LocalDate ultimaFechaRegistro,
            double porcentajeAsistencia,
            int estudiantesInscritos,
            int estudiantesEnRiesgoCount,
            String estadoNormativo, // 'AL_DIA', 'EN_OBSERVACION', 'CRITICO', 'SIN_REGISTRO'
            String estadoPlazo, // 'A_TIEMPO', 'PROXIMO_A_VENCER', 'VENCIDO', 'SIN_REGISTRO'
            String carreraCodigo,
            String tipoClase, // 'TEORICA', 'PRACTICA', 'LABORATORIO', 'CLINICA'
            String comision,  // 'TA-01', 'P-01', 'PL-01'
            String docenteCi,
            String campus,
            String horario,
            boolean multiDocenteMateria,
            String modoDocenciaMateria // 'UNICO_DOCENTE', 'MISMO_DOCENTE_TEO_PRAC', 'MULTI_DOCENTE_TEO_PRAC', 'VARIOS_DOCENTES_GRUPOS'
    ) {}
}
