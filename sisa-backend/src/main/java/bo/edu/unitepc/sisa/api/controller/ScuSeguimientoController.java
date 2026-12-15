package bo.edu.unitepc.sisa.api.controller;

import bo.edu.unitepc.sisa.api.dto.ResumenMateriaSeguimientoResponse;
import bo.edu.unitepc.sisa.api.dto.SeguimientoAccionCarreraDto;
import bo.edu.unitepc.sisa.api.dto.SeguimientoClaseDto;
import bo.edu.unitepc.sisa.api.dto.SemaforoCarreraResponse;
import bo.edu.unitepc.sisa.api.request.GuardarAccionCarreraRequest;
import bo.edu.unitepc.sisa.api.request.GuardarSeguimientoClaseRequest;
import bo.edu.unitepc.sisa.builder.ResourceBuilder;
import bo.edu.unitepc.sisa.builder.ResourcesBuilder;
import bo.edu.unitepc.sisa.domain.enums.TipoSesion;
import bo.edu.unitepc.sisa.domain.model.SeguimientoPreguntaArchivo;
import bo.edu.unitepc.sisa.service.ScuAccionCarreraService;
import bo.edu.unitepc.sisa.service.ScuSeguimientoPreguntasService;
import bo.edu.unitepc.sisa.service.command.ScuGetMateriaAuditoriaCmd;
import bo.edu.unitepc.sisa.service.command.ScuGetSeguimientoSesionCmd;
import bo.edu.unitepc.sisa.service.command.ScuGetSemaforoCarreraCmd;
import bo.edu.unitepc.sisa.service.command.ScuSaveSeguimientoClaseCmd;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * REST Controller for Classroom Didactic Tracking and Career Curricular Traffic Light.
 *
 * @author GentleAI SISA Architecture Team
 */
@RestController
@RequestMapping({"/api/v1/seguimiento", "/api/v1/system/seguimiento"})
public class ScuSeguimientoController {

    private final ScuSaveSeguimientoClaseCmd saveSeguimientoCmd;
    private final ScuGetSeguimientoSesionCmd getSeguimientoSesionCmd;
    private final ScuGetMateriaAuditoriaCmd getMateriaAuditoriaCmd;
    private final ScuGetSemaforoCarreraCmd getSemaforoCarreraCmd;
    private final ScuAccionCarreraService accionCarreraService;
    private final ScuSeguimientoPreguntasService preguntasService;

    public ScuSeguimientoController(
            ScuSaveSeguimientoClaseCmd saveSeguimientoCmd,
            ScuGetSeguimientoSesionCmd getSeguimientoSesionCmd,
            ScuGetMateriaAuditoriaCmd getMateriaAuditoriaCmd,
            ScuGetSemaforoCarreraCmd getSemaforoCarreraCmd) {
        this(saveSeguimientoCmd, getSeguimientoSesionCmd, getMateriaAuditoriaCmd, getSemaforoCarreraCmd, null, null);
    }

    public ScuSeguimientoController(
            ScuSaveSeguimientoClaseCmd saveSeguimientoCmd,
            ScuGetSeguimientoSesionCmd getSeguimientoSesionCmd,
            ScuGetMateriaAuditoriaCmd getMateriaAuditoriaCmd,
            ScuGetSemaforoCarreraCmd getSemaforoCarreraCmd,
            ScuAccionCarreraService accionCarreraService) {
        this(saveSeguimientoCmd, getSeguimientoSesionCmd, getMateriaAuditoriaCmd, getSemaforoCarreraCmd, accionCarreraService, null);
    }

    @Autowired
    public ScuSeguimientoController(
            ScuSaveSeguimientoClaseCmd saveSeguimientoCmd,
            ScuGetSeguimientoSesionCmd getSeguimientoSesionCmd,
            ScuGetMateriaAuditoriaCmd getMateriaAuditoriaCmd,
            ScuGetSemaforoCarreraCmd getSemaforoCarreraCmd,
            ScuAccionCarreraService accionCarreraService,
            ScuSeguimientoPreguntasService preguntasService) {
        this.saveSeguimientoCmd = saveSeguimientoCmd;
        this.getSeguimientoSesionCmd = getSeguimientoSesionCmd;
        this.getMateriaAuditoriaCmd = getMateriaAuditoriaCmd;
        this.getSemaforoCarreraCmd = getSemaforoCarreraCmd;
        this.accionCarreraService = accionCarreraService;
        this.preguntasService = preguntasService;
    }

