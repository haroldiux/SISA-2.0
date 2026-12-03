package bo.edu.unitepc.sisa.api.controller;

import bo.edu.unitepc.sisa.builder.ResourceBuilder;
import bo.edu.unitepc.sisa.service.ScuReportesService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

/**
 * REST Controller for role-scoped academic reports:
 * - Course session inspector linking Theory vs Practice planning with attendance & tracking
 * - Transverse Student report across all subjects in scope
 * - Transverse Teacher report across all subjects & groups in scope
 */
@RestController
@RequestMapping({"/api/v1/reportes", "/api/v1/system/reportes"})
@PreAuthorize("hasAnyRole('ROLE_DIR_CARRERA', 'ROLE_DIR_ACADEMICA', 'ROLE_VICERRECTOR_SEDE', 'ROLE_VICERRECTOR_NACIONAL', 'ROLE_ADMIN')")
public class ScuReportesController {

    private final ScuReportesService reportesService;

    public ScuReportesController(ScuReportesService reportesService) {
        this.reportesService = reportesService;
    }

    @GetMapping("/alcance")
    public ResponseEntity<Map<String, Object>> getAlcanceUsuario(
            @RequestParam(required = false) Long sedeId,
            @RequestParam(required = false) String carreraCodigo) {
        Map<String, Object> data = this.reportesService.getAlcanceUsuario(sedeId, carreraCodigo);
        return ResponseEntity.ok(
                ResourceBuilder.of(data)
                        .message("Alcance institucional de reportes obtenido exitosamente")
                        .build()
        );
    }

    @GetMapping("/materia/{materiaCodigo}/sesiones")
    public ResponseEntity<Map<String, Object>> getSesionesMateria(
            @PathVariable String materiaCodigo,
            @RequestParam(defaultValue = "2-2026") String gestionCodigo,
            @RequestParam(required = false) Long sedeId,
            @RequestParam(required = false) String carreraCodigo,
            @RequestParam(required = false) String comision,
            @RequestParam(required = false) String tipoClase,
            @RequestParam(required = false) String docenteCi) {
        Map<String, Object> data = this.reportesService.getSesionesMateria(
                materiaCodigo, gestionCodigo, sedeId, carreraCodigo, comision, tipoClase, docenteCi);
        return ResponseEntity.ok(
                ResourceBuilder.of(data)
                        .message("Sesiones y componentes de asignatura obtenidos exitosamente")
                        .build()
        );
    }

    @GetMapping("/materia/{materiaCodigo}/sesion-detalle")
    public ResponseEntity<Map<String, Object>> getSesionDetalle(
            @PathVariable String materiaCodigo,
            @RequestParam(required = false) Long asistenciaSesionId,
            @RequestParam(required = false) Long seguimientoId,
            @RequestParam(required = false) Long sesionMatriz7Id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
            @RequestParam(required = false) String tipoClase,
            @RequestParam(required = false) String comision,
            @RequestParam(required = false) String docenteCi,
            @RequestParam(defaultValue = "2-2026") String gestionCodigo,
            @RequestParam(required = false) Long sedeId,
            @RequestParam(required = false) String carreraCodigo) {
        Map<String, Object> data = this.reportesService.getSesionDetalle(
                materiaCodigo, asistenciaSesionId, seguimientoId, sesionMatriz7Id,
                fecha, tipoClase, comision, docenteCi, gestionCodigo, sedeId, carreraCodigo);
        return ResponseEntity.ok(
                ResourceBuilder.of(data)
                        .message("Detalle de sesión y planificación vinculada obtenido exitosamente")
                        .build()
        );
    }

    @GetMapping("/estudiantes/buscar")
    public ResponseEntity<Map<String, Object>> buscarEstudiantes(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Long sedeId,
            @RequestParam(required = false) String carreraCodigo,
            @RequestParam(defaultValue = "2-2026") String gestionCodigo) {
        Map<String, Object> data = this.reportesService.buscarEstudiantes(q, sedeId, carreraCodigo, gestionCodigo);
        return ResponseEntity.ok(
                ResourceBuilder.of(data)
                        .message("Búsqueda transversal de estudiantes completada")
                        .build()
        );
    }

    @GetMapping("/estudiantes/{estudianteCodigo}")
    public ResponseEntity<Map<String, Object>> getReporteEstudiante(
            @PathVariable String estudianteCodigo,
            @RequestParam(required = false) Long sedeId,
            @RequestParam(required = false) String carreraCodigo,
            @RequestParam(defaultValue = "2-2026") String gestionCodigo) {
        Map<String, Object> data = this.reportesService.getReporteEstudiante(
                estudianteCodigo, sedeId, carreraCodigo, gestionCodigo);
        return ResponseEntity.ok(
                ResourceBuilder.of(data)
                        .message("Reporte transversal de estudiante obtenido exitosamente")
                        .build()
        );
    }

    @GetMapping("/docentes/buscar")
    public ResponseEntity<Map<String, Object>> buscarDocentes(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Long sedeId,
            @RequestParam(required = false) String carreraCodigo,
            @RequestParam(defaultValue = "2-2026") String gestionCodigo) {
        Map<String, Object> data = this.reportesService.buscarDocentes(q, sedeId, carreraCodigo, gestionCodigo);
        return ResponseEntity.ok(
                ResourceBuilder.of(data)
                        .message("Búsqueda transversal de docentes completada")
                        .build()
        );
    }

    @GetMapping("/docentes/{docenteCi}")
    public ResponseEntity<Map<String, Object>> getReporteDocente(
            @PathVariable String docenteCi,
            @RequestParam(required = false) Long sedeId,
            @RequestParam(required = false) String carreraCodigo,
            @RequestParam(defaultValue = "2-2026") String gestionCodigo) {
        Map<String, Object> data = this.reportesService.getReporteDocente(
                docenteCi, sedeId, carreraCodigo, gestionCodigo);
        return ResponseEntity.ok(
                ResourceBuilder.of(data)
                        .message("Reporte transversal de docente obtenido exitosamente")
                        .build()
        );
    }
}
