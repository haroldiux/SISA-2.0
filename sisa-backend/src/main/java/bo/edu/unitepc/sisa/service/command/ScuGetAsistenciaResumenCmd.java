package bo.edu.unitepc.sisa.service.command;

import bo.edu.unitepc.sisa.api.dto.AsistenciaEstudianteResumenDto;
import bo.edu.unitepc.sisa.api.dto.AsistenciaResumenDto;
import bo.edu.unitepc.sisa.domain.enums.EstadoAsistencia;
import bo.edu.unitepc.sisa.domain.model.AsistenciaEstudiante;
import bo.edu.unitepc.sisa.domain.model.AsistenciaSesion;
import bo.edu.unitepc.sisa.domain.model.SeguimientoAccionEstudiante;
import bo.edu.unitepc.sisa.domain.repository.AsistenciaEstudianteRepository;
import bo.edu.unitepc.sisa.domain.repository.AsistenciaSesionRepository;
import bo.edu.unitepc.sisa.domain.repository.SeguimientoAccionEstudianteRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Command for calculating cumulative semester attendance statistics and the UNITEPC 80% rule compliance.
 *
 * @author GentleAI SISA Architecture Team
 */
@Service
public class ScuGetAsistenciaResumenCmd {

    private final AsistenciaSesionRepository sesionRepository;
    private final AsistenciaEstudianteRepository estudianteRepository;
    private final bo.edu.unitepc.sisa.service.ParametroConfiguracionService parametroService;
    private final SeguimientoAccionEstudianteRepository accionRepository;

    public ScuGetAsistenciaResumenCmd(
            AsistenciaSesionRepository sesionRepository,
            AsistenciaEstudianteRepository estudianteRepository,
            bo.edu.unitepc.sisa.service.ParametroConfiguracionService parametroService) {
        this(sesionRepository, estudianteRepository, parametroService, null);
    }

    @Autowired
    public ScuGetAsistenciaResumenCmd(
            AsistenciaSesionRepository sesionRepository,
            AsistenciaEstudianteRepository estudianteRepository,
            bo.edu.unitepc.sisa.service.ParametroConfiguracionService parametroService,
            SeguimientoAccionEstudianteRepository accionRepository) {
        this.sesionRepository = sesionRepository;
        this.estudianteRepository = estudianteRepository;
        this.parametroService = parametroService;
        this.accionRepository = accionRepository;
    }

