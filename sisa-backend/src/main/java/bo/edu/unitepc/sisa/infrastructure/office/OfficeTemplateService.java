package bo.edu.unitepc.sisa.infrastructure.office;

import bo.edu.unitepc.sisa.api.request.ScuMomentoPedagogicoDto;
import bo.edu.unitepc.sisa.api.request.ScuPlanClaseDto;
import bo.edu.unitepc.sisa.api.request.ScuTemaAnaliticoDto;
import bo.edu.unitepc.sisa.api.request.ScuUnidadAprendizajeDto;
import bo.edu.unitepc.sisa.domain.model.*;
import bo.edu.unitepc.sisa.exception.ScuOfficeTemplateNotFoundException;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xwpf.usermodel.*;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Service managing institutional Office template loading, caching, and document rendering.
 *
 * @author GentleAI SISA Architecture Team
 */
@Service
public class OfficeTemplateService {

    private final ResourceLoader resourceLoader;
    private final bo.edu.unitepc.sisa.domain.repository.CarreraRepository carreraRepository;
    private final Map<String, byte[]> templateCache = new ConcurrentHashMap<>();

    public OfficeTemplateService(
            ResourceLoader resourceLoader,
            bo.edu.unitepc.sisa.domain.repository.CarreraRepository carreraRepository) {
        this.resourceLoader = resourceLoader;
        this.carreraRepository = carreraRepository;
    }

    public InputStream loadTemplate(String templateName) {
        byte[] cached = this.templateCache.computeIfAbsent(templateName, name -> {
            try {
                Resource resource = this.resourceLoader.getResource("classpath:templates/" + name);
                if (!resource.exists()) {
                    throw new ScuOfficeTemplateNotFoundException("Template not found: " + name);
                }
                return resource.getInputStream().readAllBytes();
            } catch (Exception e) {
                throw new ScuOfficeTemplateNotFoundException("Failed to read template: " + name);
            }
        });
        return new ByteArrayInputStream(cached);
    }

    public byte[] exportPacXlsx(Pac pac) throws Exception {
        return exportPacXlsx(pac, null, null, null);
    }

    public byte[] exportPacXlsx(Pac pac, Long carreraId) throws Exception {
        return exportPacXlsx(pac, carreraId, null, null);
    }

    public byte[] exportPacXlsx(Pac pac, Long carreraId, String pacType) throws Exception {
        return exportPacXlsx(pac, carreraId, pacType, null);
    }

