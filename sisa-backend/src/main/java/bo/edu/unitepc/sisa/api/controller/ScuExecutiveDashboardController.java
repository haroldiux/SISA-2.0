package bo.edu.unitepc.sisa.api.controller;

import bo.edu.unitepc.sisa.builder.ResourceBuilder;
import bo.edu.unitepc.sisa.service.ScuExecutiveDashboardService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * REST Controller serving real DB-backed metrics for Dashboard, Regional Panel, and National Board.
 */
@RestController
@RequestMapping({"/api/v1/dashboard", "/api/v1/system/dashboard"})
public class ScuExecutiveDashboardController {

    private final ScuExecutiveDashboardService dashboardService;

    public ScuExecutiveDashboardController(ScuExecutiveDashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/resumen")
    public ResponseEntity<Map<String, Object>> getResumen(
            @RequestParam(required = false) Long sedeId,
            @RequestParam(required = false) String gestionCodigo) {
        Map<String, Object> data = this.dashboardService.getDashboardResumen(sedeId, gestionCodigo);
        return ResponseEntity.ok(
                ResourceBuilder.of(data)
                        .message("Resumen ejecutivo calculado desde base de datos")
                        .build()
        );
    }

    @GetMapping("/regional")
    @PreAuthorize("hasAnyRole('ROLE_ADMIN', 'ROLE_VICERRECTOR_NACIONAL', 'ROLE_VICERRECTOR_SEDE', 'ROLE_DIR_ACADEMICA')")
    public ResponseEntity<Map<String, Object>> getRegional(
            @RequestParam(required = false) Long sedeId,
            @RequestParam(required = false) String gestionCodigo) {
        Map<String, Object> data = this.dashboardService.getRegionalPanel(sedeId, gestionCodigo);
        return ResponseEntity.ok(
                ResourceBuilder.of(data)
                        .message("Panel regional consolidado obtenido exitosamente")
                        .build()
        );
    }

    @GetMapping("/nacional")
    @PreAuthorize("hasAnyRole('ROLE_ADMIN', 'ROLE_VICERRECTOR_NACIONAL')")
    public ResponseEntity<Map<String, Object>> getNacional(
            @RequestParam(required = false) Long sedeId,
            @RequestParam(required = false) String gestionCodigo) {
        Map<String, Object> data = this.dashboardService.getNationalBoard(sedeId, gestionCodigo);
        return ResponseEntity.ok(
                ResourceBuilder.of(data)
                        .message("Tablero nacional multisede obtenido exitosamente")
                        .build()
        );
    }

    @GetMapping("/export/xlsx")
    @PreAuthorize("hasAnyRole('ROLE_ADMIN', 'ROLE_VICERRECTOR_NACIONAL', 'ROLE_VICERRECTOR_SEDE', 'ROLE_DIR_ACADEMICA')")
    public ResponseEntity<byte[]> exportXlsx(
            @RequestParam(defaultValue = "REGIONAL") String scope,
            @RequestParam(required = false) Long sedeId,
            @RequestParam(required = false) String gestionCodigo) {
        byte[] bytes = this.dashboardService.exportExecutiveXlsx(scope, sedeId, gestionCodigo);
        String filename = "NACIONAL".equalsIgnoreCase(scope)
                ? "SISA_Matriz_Consolidada_Nacional.xlsx"
                : "SISA_Informe_Regional_Sede.xlsx";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }

    @GetMapping("/export/pdf")
    @PreAuthorize("hasAnyRole('ROLE_ADMIN', 'ROLE_VICERRECTOR_NACIONAL')")
    public ResponseEntity<byte[]> exportPdf(
            @RequestParam(required = false) Long sedeId,
            @RequestParam(required = false) String gestionCodigo) {
        byte[] bytes = this.dashboardService.exportNationalPdf(sedeId, gestionCodigo);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"SISA_Informe_Ejecutivo_Nacional.pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(bytes);
    }
}
