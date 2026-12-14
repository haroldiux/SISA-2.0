package bo.edu.unitepc.sisa.api.controller;

import bo.edu.unitepc.sisa.api.dto.curriculo.CurricularValidationReport;
import bo.edu.unitepc.sisa.api.request.ScuPacDto;
import bo.edu.unitepc.sisa.api.request.ScuPacRequest;
import bo.edu.unitepc.sisa.api.request.ScuPlanClaseRequest;
import bo.edu.unitepc.sisa.api.request.ScuProgramaAnaliticoRequest;
import bo.edu.unitepc.sisa.api.request.ScuSesionMatriz7Dto;
import bo.edu.unitepc.sisa.builder.ResourceBuilder;
import bo.edu.unitepc.sisa.domain.enums.TipoSesion;
import bo.edu.unitepc.sisa.domain.model.Pac;
import bo.edu.unitepc.sisa.domain.model.SesionMatriz7;
import bo.edu.unitepc.sisa.domain.repository.PacRepository;
import bo.edu.unitepc.sisa.domain.repository.PlanDeClaseRepository;
import bo.edu.unitepc.sisa.domain.repository.SesionMatriz7Repository;
import bo.edu.unitepc.sisa.exception.ScuException;
import bo.edu.unitepc.sisa.infrastructure.office.PacExcelParser;
import bo.edu.unitepc.sisa.infrastructure.office.PlanesClaseExcelParser;
import bo.edu.unitepc.sisa.infrastructure.office.ProgramaAnaliticoDocxParser;
import bo.edu.unitepc.sisa.infrastructure.office.ProgramaAnaliticoPdfParser;
import bo.edu.unitepc.sisa.infrastructure.office.strategy.impl.PacPracticoParser;
import bo.edu.unitepc.sisa.service.command.ScuSavePacCmd;
import bo.edu.unitepc.sisa.service.command.ScuSavePlanClaseCmd;
import bo.edu.unitepc.sisa.service.command.ScuSaveProgramaAnaliticoCmd;
import bo.edu.unitepc.sisa.service.linter.CurricularLinterService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * REST Controller for the Centralized Bulk Ingestion Hub and Curricular Linter Gatekeeper.
 * Supports:
 *   1. Dry-run Auditing (/api/v1/curriculo/ingesta/auditar): in-memory verification and discrepancy diagnosis without DB mutation.
 *   2. Atomic Confirmation (/api/v1/curriculo/ingesta/confirmar): strict gatekeeper check and transactional DB persistence.
 *
 * @author GentleAI SISA Architecture Team
 */
@RestController
@RequestMapping("/api/v1/curriculo/ingesta")
public class CurricularIngestaController {

    private static final Logger log = LoggerFactory.getLogger(CurricularIngestaController.class);

    private final CurricularLinterService linterService;
    private final ProgramaAnaliticoDocxParser docxParser;
    private final ProgramaAnaliticoPdfParser pdfParser;
    private final PacExcelParser pacExcelParser;
    private final PacPracticoParser pacPracticoParser;
    private final PlanesClaseExcelParser planesClaseParser;
    private final ScuSaveProgramaAnaliticoCmd saveProgramaCmd;
    private final ScuSavePacCmd savePacCmd;
    private final ScuSavePlanClaseCmd savePlanClaseCmd;
    private final PacRepository pacRepository;
    private final SesionMatriz7Repository sesionMatriz7Repository;
    private final PlanDeClaseRepository planDeClaseRepository;

    public CurricularIngestaController(
            CurricularLinterService linterService,
            ProgramaAnaliticoDocxParser docxParser,
            ProgramaAnaliticoPdfParser pdfParser,
            PacExcelParser pacExcelParser,
            PacPracticoParser pacPracticoParser,
            PlanesClaseExcelParser planesClaseParser,
            ScuSaveProgramaAnaliticoCmd saveProgramaCmd,
            ScuSavePacCmd savePacCmd,
            ScuSavePlanClaseCmd savePlanClaseCmd) {
        this(linterService, docxParser, pdfParser, pacExcelParser, pacPracticoParser,
                planesClaseParser, saveProgramaCmd, savePacCmd, savePlanClaseCmd, null, null, null);
    }