    public byte[] exportPacXlsx(Pac pac, Long carreraId, String pacType, Map<String, String> meta) throws Exception {
        boolean isPractico = "PRACTICO".equalsIgnoreCase(pacType) || (pac != null && "PRACTICO".equalsIgnoreCase(pac.getPacType()));
        String templateName = isPractico ? "template_pac_practico.xlsx" : "template_pac_gral.xlsx";

        String resolvedTemplate = templateName;
        try {
            this.loadTemplate(templateName);
        } catch (Exception e) {
            resolvedTemplate = isPractico ? "template_pac_practico.xlsx" : "template_pac_gral.xlsx";
        }

        try (InputStream is = this.loadTemplate(resolvedTemplate);
             XlsxTemplateCloner cloner = new XlsxTemplateCloner(is)) {
            XSSFSheet sheet = cloner.getSheetAt(0);
            if (sheet == null) {
                throw new IllegalStateException("Sheet 0 not found in PAC template");
            }

            AsignacionDocente asig = (pac != null) ? pac.getAsignacion() : null;
            String carreraNombre = meta != null && meta.get("carrera") != null ? meta.get("carrera") : "";
            String asigNombre = meta != null && meta.get("asignatura") != null ? meta.get("asignatura") : "";
            String codigoAsig = meta != null && meta.get("codigo") != null ? meta.get("codigo") : "";
            String docenteNombre = meta != null && meta.get("docente") != null ? meta.get("docente") : "";
            String gestionCod = meta != null && meta.get("gestion") != null ? meta.get("gestion") : "II-2026";
            String semestre = meta != null && meta.get("semestre") != null ? meta.get("semestre") : "";

            if (carreraNombre.isEmpty()) {
                if (carreraId != null) {
                    carreraNombre = this.carreraRepository.findById(carreraId)
                            .map(Carrera::getNombre)
                            .orElse(asig != null && asig.getCarrera() != null ? asig.getCarrera().getNombre() : "");
                } else if (asig != null && asig.getCarrera() != null) {
                    carreraNombre = asig.getCarrera().getNombre();
                }
            }

            if (asig != null) {
                if (carreraNombre.isEmpty() && asig.getCarrera() != null) carreraNombre = asig.getCarrera().getNombre();
                if (asigNombre.isEmpty() && asig.getAsignatura() != null) asigNombre = asig.getAsignatura().getNombre();
                if (codigoAsig.isEmpty() && asig.getAsignatura() != null) codigoAsig = asig.getAsignatura().getCodigo();
                if (docenteNombre.isEmpty() && asig.getDocente() != null) docenteNombre = asig.getDocente().getNombreCompleto();
                if (gestionCod.isEmpty() && asig.getGestion() != null) gestionCod = asig.getGestion().getCodigo();
                if (semestre.isEmpty() && asig.getAsignatura() != null && asig.getAsignatura().getSemestre() != null) {
                    semestre = asig.getAsignatura().getSemestre() + "° Semestre";
                }
            }

            String justificacion = (pac != null && pac.getSeccionesIdentificacion() != null && pac.getSeccionesIdentificacion().get("justificacion") != null) ? pac.getSeccionesIdentificacion().get("justificacion").toString() : null;
            String propositoGeneral = (pac != null && pac.getSeccionesIdentificacion() != null && pac.getSeccionesIdentificacion().get("propositoGeneral") != null) ? pac.getSeccionesIdentificacion().get("propositoGeneral").toString() : null;
            String competenciaGlobal = (pac != null && pac.getSeccionesIdentificacion() != null && pac.getSeccionesIdentificacion().get("competenciaGlobal") != null) ? pac.getSeccionesIdentificacion().get("competenciaGlobal").toString() : null;
            String unidadCompetencia = (pac != null && pac.getSeccionesIdentificacion() != null && pac.getSeccionesIdentificacion().get("unidadCompetencia") != null) ? pac.getSeccionesIdentificacion().get("unidadCompetencia").toString() : null;

            if (isPractico) {
                // Official PAC Práctico Coordinates
                if (!carreraNombre.isEmpty()) {
                    this._setCellText(sheet, 11, 2, carreraNombre);
                    this._setCellText(sheet, 11, 3, carreraNombre);
                }
                if (!asigNombre.isEmpty()) {
                    this._setCellText(sheet, 12, 2, asigNombre);
                    this._setCellText(sheet, 12, 3, asigNombre);
                }
                if (!codigoAsig.isEmpty()) this._setCellText(sheet, 12, 7, codigoAsig);
                if (!semestre.isEmpty()) this._setCellText(sheet, 13, 7, semestre);
                if (!docenteNombre.isEmpty()) {
                    this._setCellText(sheet, 19, 2, docenteNombre);
                    this._setCellText(sheet, 19, 3, docenteNombre);
                }
                if (justificacion != null) this._setCellText(sheet, 23, 1, justificacion);
                if (propositoGeneral != null) this._setCellText(sheet, 27, 1, propositoGeneral);
                if (competenciaGlobal != null) this._setCellText(sheet, 32, 3, competenciaGlobal);
                if (unidadCompetencia != null) this._setCellText(sheet, 33, 3, unidadCompetencia);

                // Practice Schedule Table (Starts at row 90, 0-indexed)
                if (pac != null && pac.getSesiones() != null && !pac.getSesiones().isEmpty()) {
                    int rIdx = 90;
                    for (SesionMatriz7 ses : pac.getSesiones()) {
                        Row row = sheet.getRow(rIdx);
                        if (row == null) row = sheet.createRow(rIdx);
                        if (ses.getSemana() != null) this._setCellValue(row, 1, ses.getSemana());
                        if (ses.getNroSesion() != null) this._setCellValue(row, 2, ses.getNroSesion());
                        if (ses.getUnidadTematica() != null) this._setCellValue(row, 3, ses.getUnidadTematica());
                        if (ses.getContenidoEspecifico() != null) this._setCellValue(row, 4, ses.getContenidoEspecifico());
                        if (ses.getSaberProcedimental() != null) this._setCellValue(row, 5, ses.getSaberProcedimental());
                        if (ses.getInstrumentoEvaluacion() != null) this._setCellValue(row, 6, ses.getInstrumentoEvaluacion().name());
                        if (ses.getEvidenciaAprendizaje() != null) this._setCellValue(row, 7, ses.getEvidenciaAprendizaje());
                        rIdx++;
                    }
                }
            } else {
                // Official PAC General (Teórico) Coordinates
                if (!carreraNombre.isEmpty()) {
                    this._setCellText(sheet, 11, 2, carreraNombre);
                    this._setCellText(sheet, 11, 3, carreraNombre);
                }
                if (!asigNombre.isEmpty()) {
                    this._setCellText(sheet, 12, 2, asigNombre);
                    this._setCellText(sheet, 12, 3, asigNombre);
                }
                if (!codigoAsig.isEmpty()) this._setCellText(sheet, 12, 7, codigoAsig);
                if (!semestre.isEmpty()) this._setCellText(sheet, 14, 7, semestre);
                if (!docenteNombre.isEmpty()) {
                    this._setCellText(sheet, 21, 2, docenteNombre);
                    this._setCellText(sheet, 21, 3, docenteNombre);
                }
                if (justificacion != null) this._setCellText(sheet, 25, 1, justificacion);
                if (propositoGeneral != null) this._setCellText(sheet, 29, 1, propositoGeneral);
                if (competenciaGlobal != null) this._setCellText(sheet, 34, 3, competenciaGlobal);
                if (unidadCompetencia != null) this._setCellText(sheet, 35, 3, unidadCompetencia);

                // Normalize legacy Matriz 7 header in column J (Instrumentos de Evaluación -> Resultados de Aprendizaje)
                for (int r = 40; r <= Math.min(sheet.getLastRowNum(), 110); r++) {
                    Row hRow = sheet.getRow(r);
                    if (hRow == null) continue;
                    Cell hCell = hRow.getCell(9);
                    if (hCell != null && hCell.getCellType() == org.apache.poi.ss.usermodel.CellType.STRING) {
                        String val = hCell.getStringCellValue();
                        if (val != null && val.toUpperCase().contains("INSTRUMENTO") && val.toUpperCase().contains("EVALUACION")) {
                            hCell.setCellValue("RESULTADOS DE APRENDIZAJE");
                        }
                    }
                }

                // Matriz 7 General (Starts at row 54, 0-indexed)
                if (pac != null && pac.getSesiones() != null && !pac.getSesiones().isEmpty()) {
                    int rIdx = 54;
                    for (SesionMatriz7 ses : pac.getSesiones()) {
                        Row row = sheet.getRow(rIdx);
                        if (row == null) row = sheet.createRow(rIdx);
                        if (ses.getSemana() != null) this._setCellValue(row, 1, ses.getSemana());
                        if (ses.getNroSesion() != null) this._setCellValue(row, 2, ses.getNroSesion() + "°");
                        if (ses.getContenidoEspecifico() != null) this._setCellValue(row, 4, ses.getContenidoEspecifico());
                        if (ses.getSaberConceptual() != null) this._setCellValue(row, 5, ses.getSaberConceptual());
                        if (ses.getSaberProcedimental() != null) this._setCellValue(row, 6, ses.getSaberProcedimental());
                        if (ses.getSaberActitudinal() != null) this._setCellValue(row, 7, ses.getSaberActitudinal());
                        if (ses.getCriterioDesempeno() != null) this._setCellValue(row, 8, ses.getCriterioDesempeno());
                        if (ses.getEvidenciaAprendizaje() != null) this._setCellValue(row, 9, ses.getEvidenciaAprendizaje());
                        rIdx++;
                    }
                }
            }

            return cloner.toByteArray();
        }
    }