    @PostMapping("/sesion")
    @PreAuthorize("hasAnyRole('ROLE_DOCENTE', 'ROLE_ADMIN')")
    public ResponseEntity<Map<String, Object>> saveSeguimiento(
            @Valid @RequestBody GuardarSeguimientoClaseRequest request) {
        SeguimientoClaseDto saved = this.saveSeguimientoCmd.execute(request);
        return ResponseEntity.ok(
                ResourceBuilder.of(saved)
                        .message("Seguimiento didáctico de sesión registrado exitosamente")
                        .build()
        );
    }

    @GetMapping("/sesion")
    @PreAuthorize("hasAnyRole('ROLE_DOCENTE', 'ROLE_DIR_CARRERA', 'ROLE_DIR_ACADEMICA', 'ROLE_VICERRECTOR_SEDE', 'ROLE_VICERRECTOR_NACIONAL', 'ROLE_ADMIN')")
    public ResponseEntity<Map<String, Object>> getSeguimientoByContext(
            @RequestParam String materiaCodigo,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaEjecucion,
            @RequestParam(defaultValue = "TEORICA") String tipoClase,
            @RequestParam(defaultValue = "TA-01") String comision,
            @RequestParam(required = false) Long sesionMatriz7Id) {
        TipoSesion tipoEnum = TipoSesion.TEORICA;
        if (tipoClase != null && !tipoClase.isBlank()) {
            String upper = tipoClase.trim().toUpperCase();
            if (upper.contains("PRAC") || upper.contains("LAB") || upper.contains("CLIN")) {
                tipoEnum = TipoSesion.PRACTICA;
            }
        }
        return this.getSeguimientoSesionCmd
                .executeByContext(sesionMatriz7Id, materiaCodigo, fechaEjecucion, tipoEnum, comision)
                .map(dto -> ResponseEntity.ok(
                        ResourceBuilder.of(dto)
                                .message("Seguimiento de sesión obtenido exitosamente")
                                .build()
                ))
                .orElseGet(() -> ResponseEntity.ok(
                        ResourceBuilder.<SeguimientoClaseDto>of(null)
                                .message("No se encontró seguimiento didáctico registrado para la sesión indicada")
                                .build()
                ));
    }

    @GetMapping("/sesion/{sesionId}")
    @PreAuthorize("hasAnyRole('ROLE_DOCENTE', 'ROLE_DIR_CARRERA', 'ROLE_DIR_ACADEMICA', 'ROLE_VICERRECTOR_SEDE', 'ROLE_VICERRECTOR_NACIONAL', 'ROLE_ADMIN')")
    public ResponseEntity<Map<String, Object>> getSeguimientoBySesion(
            @PathVariable Long sesionId) {
        return this.getSeguimientoSesionCmd.execute(sesionId)
                .map(dto -> ResponseEntity.ok(
                        ResourceBuilder.of(dto)
                                .message("Seguimiento de sesión obtenido exitosamente")
                                .build()
                ))
                .orElseGet(() -> ResponseEntity.ok(
                        ResourceBuilder.<SeguimientoClaseDto>of(null)
                                .message("No se encontró seguimiento didáctico registrado para la sesión indicada")
                                .build()
                ));
    }

    @GetMapping("/materia/{materiaCodigo}")
    @PreAuthorize("hasAnyRole('ROLE_DOCENTE', 'ROLE_DIR_CARRERA', 'ROLE_DIR_ACADEMICA', 'ROLE_VICERRECTOR_SEDE', 'ROLE_VICERRECTOR_NACIONAL', 'ROLE_ADMIN')")
    public ResponseEntity<Map<String, Object>> getMateriaAuditoria(
            @PathVariable String materiaCodigo,
            @RequestParam(defaultValue = "2-2026") String gestionCodigo) {
        ResumenMateriaSeguimientoResponse resumen =
                this.getMateriaAuditoriaCmd.execute(materiaCodigo, gestionCodigo);
        return ResponseEntity.ok(
                ResourceBuilder.of(resumen)
                        .message("Auditoría longitudinal de materia obtenida exitosamente")
                        .build()
        );
    }