    @Autowired
    public CurricularIngestaController(
            CurricularLinterService linterService,
            ProgramaAnaliticoDocxParser docxParser,
            ProgramaAnaliticoPdfParser pdfParser,
            PacExcelParser pacExcelParser,
            PacPracticoParser pacPracticoParser,
            PlanesClaseExcelParser planesClaseParser,
            ScuSaveProgramaAnaliticoCmd saveProgramaCmd,
            ScuSavePacCmd savePacCmd,
            ScuSavePlanClaseCmd savePlanClaseCmd,
            PacRepository pacRepository,
            SesionMatriz7Repository sesionMatriz7Repository,
            PlanDeClaseRepository planDeClaseRepository) {
        this.linterService = linterService;
        this.docxParser = docxParser;
        this.pdfParser = pdfParser;
        this.pacExcelParser = pacExcelParser;
        this.pacPracticoParser = pacPracticoParser;
        this.planesClaseParser = planesClaseParser;
        this.saveProgramaCmd = saveProgramaCmd;
        this.savePacCmd = savePacCmd;
        this.savePlanClaseCmd = savePlanClaseCmd;
        this.pacRepository = pacRepository;
        this.sesionMatriz7Repository = sesionMatriz7Repository;
        this.planDeClaseRepository = planDeClaseRepository;
    }

    /**
     * Paso 1: Auditoría en memoria sin tocar base de datos (Dry Run).
     * Devuelve el reporte completo de validación y discrepancias.
     */
    @PostMapping(value = "/auditar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, Object>> auditarArchivo(
            @RequestParam("file") MultipartFile file,
            @RequestParam("tipoDoc") String tipoDoc,
            @RequestParam(value = "asignacionId", required = false) Long asignacionId,
            @RequestParam(value = "codigoEsperado", required = false) String codigoEsperado,
            @RequestParam(value = "materiaEsperada", required = false) String materiaEsperada,
            @RequestParam(value = "sesionesRequeridas", required = false) Integer sesionesRequeridas) {

        if (file.isEmpty()) {
            throw new ScuException("ARCHIVO_VACIO", "El archivo proporcionado está vacío.", HttpStatus.BAD_REQUEST);
        }

        try {
            byte[] fileBytes = file.getBytes();
            String filename = file.getOriginalFilename();
            CurricularValidationReport report;

            if ("PROGRAMA_ANALITICO".equalsIgnoreCase(tipoDoc) || "DOC1".equalsIgnoreCase(tipoDoc)) {
                report = this.linterService.validateProgramaAnaliticoDocx(
                        fileBytes, filename, asignacionId, codigoEsperado, materiaEsperada);
            } else if ("PAC_TEORICO".equalsIgnoreCase(tipoDoc) || "DOC2".equalsIgnoreCase(tipoDoc) || "CRONOGRAMA".equalsIgnoreCase(tipoDoc) || "MATRIZ7".equalsIgnoreCase(tipoDoc) || "PAC_GENERAL".equalsIgnoreCase(tipoDoc)) {
                report = this.linterService.validateCronogramaMatriz7Xlsx(
                        fileBytes, filename, asignacionId, codigoEsperado, materiaEsperada, sesionesRequeridas);
            } else if ("PAC_PRACTICO".equalsIgnoreCase(tipoDoc) || "DOC3".equalsIgnoreCase(tipoDoc)) {
                report = this.linterService.validatePacPracticoXlsx(
                        fileBytes, filename, asignacionId, codigoEsperado, materiaEsperada, sesionesRequeridas);
            } else if ("PLAN_TEORICO".equalsIgnoreCase(tipoDoc) || "PLAN_PRACTICO".equalsIgnoreCase(tipoDoc) || "PLAN_TEORICO_PRACTICO".equalsIgnoreCase(tipoDoc) || "PLAN_CLASE".equalsIgnoreCase(tipoDoc) || "PLANES".equalsIgnoreCase(tipoDoc)) {
                report = this.linterService.validatePlanClaseXlsx(
                        fileBytes, filename, asignacionId, codigoEsperado, materiaEsperada, tipoDoc);
            } else {
                throw new ScuException("TIPO_DOCUMENTO_INVALIDO", "Tipo de documento no soportado: " + tipoDoc, HttpStatus.BAD_REQUEST);
            }

            return ResponseEntity.ok(
                    ResourceBuilder.of(report)
                            .message("Auditoría curricular completada con estado: " + report.getEstado())
                            .build()
            );

        } catch (ScuException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error al auditar archivo curricular: {}", e.getMessage(), e);
            throw new ScuException("LINTER_AUDIT_ERROR", "Error al auditar archivo: " + e.getMessage(), HttpStatus.INTERNAL_SERVER_ERROR, e);
        }
    }