    public byte[] exportPlanClasesXlsx(PlanDeClase plan) throws Exception {
        return exportPlanClasesXlsx(plan, null, null);
    }

    public byte[] exportPlanClasesXlsx(PlanDeClase plan, String planType) throws Exception {
        return exportPlanClasesXlsx(plan, planType, null);
    }

    public byte[] exportPlanClasesXlsx(PlanDeClase plan, String planType, Map<String, String> meta) throws Exception {
        ScuPlanClaseDto dto = new ScuPlanClaseDto();
        if (plan != null) {
            dto.setObjetivoSesion(plan.getObjetivoSesion());
            dto.setDuracionTotalMin(plan.getDuracionTotalMin());
            if (plan.getPlanType() != null && planType == null) planType = plan.getPlanType();
            if (plan.getSesion() != null) {
                dto.setSaberConceptual(plan.getSesion().getSaberConceptual());
                dto.setSaberProcedimental(plan.getSesion().getSaberProcedimental());
                dto.setSaberActitudinal(plan.getSesion().getSaberActitudinal());
                if (plan.getSesion().getContenidoEspecifico() != null) {
                    dto.setContenidoTema(plan.getSesion().getContenidoEspecifico());
                }
                if (plan.getSesion().getPac() != null && plan.getSesion().getPac().getAsignacion() != null) {
                    AsignacionDocente asig = plan.getSesion().getPac().getAsignacion();
                    if (asig.getDocente() != null) dto.setNombreDocente(asig.getDocente().getNombreCompleto());
                    if (asig.getAsignatura() != null) {
                        dto.setNombreAsignatura(asig.getAsignatura().getNombre());
                        if (asig.getAsignatura().getSemestre() != null) {
                            dto.setSemestre(asig.getAsignatura().getSemestre() + "° Semestre");
                        }
                    }
                    if (asig.getCarrera() != null) dto.setCarrera(asig.getCarrera().getNombre());
                }
            }
            if (plan.getMomentos() != null) {
                for (MomentoPedagogico m : plan.getMomentos()) {
                    dto.getMomentos().add(ScuMomentoPedagogicoDto.builder()
                            .tipoMomento(m.getTipoMomento())
                            .nombreMomento(m.getTipoMomento() != null ? m.getTipoMomento().name() : "")
                            .duracionMin(m.getDuracionMin())
                            .actividadesDocente(m.getActividadesDocente())
                            .actividadesEstudiante(m.getActividadesEstudiante())
                            .indicadorEvaluacion(m.getIndicadorEvaluacion())
                            .build());
                }
            }
        }
        return exportPlanClasesXlsx(dto, planType, meta);
    }

    public byte[] exportPlanClasesXlsx(ScuPlanClaseDto plan, String planType, Map<String, String> meta) throws Exception {
        boolean isPractico = "PRACTICO".equalsIgnoreCase(planType) || (plan != null && "PRACTICO".equalsIgnoreCase(plan.getTemplateType()));
        boolean isTeoricoPractico = "TEORICO_PRACTICO".equalsIgnoreCase(planType) || "MIXTO".equalsIgnoreCase(planType);
        String templateName = isPractico ? "template_plan_practico.xlsx"
                : (isTeoricoPractico ? "template_plan_teorico_practico.xlsx" : "template_plan_teorico.xlsx");

        String resolvedTemplate = templateName;
        try {
            this.loadTemplate(templateName);
        } catch (Exception e) {
            resolvedTemplate = isPractico ? "template_plan_practico.xlsx" : "template_plan_teorico.xlsx";
        }

        try (InputStream is = this.loadTemplate(resolvedTemplate);
             XlsxTemplateCloner cloner = new XlsxTemplateCloner(is)) {

            if (plan != null) {
                List<ScuPlanClaseDto> sheetList = (plan.getPlanes() != null && !plan.getPlanes().isEmpty())
                        ? plan.getPlanes()
                        : Collections.singletonList(plan);

                for (int i = 0; i < sheetList.size(); i++) {
                    ScuPlanClaseDto currentPlan = sheetList.get(i);
                    XSSFSheet targetSheet;
                    if (i == 0) {
                        targetSheet = cloner.getSheetAt(0);
                        if (currentPlan.getNombreHoja() != null && !currentPlan.getNombreHoja().isBlank()) {
                            try { cloner.getWorkbook().setSheetName(0, currentPlan.getNombreHoja().trim()); } catch (Exception ignored) {}
                        }
                    } else {
                        targetSheet = cloner.getWorkbook().cloneSheet(0);
                        String sheetName = (currentPlan.getNombreHoja() != null && !currentPlan.getNombreHoja().isBlank())
                                ? currentPlan.getNombreHoja().trim()
                                : ("UA-" + (i + 1));
                        try {
                            cloner.getWorkbook().setSheetName(cloner.getWorkbook().getSheetIndex(targetSheet), sheetName);
                        } catch (Exception ignored) {}
                    }

                    if (isPractico) {
                        this.populatePracticoSheet(targetSheet, currentPlan, meta);
                    } else {
                        this.populateTeoricoSheet(targetSheet, currentPlan, meta);
                    }
                }
            }

            return cloner.toByteArray();
        }
    }