    @GetMapping("/semaforo-carrera/{carreraCodigo}")
    @PreAuthorize("hasAnyRole('ROLE_DIR_CARRERA', 'ROLE_DIR_ACADEMICA', " +
            "'ROLE_VICERRECTOR_SEDE', 'ROLE_VICERRECTOR_NACIONAL', 'ROLE_ADMIN')")
    public ResponseEntity<Map<String, Object>> getSemaforoCarrera(
            @PathVariable String carreraCodigo,
            @RequestParam(defaultValue = "2-2026") String gestionCodigo,
            @RequestParam(defaultValue = "13") Integer semanaCorte,
            @RequestParam(required = false) Long sedeId) {
        SemaforoCarreraResponse response = (sedeId != null)
                ? this.getSemaforoCarreraCmd.execute(carreraCodigo, gestionCodigo, semanaCorte, sedeId)
                : this.getSemaforoCarreraCmd.execute(carreraCodigo, gestionCodigo, semanaCorte);
        return ResponseEntity.ok(
                ResourceBuilder.of(response)
                        .message("Semáforo curricular de carrera calculado exitosamente")
                        .build()
        );
    }

    @PostMapping("/acciones-carrera")
    @PreAuthorize("hasAnyRole('ROLE_DIR_CARRERA', 'ROLE_DIR_ACADEMICA', 'ROLE_VICERRECTOR_SEDE', 'ROLE_VICERRECTOR_NACIONAL', 'ROLE_ADMIN')")
    public ResponseEntity<Map<String, Object>> registrarAccionCarrera(
            @Valid @RequestBody GuardarAccionCarreraRequest request) {
        SeguimientoAccionCarreraDto saved = this.accionCarreraService.registrarAccion(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ResourceBuilder.of(saved)
                        .message("Acción de Dirección de Carrera registrada exitosamente")
                        .build()
        );
    }

    @GetMapping("/acciones-carrera/{carreraCodigo}")
    @PreAuthorize("hasAnyRole('ROLE_DOCENTE', 'ROLE_DIR_CARRERA', 'ROLE_DIR_ACADEMICA', 'ROLE_VICERRECTOR_SEDE', 'ROLE_VICERRECTOR_NACIONAL', 'ROLE_ADMIN')")
    public ResponseEntity<Map<String, Object>> listarAccionesCarrera(
            @PathVariable String carreraCodigo,
            @RequestParam(required = false) String materiaCodigo,
            @RequestParam(defaultValue = "2-2026") String gestionCodigo) {
        List<SeguimientoAccionCarreraDto> list = this.accionCarreraService
                .listarPorCarrera(carreraCodigo, materiaCodigo, gestionCodigo);
        return ResponseEntity.ok(
                ResourcesBuilder.of(list)
                        .message("Historial de acciones y escalamientos de carrera obtenido exitosamente")
                        .build()
        );
    }

    @PatchMapping("/acciones-carrera/{id}/estado")
    @PreAuthorize("hasAnyRole('ROLE_DIR_CARRERA', 'ROLE_DIR_ACADEMICA', 'ROLE_VICERRECTOR_SEDE', 'ROLE_VICERRECTOR_NACIONAL', 'ROLE_ADMIN')")
    public ResponseEntity<Map<String, Object>> actualizarEstadoAccionCarrera(
            @PathVariable Long id,
            @RequestBody Map<String, Object> payload) {
        String estado = payload != null && payload.get("estado") != null ? String.valueOf(payload.get("estado")) : null;
        String respuesta = payload != null && payload.get("respuestaSeguimiento") != null ? String.valueOf(payload.get("respuestaSeguimiento")) : null;
        Boolean escalar = payload != null && payload.get("escaladoDirAcademica") instanceof Boolean b ? b : null;
        SeguimientoAccionCarreraDto updated = this.accionCarreraService.actualizarEstado(id, estado, respuesta, escalar);
        return ResponseEntity.ok(
                ResourceBuilder.of(updated)
                        .message("Estado de acción de carrera actualizado exitosamente")
                        .build()
        );
    }

