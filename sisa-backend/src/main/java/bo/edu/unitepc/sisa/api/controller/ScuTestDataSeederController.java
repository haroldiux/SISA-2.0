package bo.edu.unitepc.sisa.api.controller;

import bo.edu.unitepc.sisa.builder.ResourceBuilder;
import bo.edu.unitepc.sisa.service.ScuTestDataSeederService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Administrative controller to inspect, execute, and cleanly purge isolated DB test seed data.
 */
@RestController
@RequestMapping({"/api/v1/admin/seeder", "/api/v1/system/admin/seeder"})
@PreAuthorize("hasAnyRole('ROLE_ADMIN', 'ROLE_VICERRECTOR_NACIONAL')")
public class ScuTestDataSeederController {

    private final ScuTestDataSeederService seederService;

    public ScuTestDataSeederController(ScuTestDataSeederService seederService) {
        this.seederService = seederService;
    }

    @GetMapping("/estado")
    public ResponseEntity<Map<String, Object>> estado() {
        return ResponseEntity.ok(
                ResourceBuilder.of(this.seederService.getEstado())
                        .message("Estado del seeder de datos de prueba en BD")
                        .build()
        );
    }

    @PostMapping("/ejecutar")
    public ResponseEntity<Map<String, Object>> ejecutar(
            @RequestParam(name = "docente", required = false) String docente) {
        return ResponseEntity.ok(
                ResourceBuilder.of(this.seederService.ejecutar(docente))
                        .message("Datos de prueba generados en base de datos exitosamente")
                        .build()
        );
    }

    @DeleteMapping("/limpiar")
    public ResponseEntity<Map<String, Object>> limpiar() {
        return ResponseEntity.ok(
                ResourceBuilder.of(this.seederService.limpiar())
                        .message("Datos de prueba eliminados limpiamente sin afectar registros reales")
                        .build()
        );
    }
}