    private void populatePracticoSheet(XSSFSheet sheet, ScuPlanClaseDto plan, Map<String, String> meta) {
        String carreraNombre = meta != null && meta.get("carrera") != null ? meta.get("carrera") : (plan.getCarrera() != null ? plan.getCarrera() : "");
        String asigNombre = meta != null && meta.get("asignatura") != null ? meta.get("asignatura") : (plan.getNombreAsignatura() != null ? plan.getNombreAsignatura() : "");
        String codigoAsig = meta != null && meta.get("codigo") != null ? meta.get("codigo") : "";
        String docenteNombre = meta != null && meta.get("docente") != null ? meta.get("docente") : (plan.getNombreDocente() != null ? plan.getNombreDocente() : "");
        String semestre = meta != null && meta.get("semestre") != null ? meta.get("semestre") : (plan.getSemestre() != null ? plan.getSemestre() : "");

        // 1. DATOS GENERALES (C12, G12, C13, G13, C15, C16)
        if (!docenteNombre.isEmpty()) this._setCellText(sheet, 11, 2, docenteNombre);
        if (!asigNombre.isEmpty()) this._setCellText(sheet, 11, 6, asigNombre + (!codigoAsig.isEmpty() ? " (" + codigoAsig + ")" : ""));
        if (plan.getFecha() != null) this._setCellText(sheet, 12, 2, plan.getFecha());
        if (!carreraNombre.isEmpty()) this._setCellText(sheet, 12, 6, carreraNombre);
        if (plan.getUnidadTitulo() != null) this._setCellText(sheet, 14, 2, plan.getUnidadTitulo());
        if (plan.getElementoCompetencia() != null) this._setCellText(sheet, 15, 2, plan.getElementoCompetencia());

        // 2. DATOS DE LA PRÁCTICA (C20, E20, G20, I20, C21, E21, G21)
        String tit = plan.getTituloPractica() != null ? plan.getTituloPractica() : plan.getContenidoTema();
        if (tit != null) this._setCellText(sheet, 19, 2, tit);
        if (plan.getFecha() != null) this._setCellText(sheet, 19, 4, plan.getFecha());
        this._setCellText(sheet, 19, 6, plan.getDuracionPractica() != null ? plan.getDuracionPractica() : ((plan.getDuracionTotalMin() != null ? plan.getDuracionTotalMin() : 180) + " min"));
        if (!semestre.isEmpty()) this._setCellText(sheet, 19, 8, semestre);
        if (plan.getAmbiente() != null) this._setCellText(sheet, 20, 2, plan.getAmbiente());
        if (plan.getNroEstudiantes() != null) this._setCellText(sheet, 20, 4, plan.getNroEstudiantes());
        if (!docenteNombre.isEmpty()) this._setCellText(sheet, 20, 6, docenteNombre);

        // 3. ALINEACIÓN Y RECURSOS (D25, D26, D27, D28, D29)
        String obj = plan.getObjetivoAprendizaje() != null ? plan.getObjetivoAprendizaje() : plan.getObjetivoSesion();
        if (obj != null) this._setCellText(sheet, 24, 3, obj);
        String bloom = plan.getResultadosBloom() != null ? plan.getResultadosBloom() : plan.getLogrosEsperados();
        if (bloom != null) this._setCellText(sheet, 25, 3, bloom);
        if (plan.getPreparacionMateriales() != null) this._setCellText(sheet, 26, 3, plan.getPreparacionMateriales());
        if (plan.getEquipamiento() != null) this._setCellText(sheet, 27, 3, plan.getEquipamiento());
        String eq = plan.getEquipo() != null ? plan.getEquipo() : plan.getRecursosEnsenanza();
        if (eq != null) this._setCellText(sheet, 28, 3, eq);

        // 4. MODELO METODOLÓGICO (Rows 34-37 -> 0-indexed 33-36 across cols C, F, H)
        List<ScuPlanClaseDto.FaseMetodologicaDto> fases = (plan.getPersonalData() != null && plan.getPersonalData().getFasesMetodologicas() != null && !plan.getPersonalData().getFasesMetodologicas().isEmpty())
                ? plan.getPersonalData().getFasesMetodologicas()
                : plan.getFasesMetodologicas();
        if (fases != null && !fases.isEmpty()) {
            for (int i = 0; i < Math.min(fases.size(), 4); i++) {
                ScuPlanClaseDto.FaseMetodologicaDto f = fases.get(i);
                int r = 33 + i;
                if (f.getFinalidad() != null) this._setCellText(sheet, r, 2, f.getFinalidad());
                if (f.getActividadDocente() != null) this._setCellText(sheet, r, 5, f.getActividadDocente());
                if (f.getActividadEstudiante() != null) this._setCellText(sheet, r, 7, f.getActividadEstudiante());
            }
        } else if (plan.getMomentos() != null && !plan.getMomentos().isEmpty()) {
            for (ScuMomentoPedagogicoDto m : plan.getMomentos()) {
                if (m.getTipoMomento() != null) {
                    String tipo = m.getTipoMomento().name().toUpperCase();
                    int r = -1;
                    if (tipo.contains("PREP") || tipo.contains("INICIO")) r = 33;
                    else if (tipo.contains("GUIADA")) r = 34;
                    else if (tipo.contains("AUTONOMA")) r = 35;
                    else if (tipo.contains("CIERRE")) r = 36;
                    if (r != -1) {
                        if (m.getActividadesDocente() != null) this._setCellText(sheet, r, 5, m.getActividadesDocente());
                        if (m.getActividadesEstudiante() != null) this._setCellText(sheet, r, 7, m.getActividadesEstudiante());
                    }
                }
            }
        }

        // 5. EVALUACIÓN (Row 42: Formativa, Row 43: Sumativa)
        if (plan.getEvaluacionFormativaActividad() != null) this._setCellText(sheet, 41, 2, plan.getEvaluacionFormativaActividad());
        if (plan.getEvaluacionFormativaInstrumento() != null) this._setCellText(sheet, 41, 5, plan.getEvaluacionFormativaInstrumento());
        if (plan.getEvaluacionFormativaEvidencia() != null) this._setCellText(sheet, 41, 7, plan.getEvaluacionFormativaEvidencia());

        if (plan.getEvaluacionSumativaActividad() != null) this._setCellText(sheet, 42, 2, plan.getEvaluacionSumativaActividad());
        if (plan.getEvaluacionSumativaInstrumento() != null) this._setCellText(sheet, 42, 5, plan.getEvaluacionSumativaInstrumento());
        if (plan.getEvaluacionSumativaEvidencia() != null) this._setCellText(sheet, 42, 7, plan.getEvaluacionSumativaEvidencia());

        // 6. DESARROLLO (Rows 48-54 -> 0-indexed 47-53 across cols B, C, D, F, H)
        List<ScuPlanClaseDto.DesarrolloPasoDto> pasos = (plan.getPersonalData() != null && plan.getPersonalData().getPasosDesarrollo() != null && !plan.getPersonalData().getPasosDesarrollo().isEmpty())
                ? plan.getPersonalData().getPasosDesarrollo()
                : plan.getPasosDesarrollo();
        if (pasos != null && !pasos.isEmpty()) {
            for (int i = 0; i < Math.min(pasos.size(), 7); i++) {
                ScuPlanClaseDto.DesarrolloPasoDto p = pasos.get(i);
                int r = 47 + i;
                if (p.getFaseComun() != null) this._setCellText(sheet, r, 1, p.getFaseComun());
                if (p.getTiempoMin() != null) this._setCellText(sheet, r, 2, p.getTiempoMin() + " min");
                if (p.getActividad() != null) this._setCellText(sheet, r, 3, p.getActividad());
                if (p.getRecursos() != null) this._setCellText(sheet, r, 5, p.getRecursos());
                if (p.getOtraInformacion() != null) this._setCellText(sheet, r, 7, p.getOtraInformacion());
            }
        }

        // 7. NOTAS DEL DOCENTE (Rows 59-77 -> 0-indexed 58-76 across cols B, C)
        List<ScuPlanClaseDto.NotaDocenteSesionDto> notas = (plan.getPersonalData() != null && plan.getPersonalData().getNotasDocente() != null && !plan.getPersonalData().getNotasDocente().isEmpty())
                ? plan.getPersonalData().getNotasDocente()
                : plan.getNotasDocente();
        if (notas != null && !notas.isEmpty()) {
            for (ScuPlanClaseDto.NotaDocenteSesionDto n : notas) {
                if (n != null && n.getSesionNro() != null && n.getNota() != null && !n.getNota().isBlank()) {
                    int s = (int) Math.round(n.getSesionNro());
                    if (s >= 1 && s <= 19) {
                        int r = 58 + (s - 1);
                        this._setCellText(sheet, r, 1, s + ".0");
                        this._setCellText(sheet, r, 2, n.getNota());
                    }
                }
            }
        }
    }