    /**
     * Paso 2: Confirmación con Gatekeeper Estricto y Persistencia Oficial en Base de Datos.
     */
    @PostMapping(value = "/confirmar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, Object>> confirmarIngesta(
            @RequestParam("file") MultipartFile file,
            @RequestParam("tipoDoc") String tipoDoc,
            @RequestParam(value = "asignacionId", required = false) Long asignacionId,
            @RequestParam(value = "codigoEsperado", required = false) String codigoEsperado,
            @RequestParam(value = "materiaEsperada", required = false) String materiaEsperada,
            @RequestParam(value = "sesionesRequeridas", required = false) Integer sesionesRequeridas) {

        if (asignacionId == null && (codigoEsperado == null || codigoEsperado.isBlank())) {
            asignacionId = 1L;
        }

        if (file.isEmpty()) {
            throw new ScuException("ARCHIVO_VACIO", "El archivo proporcionado está vacío.", HttpStatus.BAD_REQUEST);
        }

        try {
            byte[] fileBytes = file.getBytes();
            String filename = file.getOriginalFilename();
            CurricularValidationReport report;

            // 1. Ejecutar Linter Gatekeeper en memoria
            if ("PROGRAMA_ANALITICO".equalsIgnoreCase(tipoDoc) || "DOC1".equalsIgnoreCase(tipoDoc)) {
                report = this.linterService.validateProgramaAnaliticoDocx(
                        fileBytes, filename, asignacionId, codigoEsperado, materiaEsperada);
            } else if ("PAC_TEORICO".equalsIgnoreCase(tipoDoc) || "DOC2".equalsIgnoreCase(tipoDoc) || "CRONOGRAMA".equalsIgnoreCase(tipoDoc) || "MATRIZ7".equalsIgnoreCase(tipoDoc) || "PAC_GENERAL".equalsIgnoreCase(tipoDoc)) {
                report = this.linterService.validateCronogramaMatriz7Xlsx(
                        fileBytes, filename, asignacionId, codigoEsperado, materiaEsperada, sesionesRequeridas);
            } else if ("PAC_PRACTICO".equalsIgnoreCase(tipoDoc) || "DOC3".equalsIgnoreCase(tipoDoc)) {
                report = this.linterService.validatePacPracticoXlsx(
                        fileBytes, filename, asignacionId, codigoEsperado, materiaEsperada, sesionesRequeridas);
            } else if ("PLAN_TEORICO".equalsIgnoreCase(tipoDoc) || "PLAN_PRACTICO".equalsIgnoreCase(tipoDoc) || "PLAN_TEORICO_PRACTICO".equalsIgnoreCase(tipoDoc) || "PLAN_CLASE".equalsIgnoreCase(tipoDoc) || "PLANES".equalsIgnoreCase(tipoDoc)) {
                report = this.linterService.validatePlanClaseXlsx(
                        fileBytes, filename, asignacionId, codigoEsperado, materiaEsperada, tipoDoc);
            } else {
                throw new ScuException("TIPO_DOCUMENTO_INVALIDO", "Tipo de documento no soportado: " + tipoDoc, HttpStatus.BAD_REQUEST);
            }

            // 2. Strict Quality Gate Check
            if (!report.isPuedePersistir() || report.getTotalErroresBloqueantes() > 0) {
                log.warn("Ingesta bloqueada para asignacion {}: {} errores bloqueantes.", asignacionId, report.getTotalErroresBloqueantes());
                return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(
                        ResourceBuilder.of(report)
                                .message(String.format("Ingesta bloqueada: El archivo contiene %d discrepancia(s) estructural(es) bloqueante(s) que deben ser corregidas antes de guardar.", report.getTotalErroresBloqueantes()))
                                .build()
                );
            }

            // 3. Persistencia Atómica en Base de Datos
            if ("PROGRAMA_ANALITICO".equalsIgnoreCase(tipoDoc) || "DOC1".equalsIgnoreCase(tipoDoc)) {
                ScuProgramaAnaliticoRequest parsedReq = this.pdfParser.isPdf(fileBytes, filename)
                        ? this.pdfParser.parsePdf(fileBytes, asignacionId)
                        : this.docxParser.parseDocx(new ByteArrayInputStream(fileBytes), asignacionId);
                if ((parsedReq.getCodigoAsignatura() == null || parsedReq.getCodigoAsignatura().isBlank()) && codigoEsperado != null && !codigoEsperado.isBlank()) {
                    parsedReq.setCodigoAsignatura(codigoEsperado.trim());
                }
                if ((parsedReq.getNombreAsignatura() == null || parsedReq.getNombreAsignatura().isBlank()) && materiaEsperada != null && !materiaEsperada.isBlank()) {
                    parsedReq.setNombreAsignatura(materiaEsperada.trim());
                }
                this.saveProgramaCmd.execute(parsedReq);
                log.info("Programa Analitico persistido oficialmente para asignacionId {} (codigo={})", asignacionId, parsedReq.getCodigoAsignatura());
            } else if ("PAC_TEORICO".equalsIgnoreCase(tipoDoc) || "DOC2".equalsIgnoreCase(tipoDoc) || "CRONOGRAMA".equalsIgnoreCase(tipoDoc) || "MATRIZ7".equalsIgnoreCase(tipoDoc) || "PAC_GENERAL".equalsIgnoreCase(tipoDoc)) {
                ScuPacRequest parsedPac = this.pacExcelParser.parsePac(new ByteArrayInputStream(fileBytes), asignacionId);
                if ((parsedPac.getCodigoAsignatura() == null || parsedPac.getCodigoAsignatura().isBlank()) && codigoEsperado != null && !codigoEsperado.isBlank()) {
                    parsedPac.setCodigoAsignatura(codigoEsperado.trim());
                }
                this.savePacCmd.execute(parsedPac);
                log.info("Cronograma Matriz 7 persistido oficialmente para asignacionId {} (codigo={})", asignacionId, parsedPac.getCodigoAsignatura());
            } else if ("PAC_PRACTICO".equalsIgnoreCase(tipoDoc) || "DOC3".equalsIgnoreCase(tipoDoc)) {
                ScuPacDto dto = this.pacPracticoParser.parse(new ByteArrayInputStream(fileBytes), file.getOriginalFilename());
                ScuPacRequest parsedPac = new ScuPacRequest(dto);
                parsedPac.setAsignacionId(asignacionId);
                parsedPac.setPacType("PRACTICO");
                if ((parsedPac.getCodigoAsignatura() == null || parsedPac.getCodigoAsignatura().isBlank()) && codigoEsperado != null && !codigoEsperado.isBlank()) {
                    parsedPac.setCodigoAsignatura(codigoEsperado.trim());
                }
                this.savePacCmd.execute(parsedPac);
                log.info("PAC Practico persistido oficialmente para asignacionId {} (codigo={})", asignacionId, parsedPac.getCodigoAsignatura());
            } else if ("PLAN_TEORICO".equalsIgnoreCase(tipoDoc) || "PLAN_PRACTICO".equalsIgnoreCase(tipoDoc) || "PLAN_TEORICO_PRACTICO".equalsIgnoreCase(tipoDoc) || "PLAN_CLASE".equalsIgnoreCase(tipoDoc) || "PLANES".equalsIgnoreCase(tipoDoc)) {
                String normFname = filename != null
                        ? java.text.Normalizer.normalize(filename, java.text.Normalizer.Form.NFD)
                            .replaceAll("\\p{M}+", "").toUpperCase()
                        : "";
                boolean isPractico = "PLAN_PRACTICO".equalsIgnoreCase(tipoDoc)
                        || (normFname.contains("PRACTIC") && !"PLAN_TEORICO".equalsIgnoreCase(tipoDoc));
                String planType = isPractico ? "PRACTICO" : "TEORICO";
                List<ScuPlanClaseRequest> planes = this.planesClaseParser.parsePlanes(new ByteArrayInputStream(fileBytes), asignacionId);
                List<SesionMatriz7> targetSesiones = List.of();
                if (this.pacRepository != null && this.sesionMatriz7Repository != null && codigoEsperado != null && !codigoEsperado.isBlank()) {
                    String cleanCode = codigoEsperado.trim().toUpperCase();
                    Pac targetPac = this.pacRepository
                            .findFirstByMateriaCodigoIgnoreCaseAndPacTypeIgnoreCaseOrderByActualizadoEnDesc(cleanCode, planType)
                            .or(() -> this.pacRepository.findByMateriaCodigoIgnoreCaseOrderByActualizadoEnDesc(cleanCode).stream().findFirst())
                            .orElse(null);
                    if (targetPac == null && !planes.isEmpty()) {
                        ScuPacRequest bootstrapPac = new ScuPacRequest();
                        bootstrapPac.setAsignacionId(asignacionId);
                        bootstrapPac.setCodigoAsignatura(cleanCode);
                        bootstrapPac.setPacType(planType);
                        List<ScuSesionMatriz7Dto> bootstrapSesiones = new ArrayList<>();
                        for (int k = 0; k < planes.size(); k++) {
                            ScuPlanClaseRequest pr = planes.get(k);
                            bootstrapSesiones.add(ScuSesionMatriz7Dto.builder()
                                    .nroSesion(k + 1)
                                    .semana(k + 1)
                                    .fechaProgramada(LocalDate.now().plusWeeks(k))
                                    .tipoSesion(isPractico ? TipoSesion.PRACTICA : TipoSesion.TEORICA)
                                    .unidadTematica(pr.getUnidadTitulo() != null ? pr.getUnidadTitulo() : "Unidad " + (k + 1))
                                    .contenidoEspecifico(pr.getContenidoTema() != null ? pr.getContenidoTema() : pr.getNombreHoja())
                                    .build());
                        }
                        bootstrapPac.setMatriz7(bootstrapSesiones);
                        this.savePacCmd.execute(bootstrapPac);
                        targetPac = this.pacRepository
                                .findFirstByMateriaCodigoIgnoreCaseAndPacTypeIgnoreCaseOrderByActualizadoEnDesc(cleanCode, planType)
                                .orElse(null);
                    }
                    if (targetPac != null) {
                        targetSesiones = this.sesionMatriz7Repository.findByPacIdOrderByNroSesionAsc(targetPac.getId());
                    }
                }
                int persistedCount = 0;
                Set<Long> usedSesionIds = new HashSet<>();
                for (int i = 0; i < planes.size(); i++) {
                    ScuPlanClaseRequest plan = planes.get(i);
                    plan.setTemplateType(planType);
                    if (!targetSesiones.isEmpty()) {
                        SesionMatriz7 matchedSesion = findMatchingSesionForPlan(plan, targetSesiones, usedSesionIds, isPractico);
                        if (matchedSesion == null) {
                            log.warn("No queda sesión Matriz 7 disponible sin asignar para hoja '{}' ({})", plan.getNombreHoja(), planType);
                            continue;
                        }
                        usedSesionIds.add(matchedSesion.getId());
                        plan.setSesionId(matchedSesion.getId());
                    }
                    try {
                        this.savePlanClaseCmd.execute(plan);
                        persistedCount++;
                    } catch (Exception ex) {
                        log.warn("Error al persistir hoja '{}' de plan de clase ({}): {}", plan.getNombreHoja(), planType, ex.getMessage());
                    }
                }
                if (!targetSesiones.isEmpty() && persistedCount > 0) {
                    List<Long> staleSesionIds = new ArrayList<>();
                    for (SesionMatriz7 ts : targetSesiones) {
                        if (!usedSesionIds.contains(ts.getId())) {
                            staleSesionIds.add(ts.getId());
                        }
                    }
                    if (!staleSesionIds.isEmpty()) {
                        this.savePlanClaseCmd.deletePlansForSesions(staleSesionIds);
                    }
                }
                if (report.getResumenContenido() != null) {
                    report.getResumenContenido().put("planesPersistidos", persistedCount);
                }
                log.info("{}/{} planes de clase ({}) persistidos para codigo={} asignacionId={}",
                        persistedCount, planes.size(), planType, codigoEsperado, asignacionId);
            }

            return ResponseEntity.ok(
                    ResourceBuilder.of(report)
                            .message("Documento auditado, aprobado y persistido exitosamente en el sistema.")
                            .build()
            );

        } catch (ScuException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error al confirmar ingesta curricular: {}", e.getMessage(), e);
            throw new ScuException("LINTER_CONFIRM_ERROR", "Error al persistir documento curricular: " + e.getMessage(), HttpStatus.INTERNAL_SERVER_ERROR, e);
        }
    }