    @Transactional(readOnly = true)
    public AsistenciaResumenDto execute(String materiaCodigo, String gestionCodigo) {
        String cleanMateria = materiaCodigo != null ? materiaCodigo.trim() : "";
        String cleanGestion = (gestionCodigo != null && !gestionCodigo.isBlank()) ? gestionCodigo.trim() : "2-2026";

        List<AsistenciaSesion> sesiones = this.sesionRepository
                .findByMateriaCodigoAndGestionCodigoOrderByFechaDesc(cleanMateria, cleanGestion);

        int totalSesionesRegistradas = sesiones.size();
        String materiaNombre = sesiones.isEmpty() ? cleanMateria : sesiones.get(0).getMateriaNombre();

        List<AsistenciaEstudiante> todasMarcas = this.estudianteRepository
                .findByMateriaAndGestion(cleanMateria, cleanGestion);

        Map<String, Long> accionesPorEstudiante = (this.accionRepository != null)
                ? this.accionRepository.findByMateriaCodigoAndGestionCodigoOrderByCreadoEnDesc(cleanMateria, cleanGestion)
                .stream()
                .collect(Collectors.groupingBy(SeguimientoAccionEstudiante::getEstudianteCodigo, Collectors.counting()))
                : Collections.emptyMap();

        // Group marks by estudianteCodigo
        Map<String, List<AsistenciaEstudiante>> marcasPorEstudiante = todasMarcas.stream()
                .collect(Collectors.groupingBy(AsistenciaEstudiante::getEstudianteCodigo, LinkedHashMap::new, Collectors.toList()));

        Map<String, bo.edu.unitepc.sisa.api.dto.ParametroConfiguracionDto> paramsCache = new HashMap<>();
        List<AsistenciaEstudianteResumenDto> estudiantesResumen = new ArrayList<>();

        for (Map.Entry<String, List<AsistenciaEstudiante>> entry : marcasPorEstudiante.entrySet()) {
            String codEst = entry.getKey();
            List<AsistenciaEstudiante> marks = sortChronologically(entry.getValue());

            String nombre = marks.get(0).getEstudianteNombre();
            String carreraCod = marks.get(0).getCarreraCodigo();
            String carreraNom = marks.get(0).getCarreraNombre();

            int presentes = 0;
            int faltas = 0;
            int atrasos = 0;
            int licencias = 0;

            for (AsistenciaEstudiante m : marks) {
                if (m.getEstado() == EstadoAsistencia.PRESENTE) {
                    presentes++;
                } else if (m.getEstado() == EstadoAsistencia.FALTA) {
                    faltas++;
                } else if (m.getEstado() == EstadoAsistencia.ATRASO) {
                    atrasos++;
                } else if (m.getEstado() == EstadoAsistencia.LICENCIA) {
                    licencias++;
                }
            }

            int faltasConsecutivas = countTrailingAbsences(marks);
            boolean atrasosRecurrentes = atrasos >= 3;

            int totalSesionesEval = Math.max(totalSesionesRegistradas, marks.size());
            double weightedPoints = presentes + (0.5 * atrasos) + licencias;
            double porcentaje = totalSesionesEval > 0
                    ? BigDecimal.valueOf((weightedPoints / totalSesionesEval) * 100.0)
                    .setScale(2, RoundingMode.HALF_UP).doubleValue()
                    : 100.0;

            String cacheKey = carreraCod != null ? carreraCod : "";
            bo.edu.unitepc.sisa.api.dto.ParametroConfiguracionDto params = paramsCache.computeIfAbsent(
                    cacheKey, k -> this.parametroService.resolveEffectiveConfig(carreraCod, null));
            double umbralMinimo = (params != null && params.asistenciaMinimaPct() != null)
                    ? params.asistenciaMinimaPct().doubleValue() : 80.0;
            double umbralAlerta = (params != null && params.asistenciaAlertaPct() != null)
                    ? params.asistenciaAlertaPct().doubleValue() : Math.min(95.0, umbralMinimo + 5.0);
            int umbralFaltasConsec = (params != null && params.faltasConsecutivasAlerta() != null)
                    ? params.faltasConsecutivasAlerta() : 3;

            boolean cumple80 = porcentaje >= umbralMinimo;
            String nivelAlerta = resolveAlertLevel(
                    cumple80, porcentaje, umbralAlerta, faltas, faltasConsecutivas, umbralFaltasConsec, atrasos);
            String motivoAlerta = buildAlertReason(
                    cumple80, porcentaje, umbralMinimo, umbralAlerta, faltas, faltasConsecutivas, umbralFaltasConsec, atrasos);
            int accionesCount = accionesPorEstudiante.getOrDefault(codEst, 0L).intValue();

            estudiantesResumen.add(new AsistenciaEstudianteResumenDto(
                    codEst,
                    nombre,
                    carreraCod,
                    carreraNom,
                    totalSesionesEval,
                    presentes,
                    faltas,
                    atrasos,
                    licencias,
                    porcentaje,
                    cumple80,
                    faltasConsecutivas,
                    atrasosRecurrentes,
                    nivelAlerta,
                    motivoAlerta,
                    accionesCount
            ));
        }

        estudiantesResumen.sort(Comparator.comparing(AsistenciaEstudianteResumenDto::estudianteNombre, String.CASE_INSENSITIVE_ORDER));

        int totalEstudiantesInscritos = estudiantesResumen.size();
        long enRiesgo = estudiantesResumen.stream().filter(e -> !e.cumpleNormativa80Pct()).count();
        long enAlertaTemprana = estudiantesResumen.stream().filter(e -> !"NORMAL".equals(e.nivelAlerta())).count();
        long atrasosRecurrentesCount = estudiantesResumen.stream().filter(AsistenciaEstudianteResumenDto::atrasosRecurrentes).count();

        double porcentajeGlobal = estudiantesResumen.isEmpty() ? 100.0 :
                BigDecimal.valueOf(estudiantesResumen.stream().mapToDouble(AsistenciaEstudianteResumenDto::porcentajeAsistencia).average().orElse(100.0))
                        .setScale(2, RoundingMode.HALF_UP).doubleValue();

        return new AsistenciaResumenDto(
                cleanMateria,
                materiaNombre,
                cleanGestion,
                totalSesionesRegistradas,
                totalEstudiantesInscritos,
                porcentajeGlobal,
                (int) enRiesgo,
                (int) enAlertaTemprana,
                (int) atrasosRecurrentesCount,
                estudiantesResumen
        );
    }