    private void populateTeoricoSheet(XSSFSheet sheet, ScuPlanClaseDto plan, Map<String, String> meta) {
        String carreraNombre = meta != null && meta.get("carrera") != null ? meta.get("carrera") : (plan.getCarrera() != null ? plan.getCarrera() : "");
        String asigNombre = meta != null && meta.get("asignatura") != null ? meta.get("asignatura") : (plan.getNombreAsignatura() != null ? plan.getNombreAsignatura() : "");
        String codigoAsig = meta != null && meta.get("codigo") != null ? meta.get("codigo") : "";
        String docenteNombre = meta != null && meta.get("docente") != null ? meta.get("docente") : (plan.getNombreDocente() != null ? plan.getNombreDocente() : "");

        // PLAN DE CLASES TEÓRICO
        if (!docenteNombre.isEmpty()) this._setCellText(sheet, 11, 2, docenteNombre);
        if (!asigNombre.isEmpty()) this._setCellText(sheet, 11, 6, asigNombre + (!codigoAsig.isEmpty() ? " (" + codigoAsig + ")" : ""));
        if (!carreraNombre.isEmpty()) this._setCellText(sheet, 12, 6, carreraNombre);

        if (plan.getObjetivoSesion() != null) this._setCellText(sheet, 20, 3, plan.getObjetivoSesion());
        if (plan.getSaberConceptual() != null) this._setCellText(sheet, 23, 3, plan.getSaberConceptual());
        if (plan.getSaberActitudinal() != null) this._setCellText(sheet, 24, 3, plan.getSaberActitudinal());

        // Secuencia Didáctica (5 momentos en filas 37 a 41)
        if (plan.getMomentos() != null) {
            for (ScuMomentoPedagogicoDto m : plan.getMomentos()) {
                if (m.getTipoMomento() != null) {
                    String tipo = m.getTipoMomento().name().toUpperCase();
                    int r = -1;
                    if (tipo.contains("INICIO") || tipo.contains("INTRO")) r = 37;
                    else if (tipo.contains("RESULTADO") || tipo.contains("LOGRO")) r = 38;
                    else if (tipo.contains("CONTENIDO")) r = 39;
                    else if (tipo.contains("CUERPO") || tipo.contains("DESARROLLO")) r = 40;
                    else if (tipo.contains("CIERRE") || tipo.contains("CONCLUSION")) r = 41;
                    if (r != -1) {
                        if (m.getActividadesDocente() != null) this._setCellText(sheet, r, 2, m.getActividadesDocente());
                        if (m.getDuracionMin() != null) this._setCellText(sheet, r, 7, m.getDuracionMin() + " min");
                    }
                }
            }
        }
    }