    private static final Pattern TEMA_NUM_PATTERN = Pattern.compile("(?i)\\btema\\s*(?:n[°ºo.]*\\s*)?0*(\\d+)");
    private static final Pattern PRACTICA_NUM_PATTERN = Pattern.compile("(?i)(?:^|[^a-z0-9])(?:practica|guia|p)\\s*(?:n[°ºo.]*\\s*)?0*(\\d+)");

    private SesionMatriz7 findMatchingSesionForPlan(
            ScuPlanClaseRequest plan,
            List<SesionMatriz7> targetSesiones,
            Set<Long> usedSesionIds,
            boolean isPractico) {
        String planText = normalizePlanMatchText(
                (plan.getContenidoTema() != null ? plan.getContenidoTema() : "") + " " +
                (plan.getTituloPractica() != null ? plan.getTituloPractica() : "") + " " +
                (plan.getNombreHoja() != null ? plan.getNombreHoja() : ""));
        Pattern numPattern = isPractico ? PRACTICA_NUM_PATTERN : TEMA_NUM_PATTERN;
        String planNum = extractFirstGroup(numPattern, planText);

        if (planNum != null) {
            for (SesionMatriz7 s : targetSesiones) {
                if (usedSesionIds.contains(s.getId())) continue;
                String sesText = normalizePlanMatchText(
                        (s.getContenidoEspecifico() != null ? s.getContenidoEspecifico() : "") + " " +
                        (s.getUnidadTematica() != null ? s.getUnidadTematica() : ""));
                String sesNum = extractFirstGroup(numPattern, sesText);
                if (planNum.equals(sesNum)) {
                    return s;
                }
            }
        }

        String corePlan = stripPlanLabelPrefix(normalizePlanMatchText(
                plan.getTituloPractica() != null && !plan.getTituloPractica().isBlank()
                        ? plan.getTituloPractica()
                        : (plan.getContenidoTema() != null ? plan.getContenidoTema() : "")));
        if (corePlan.length() >= 6) {
            for (SesionMatriz7 s : targetSesiones) {
                if (usedSesionIds.contains(s.getId())) continue;
                String coreSes = stripPlanLabelPrefix(normalizePlanMatchText(
                        s.getContenidoEspecifico() != null ? s.getContenidoEspecifico() : s.getUnidadTematica()));
                if (coreSes.length() >= 6 && (coreSes.contains(corePlan) || corePlan.contains(coreSes))) {
                    return s;
                }
            }
        }

        for (SesionMatriz7 s : targetSesiones) {
            if (!usedSesionIds.contains(s.getId())) {
                return s;
            }
        }
        return null;
    }

    private String normalizePlanMatchText(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String nfd = Normalizer.normalize(raw, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return nfd.toLowerCase().replaceAll("\\s+", " ").trim();
    }

    private String extractFirstGroup(Pattern pattern, String text) {
        if (text == null || text.isEmpty()) return null;
        Matcher m = pattern.matcher(text);
        return m.find() ? m.group(1) : null;
    }

    private String stripPlanLabelPrefix(String text) {
        if (text == null || text.isEmpty()) return "";
        return text.replaceAll("^(?:tema|practica|guia)\\s*(?:n[°ºo.]*\\s*)?\\d+\\s*[:\\-.]*\\s*", "")
                .replaceAll("\\s*\\(parte\\s+[ivx0-9]+\\)\\s*$", "")
                .trim();
    }
}