    @PostMapping(value = "/{seguimientoId}/preguntas-archivo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ROLE_DOCENTE', 'ROLE_ADMIN')")
    public ResponseEntity<Map<String, Object>> uploadPreguntasArchivo(
            @PathVariable Long seguimientoId,
            @RequestParam("file") MultipartFile file) {
        SeguimientoClaseDto updated = this.preguntasService.uploadPreguntasArchivo(seguimientoId, file);
        return ResponseEntity.ok(
                ResourceBuilder.of(updated)
                        .message("Banco de preguntas del tema adjuntado exitosamente")
                        .build()
        );
    }

    @GetMapping("/{seguimientoId}/preguntas-archivo")
    @PreAuthorize("hasAnyRole('ROLE_DOCENTE', 'ROLE_DIR_CARRERA', 'ROLE_DIR_ACADEMICA', 'ROLE_VICERRECTOR_SEDE', 'ROLE_VICERRECTOR_NACIONAL', 'ROLE_ADMIN')")
    public ResponseEntity<byte[]> downloadPreguntasArchivo(
            @PathVariable Long seguimientoId,
            @RequestParam(defaultValue = "true") boolean download) {
        SeguimientoPreguntaArchivo archivo = this.preguntasService.getPreguntasArchivo(seguimientoId);
        MediaType mediaType;
        try {
            mediaType = MediaType.parseMediaType(archivo.getArchivoTipo());
        } catch (Exception ex) {
            mediaType = MediaType.APPLICATION_OCTET_STREAM;
        }
        ContentDisposition disposition = (download ? ContentDisposition.attachment() : ContentDisposition.inline())
                .filename(archivo.getArchivoNombre(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(mediaType)
                .contentLength(archivo.getArchivoDatos() != null ? archivo.getArchivoDatos().length : 0)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(archivo.getArchivoDatos());
    }

    @DeleteMapping("/{seguimientoId}/preguntas-archivo")
    @PreAuthorize("hasAnyRole('ROLE_DOCENTE', 'ROLE_ADMIN')")
    public ResponseEntity<Map<String, Object>> deletePreguntasArchivo(
            @PathVariable Long seguimientoId) {
        SeguimientoClaseDto updated = this.preguntasService.deletePreguntasArchivo(seguimientoId);
        return ResponseEntity.ok(
                ResourceBuilder.of(updated)
                        .message("Archivo de banco de preguntas eliminado del seguimiento")
                        .build()
        );
    }

    @GetMapping("/reposiciones")
    @PreAuthorize("hasAnyRole('ROLE_DOCENTE', 'ROLE_DIR_CARRERA', 'ROLE_DIR_ACADEMICA', 'ROLE_VICERRECTOR_SEDE', 'ROLE_VICERRECTOR_NACIONAL', 'ROLE_ADMIN')")
    public ResponseEntity<Map<String, Object>> listarReposiciones(
            @RequestParam String materiaCodigo) {
        List<SeguimientoClaseDto> list = this.getSeguimientoSesionCmd.listReposicionesByMateria(materiaCodigo);
        return ResponseEntity.ok(
                ResourcesBuilder.of(list)
                        .message("Sesiones de reposición obtenidas exitosamente")
                        .build()
        );
    }

    @DeleteMapping("/reposiciones/{id}")
    @PreAuthorize("hasAnyRole('ROLE_DOCENTE', 'ROLE_ADMIN')")
    public ResponseEntity<Map<String, Object>> cancelarReposicion(
            @PathVariable Long id) {
        this.saveSeguimientoCmd.cancelarReposicion(id);
        return ResponseEntity.ok(
                ResourceBuilder.of(Map.of("id", id, "deleted", true))
                        .message("Reposición programada cancelada exitosamente")
                        .build()
        );
    }
}