    public byte[] exportProgramaDocx(ProgramaAnalitico programa) throws Exception {
        return exportProgramaDocx(programa, null, null);
    }

    public byte[] exportProgramaDocx(ProgramaAnalitico programa, Long carreraId) throws Exception {
        return exportProgramaDocx(programa, carreraId, null);
    }

    public byte[] exportProgramaDocx(ProgramaAnalitico programa, Long carreraId, Map<String, String> meta) throws Exception {
        return exportProgramaDocx(programa, carreraId, meta, null);
    }

    public byte[] exportProgramaDocx(
            ProgramaAnalitico programa,
            Long carreraId,
            Map<String, String> meta,
            List<ScuUnidadAprendizajeDto> unitDtos) throws Exception {
        try (InputStream is = this.loadTemplate("template_programa_analitico.docx");
             DocxTemplateCloner cloner = new DocxTemplateCloner(is)) {

            XWPFDocument doc = cloner.getDocument();
            AsignacionDocente asig = (programa != null) ? programa.getAsignacion() : null;

            String carreraNombre = meta != null && meta.get("carrera") != null ? meta.get("carrera") : "";
            if (carreraNombre.isEmpty()) {
                if (carreraId != null) {
                    carreraNombre = this.carreraRepository.findById(carreraId)
                            .map(Carrera::getNombre)
                            .orElse(asig != null && asig.getCarrera() != null ? asig.getCarrera().getNombre() : "");
                } else if (asig != null && asig.getCarrera() != null) {
                    carreraNombre = asig.getCarrera().getNombre();
                }
            }

            String asigNombre = meta != null && meta.get("asignatura") != null ? meta.get("asignatura") : "";
            if (asigNombre.isEmpty() && asig != null && asig.getAsignatura() != null) {
                asigNombre = asig.getAsignatura().getNombre();
            }

            String codigoAsig = meta != null && meta.get("codigo") != null ? meta.get("codigo") : "";
            if (codigoAsig.isEmpty() && asig != null && asig.getAsignatura() != null) {
                codigoAsig = asig.getAsignatura().getCodigo();
            }

            String semestre = meta != null && meta.get("semestre") != null ? meta.get("semestre") : "";
            if (semestre.isEmpty() && asig != null && asig.getAsignatura() != null && asig.getAsignatura().getSemestre() != null) {
                semestre = asig.getAsignatura().getSemestre() + "º";
            }
            if (semestre.isEmpty()) semestre = "1º";

            String creditos = meta != null && meta.get("creditos") != null ? meta.get("creditos") : "12";
            String ht = meta != null && meta.get("horasTeoricas") != null ? meta.get("horasTeoricas") : "2";
            String hp = meta != null && meta.get("horasPracticas") != null ? meta.get("horasPracticas") : "4";
            int nHt = 2;
            int nHp = 4;
            try { nHt = Integer.parseInt(ht.replaceAll("\\D", "")); } catch (Exception ignored) {}
            try { nHp = Integer.parseInt(hp.replaceAll("\\D", "")); } catch (Exception ignored) {}
            String hsMeta = meta != null ? meta.get("horasSemestre") : null;
            String hsDigits = hsMeta != null ? hsMeta.replaceAll("\\D", "") : "";
            String hs = !hsDigits.isEmpty() ? hsDigits : String.valueOf((nHt + nHp) * 20);
            String hojasMeta = meta != null ? meta.get("hojas") : null;
            String hojas = (hojasMeta != null && !hojasMeta.isBlank()) ? hojasMeta.trim() : "3";

            // 0. Update section header (doc.getHeaderList())
            if (carreraNombre != null && !carreraNombre.isBlank()) {
                for (XWPFHeader header : doc.getHeaderList()) {
                    for (XWPFTable t : header.getTables()) {
                        for (XWPFTableRow r : t.getRows()) {
                            for (XWPFTableCell c : r.getTableCells()) {
                                for (XWPFParagraph p : c.getParagraphs()) {
                                    for (XWPFRun run : p.getRuns()) {
                                        String text = run.getText(0);
                                        if (text != null && text.contains("CARRERA:")) {
                                            run.setText("\nCARRERA: " + carreraNombre.toUpperCase(), 0);
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 1. Update Header Table (Table 0, Row 2)
            List<XWPFTable> tables = doc.getTables();
            XWPFTable headerTable = !tables.isEmpty() ? tables.get(0) : null;
            if (headerTable != null && headerTable.getRows().size() > 2) {
                XWPFTableRow row2 = headerTable.getRow(2);
                List<XWPFTableCell> cells = row2.getTableCells();
                this._setDocxCellText(cells, 0, codigoAsig);
                this._setDocxCellText(cells, 1, semestre);
                this._setDocxCellText(cells, 2, asigNombre.toUpperCase());
                this._setDocxCellText(cells, 3, creditos);
                this._setDocxCellText(cells, 4, String.valueOf(nHt));
                this._setDocxCellText(cells, 5, String.valueOf(nHp));
                this._setDocxCellText(cells, 6, hs);
                this._setDocxCellText(cells, 7, hojas);
            }

            // 2. Clear old template body paragraphs after the header table
            if (headerTable != null) {
                int totalElements = doc.getBodyElements().size();
                int tablePos = -1;
                for (int i = 0; i < totalElements; i++) {
                    if (doc.getBodyElements().get(i) == headerTable) {
                        tablePos = i;
                        break;
                    }
                }
                if (tablePos != -1) {
                    while (doc.getBodyElements().size() > tablePos + 1) {
                        doc.removeBodyElement(tablePos + 1);
                    }
                }
            }

            // 3. Render official UNITEPC Programa Analitico body (Units -> Topics -> Contents, then Bibliography)
            List<ScuUnidadAprendizajeDto> effectiveUnits = new java.util.ArrayList<>();
            if (unitDtos != null && !unitDtos.isEmpty()) {
                effectiveUnits.addAll(unitDtos);
            } else if (programa != null && programa.getUnidades() != null && !programa.getUnidades().isEmpty()) {
                int idx = 1;
                for (UnidadAprendizaje u : programa.getUnidades()) {
                    effectiveUnits.add(new ScuUnidadAprendizajeDto(
                            u.getId(),
                            u.getNumeroUnidad() != null ? u.getNumeroUnidad() : idx,
                            u.getTitulo(),
                            u.getSaberesConceptuales(),
                            u.getSaberesProcedimentales(),
                            u.getSaberesActitudinales(),
                            u.getCriteriosDesempeno(),
                            u.getHorasAcademicas()));
                    idx++;
                }
            }

            int globalTemaSeq = 1;
            if (!effectiveUnits.isEmpty()) {
                int uIdx = 1;
                for (ScuUnidadAprendizajeDto u : effectiveUnits) {
                    int uNum = u.getNumeroUnidad() != null ? u.getNumeroUnidad() : uIdx;
                    String rawTitle = u.getTitulo() != null ? u.getTitulo().trim() : "";
                    String unitHeading;
                    if (rawTitle.matches("(?i)^UNIDAD(\\s+DE\\s+APRENDIZAJE)?\\s+.*")) {
                        unitHeading = rawTitle;
                    } else if (!rawTitle.isEmpty()) {
                        unitHeading = "UNIDAD " + uNum + ": " + rawTitle;
                    } else {
                        unitHeading = "UNIDAD " + uNum + ": Contenido Temático";
                    }
                    this._addDocxSectionHeading(doc, unitHeading);

                    List<ScuTemaAnaliticoDto> temas = u.getTemas();
                    if (temas != null && !temas.isEmpty()) {
                        for (ScuTemaAnaliticoDto t : temas) {
                            int tNum = (t.getNumeroTema() != null && t.getNumeroTema() > 0)
                                    ? t.getNumeroTema()
                                    : globalTemaSeq;
                            globalTemaSeq = Math.max(globalTemaSeq + 1, tNum + 1);
                            String tTitle = t.getTitulo() != null ? t.getTitulo().trim() : "";
                            String topicHeading = tTitle.matches("(?i)^Tema\\s+\\d+.*")
                                    ? tTitle
                                    : ("Tema " + tNum + ": " + tTitle);
                            this._addDocxSubHeading(doc, topicHeading);

                            if (t.getContenido() != null && !t.getContenido().isBlank()) {
                                for (String rawLine : t.getContenido().split("\\r?\\n")) {
                                    String cleanLine = rawLine.trim().replaceFirst("^[•\\-*]+\\s*", "");
                                    if (!cleanLine.isEmpty()) {
                                        this._addDocxBullet(doc, cleanLine);
                                    }
                                }
                            }
                        }
                    } else {
                        if (u.getSaberesConceptuales() != null && !u.getSaberesConceptuales().isBlank()) {
                            this._addDocxBullet(doc, "Saberes Conceptuales: " + u.getSaberesConceptuales().trim());
                        }
                        if (u.getSaberesProcedimentales() != null && !u.getSaberesProcedimentales().isBlank()) {
                            this._addDocxBullet(doc, "Saberes Procedimentales: " + u.getSaberesProcedimentales().trim());
                        }
                        if (u.getSaberesActitudinales() != null && !u.getSaberesActitudinales().isBlank()) {
                            this._addDocxBullet(doc, "Saberes Actitudinales: " + u.getSaberesActitudinales().trim());
                        }
                        if (u.getCriteriosDesempeno() != null && !u.getCriteriosDesempeno().isBlank()) {
                            this._addDocxBullet(doc, "Criterios de Desempeño: " + u.getCriteriosDesempeno().trim());
                        }
                    }
                    uIdx++;
                }
            } else {
                for (int uNum = 1; uNum <= 4; uNum++) {
                    this._addDocxSectionHeading(doc, "UNIDAD " + uNum + ": ");
                    this._addDocxSubHeading(doc, "Tema " + uNum + ": ");
                }
            }

            List<Bibliografia> basicas = new java.util.ArrayList<>();
            List<Bibliografia> complementarias = new java.util.ArrayList<>();
            if (programa != null && programa.getBibliografia() != null) {
                for (Bibliografia b : programa.getBibliografia()) {
                    if ("COMPLEMENTARIA".equalsIgnoreCase(b.getTipo())) {
                        complementarias.add(b);
                    } else {
                        basicas.add(b);
                    }
                }
            }

            this._addDocxSectionHeading(doc, "BIBLIOGRAFÍA. –");
            if (!basicas.isEmpty()) {
                for (Bibliografia b : basicas) {
                    String cita = b.getCitaApa() != null && !b.getCitaApa().isBlank()
                            ? b.getCitaApa().trim()
                            : (b.getAutor() != null ? b.getAutor() + " (" + b.getAnio() + "). " + b.getTitulo() : b.getTitulo());
                    if (cita != null && !cita.isBlank()) {
                        this._addDocxBullet(doc, cita);
                    }
                }
            } else {
                this._addDocxBodyParagraph(doc, "");
            }

            this._addDocxSectionHeading(doc, "BIBLIOGRAFÍA COMPLEMENTARIA. –");
            if (!complementarias.isEmpty()) {
                for (Bibliografia b : complementarias) {
                    String cita = b.getCitaApa() != null && !b.getCitaApa().isBlank()
                            ? b.getCitaApa().trim()
                            : (b.getAutor() != null ? b.getAutor() + " (" + b.getAnio() + "). " + b.getTitulo() : b.getTitulo());
                    if (cita != null && !cita.isBlank()) {
                        this._addDocxBullet(doc, cita);
                    }
                }
            } else {
                this._addDocxBodyParagraph(doc, "");
            }

            return cloner.toByteArray();
        }
    }

    private void _setDocxCellText(List<XWPFTableCell> cells, int index, String text) {
        if (cells == null || index < 0 || index >= cells.size()) {
            return;
        }
        XWPFTableCell cell = cells.get(index);
        while (cell.getParagraphs().size() > 1) {
            cell.removeParagraph(1);
        }
        XWPFParagraph p = cell.getParagraphs().isEmpty() ? cell.addParagraph() : cell.getParagraphs().get(0);
        while (!p.getRuns().isEmpty()) {
            p.removeRun(0);
        }
        XWPFRun r = p.createRun();
        r.setText(text != null ? text : "");
        r.setFontFamily("Calibri");
        r.setFontSize(10);
    }

    private void _addDocxSectionHeading(XWPFDocument doc, String title) {
        XWPFParagraph p = doc.createParagraph();
        p.setSpacingBefore(200);
        p.setSpacingAfter(80);
        XWPFRun r = p.createRun();
        r.setBold(true);
        r.setFontSize(11);
        r.setFontFamily("Calibri");
        r.setColor("1E3A8A");
        r.setText(title);
    }

    private void _addDocxSubHeading(XWPFDocument doc, String title) {
        XWPFParagraph p = doc.createParagraph();
        p.setSpacingBefore(120);
        p.setSpacingAfter(60);
        XWPFRun r = p.createRun();
        r.setBold(true);
        r.setFontSize(10);
        r.setFontFamily("Calibri");
        r.setText(title);
    }

    private void _addDocxBodyParagraph(XWPFDocument doc, String text) {
        XWPFParagraph p = doc.createParagraph();
        p.setSpacingAfter(80);
        XWPFRun r = p.createRun();
        r.setFontSize(10);
        r.setFontFamily("Calibri");
        r.setText(text != null ? text : "");
    }

    private void _addDocxBullet(XWPFDocument doc, String text) {
        XWPFParagraph p = doc.createParagraph();
        p.setSpacingAfter(40);
        p.setIndentationLeft(360);
        XWPFRun bullet = p.createRun();
        bullet.setText("• ");
        bullet.setBold(true);
        bullet.setFontFamily("Calibri");
        XWPFRun r = p.createRun();
        r.setFontSize(9);
        r.setFontFamily("Calibri");
        r.setText(text != null ? text : "");
    }

    private void _setCellText(XSSFSheet sheet, int r, int c, String text) {
        Row row = sheet.getRow(r);
        if (row == null) row = sheet.createRow(r);
        Cell cell = row.getCell(c);
        if (cell == null) cell = row.createCell(c);
        cell.setCellValue(text != null ? text : "");
    }

    private void _setCellValue(Row row, int c, Object val) {
        Cell cell = row.getCell(c);
        if (cell == null) cell = row.createCell(c);
        if (val instanceof Number) {
            cell.setCellValue(((Number) val).doubleValue());
        } else {
            cell.setCellValue(val != null ? val.toString() : "");
        }
    }
}