    private List<AsistenciaEstudiante> sortChronologically(List<AsistenciaEstudiante> rawMarks) {
        if (rawMarks == null || rawMarks.size() <= 1) {
            return rawMarks != null ? rawMarks : Collections.emptyList();
        }
        List<AsistenciaEstudiante> copy = new ArrayList<>(rawMarks);
        copy.sort((a, b) -> {
            java.time.LocalDate fa = (a.getSesion() != null) ? a.getSesion().getFecha() : null;
            java.time.LocalDate fb = (b.getSesion() != null) ? b.getSesion().getFecha() : null;
            if (fa != null && fb != null) {
                int cmp = fa.compareTo(fb);
                if (cmp != 0) {
                    return cmp;
                }
            } else if (fa != null) {
                return -1;
            } else if (fb != null) {
                return 1;
            }
            Long idA = a.getId();
            Long idB = b.getId();
            if (idA != null && idB != null) {
                return idA.compareTo(idB);
            }
            return 0;
        });
        return copy;
    }

    private int countTrailingAbsences(List<AsistenciaEstudiante> sortedMarks) {
        int streak = 0;
        for (int i = sortedMarks.size() - 1; i >= 0; i--) {
            if (sortedMarks.get(i).getEstado() == EstadoAsistencia.FALTA) {
                streak++;
            } else {
                break;
            }
        }
        return streak;
    }

    private String resolveAlertLevel(
            boolean cumpleMinimo,
            double porcentaje,
            double umbralAlerta,
            int faltas,
            int faltasConsecutivas,
            int umbralFaltasConsec,
            int atrasos) {
        if (!cumpleMinimo || faltasConsecutivas >= umbralFaltasConsec || (atrasos >= 4 && porcentaje < umbralAlerta)) {
            return "CRITICO";
        }
        if (porcentaje < umbralAlerta || faltasConsecutivas >= 2 || atrasos >= 3 || faltas >= 2) {
            return "ATENCION";
        }
        return "NORMAL";
    }

    private String buildAlertReason(
            boolean cumpleMinimo,
            double porcentaje,
            double umbralMinimo,
            double umbralAlerta,
            int faltas,
            int faltasConsecutivas,
            int umbralFaltasConsec,
            int atrasos) {
        List<String> motivos = new ArrayList<>();
        if (!cumpleMinimo) {
            motivos.add("Asistencia (" + porcentaje + "%) debajo del mínimo (" + umbralMinimo + "%)");
        } else if (porcentaje < umbralAlerta) {
            motivos.add("En zona preventiva (" + porcentaje + "% < " + umbralAlerta + "%)");
        }
        if (faltasConsecutivas >= umbralFaltasConsec) {
            motivos.add(faltasConsecutivas + " faltas consecutivas recientes");
        } else if (faltasConsecutivas >= 2) {
            motivos.add(faltasConsecutivas + " faltas consecutivas");
        } else if (faltas >= 2) {
            motivos.add(faltas + " faltas acumuladas");
        }
        if (atrasos >= 3) {
            motivos.add(atrasos + " atrasos acumulados");
        }
        return String.join(" · ", motivos);
    }
}
