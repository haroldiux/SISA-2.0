package bo.edu.unitepc.sisa.infrastructure.office;

import bo.edu.unitepc.sisa.api.request.ScuPacRequest;
import bo.edu.unitepc.sisa.api.request.ScuSesionMatriz7Dto;
import bo.edu.unitepc.sisa.domain.enums.HitoEvaluativo;
import bo.edu.unitepc.sisa.domain.enums.InstrumentoEvaluacion;
import bo.edu.unitepc.sisa.domain.enums.TipoSesion;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dynamic Semantic Anchor PAC Excel Parser.
 * Uses semantic label-anchors and column contracts rather than hardcoded row numbers.
 * Resilient to variable numbers of units, competence elements, justification paragraphs, and sessions.
 */
@Component
public class PacExcelParser {

    public ScuPacRequest parsePac(InputStream in, Long asignacionId) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(in)) {
            ScuPacRequest req = new ScuPacRequest();
            req.setAsignacionId(asignacionId);
            List<ScuSesionMatriz7Dto> bestSessions = new ArrayList<>();

            for (int si = 0; si < wb.getNumberOfSheets(); si++) {
                XSSFSheet sh = wb.getSheetAt(si);
                if (sh.getSheetName().toUpperCase().contains("EJEMPLO")) continue;

                List<ScuSesionMatriz7Dto> sheetSessions = new ArrayList<>();
                parseSheetDynamic(sh, req, sheetSessions);
                if (sheetSessions.size() > bestSessions.size()) {
                    bestSessions = sheetSessions;
                }
            }

            req.setMatriz7(bestSessions);
            return req;
        }
    }

    private void parseSheetDynamic(XSSFSheet sh, ScuPacRequest req, List<ScuSesionMatriz7Dto> outSessions) {
        String currentSection = null;
        int currentWeek = 1;
        LocalDate currentWeekDate = LocalDate.now();
        String currentUnit = "";

        StringBuilder justBuilder = new StringBuilder();
        StringBuilder propBuilder = new StringBuilder();
        StringBuilder metBuilder = new StringBuilder();
        StringBuilder evalBuilder = new StringBuilder();
        StringBuilder normBuilder = new StringBuilder();
        StringBuilder bibBuilder = new StringBuilder();

        int nroTemaCol = 3;
        int titTemaCol = 4;
        int concCol = 5;
        int procCol = 6;
        int actCol = 7;
        int critCol = 8;
        int resultadoCol = 9;


        for (int r = 0; r <= sh.getLastRowNum(); r++) {
            Row row = sh.getRow(r);
            if (row == null) continue;

            String colB = cellStr(row, 1); // Column B (idx 1)
            String colC = cellStr(row, 2); // Column C (idx 2)
            String colD = cellStr(row, 3); // Column D (idx 3)
            String colF = cellStr(row, 5); // Column F (idx 5)

            // Detect Main Section Boundaries
            if (matchesAnchor(colB, "1.- Identificación", "1. Identificación", "1. IDENTIFICACIÓN", "1. DATOS GENERALES", "1.- DATOS GENERALES")) {
                currentSection = "SEC_1";
            } else if (matchesAnchor(colB, "2.- Docente", "2. Docente", "2. DOCENTE", "2. INFORMACIÓN DOCENTE", "2.- INFORMACIÓN DOCENTE", "2. INFORMACION DOCENTE")) {
                currentSection = "SEC_2";
            } else if (matchesAnchor(colB, "3.- Justificación", "3. Justificación", "3. JUSTIFICACIÓN", "3. JUSTIFICACION")) {
                currentSection = "SEC_3";
                continue;
            } else if (matchesAnchor(colB, "4.- Propósito", "4. Propósito", "4. PROPÓSITO", "4. PROPOSITO")) {
                currentSection = "SEC_4";
                continue;
            } else if (matchesAnchor(colB, "5.- Competencias", "5. Competencias", "5. COMPETENCIAS")) {
                currentSection = "SEC_5";
            } else if (matchesAnchor(colB, "6.- Elementos", "6. Elementos", "6. ELEMENTOS")) {
                currentSection = "SEC_6";
            } else if (matchesAnchor(colB, "8. CRONOGRAMA SEMESTRAL", "8.- CRONOGRAMA SEMESTRAL", "CRONOGRAMA SEMESTRAL DE LA PRÁCTICA", "CRONOGRAMA SEMESTRAL DE LA PRACTICA")) {
                currentSection = "SEC_8_PRACTICO";
            } else if (matchesAnchor(colB, "7.- Estructura", "7. Estructura", "7. ESTRUCTURA", "CRONOGRAMA")) {
                currentSection = "SEC_7";
            } else if (matchesAnchor(colB, "8. Metodología", "8.- Metodología", "8. METODOLOGÍA", "8. METODOLOGIA")) {
                currentSection = "SEC_8";
                continue;
            } else if (matchesAnchor(colB, "9. Sistema", "9.- Sistema", "9. SISTEMA")) {
                currentSection = "SEC_9";
                continue;
            } else if (matchesAnchor(colB, "10. REGLAMENTO", "10.- REGLAMENTO", "10. NORMATIVA", "10.- NORMATIVA", "12.- Criterios", "12. Criterios", "12. CRITERIOS", "12.- Normativa")) {
                currentSection = "SEC_12";
                continue;
            } else if (matchesAnchor(colB, "11. BIBLIOGRAFÍA", "11.- BIBLIOGRAFÍA", "11. BIBLIOGRAFIA", "14.- Bibliografía", "14. Bibliografía", "14. BIBLIOGRAFÍA")) {
                currentSection = "SEC_14";
                continue;
            }


            // Extract based on semantic key search inside the row
            if ("SEC_1".equals(currentSection)) {
                for (int c = 0; c < row.getLastCellNum(); c++) {
                    String val = cellStr(row, c).toUpperCase();
                    if (!val.contains(":")) continue;
                    String nextVal = cellStr(row, c + 1);
                    if (nextVal.isBlank()) continue;
                    if (val.contains("ASIGNATURA:") && !val.startsWith("1.")) req.setNombreAsignatura(nextVal);
                    else if (val.contains("CÓDIGO:") || val.contains("CODIGO:")) req.setCodigoAsignatura(nextVal);
                    else if (val.contains("CARRERA:")) req.setCarrera(nextVal);
                    else if (val.contains("TIPO DE CURSO:")) req.setTipoCurso(nextVal);
                    else if (val.contains("MODALIDAD:")) req.setModalidad(nextVal);
                    else if (val.contains("SEMESTRE:")) req.setSemestre(nextVal);
                    else if (val.contains("PRE-REQUISITO:") || val.contains("PRERREQUISITO:")) req.setPreRequisito(nextVal);
                    else if (val.contains("CRÉDITOS:") || val.contains("CREDITOS:")) req.setCreditos(nextVal);
                    else if (val.contains("CARGA HORARIA")) req.setCargaHorariaTotal(nextVal);
                    else if (val.contains("HORAS TEÓRICAS") || val.contains("HORAS TEORICAS") || val.contains("HORAS T/P")) req.setHorasTeoricasPracticas(nextVal);
                    else if (val.contains("SESIONES SEMANALES:")) req.setSesionesSemanales(nextVal);
                }
            } else if ("SEC_2".equals(currentSection)) {
                for (int c = 0; c < row.getLastCellNum(); c++) {
                    String val = cellStr(row, c).toLowerCase();
                    if (val.contains("nombre del docente:")) req.setNombreDocente(cellStr(row, c + 1));
                    else if (val.contains("email") || val.contains("correo")) req.setEmailDocente(cellStr(row, c + 1));
                    else if (val.contains("formación:") || val.contains("formacion:")) req.setFormacionDocente(cellStr(row, c + 1));
                    else if (val.contains("teléfono:") || val.contains("telefono:")) req.setTelefonoDocente(cellStr(row, c + 1));
                }
            } else if ("SEC_3".equals(currentSection)) {
                if (!colB.isEmpty() && !colB.startsWith("4.-") && !colB.startsWith("4.")) {
                    if (justBuilder.length() > 0) justBuilder.append("\n");
                    justBuilder.append(colB);
                }
            } else if ("SEC_4".equals(currentSection)) {
                if (!colB.isEmpty() && !colB.startsWith("5.-") && !colB.startsWith("5.")) {
                    if (propBuilder.length() > 0) propBuilder.append("\n");
                    propBuilder.append(colB);
                }
            } else if ("SEC_5".equals(currentSection)) {
                if (colB.contains("Competencia Global")) {
                    String cg = !colD.isEmpty() ? colD : colC;
                    if (!cg.isEmpty()) req.setCompetenciaGlobal(cg);
                } else if (colB.contains("Unidad de Competencia")) {
                    String uc = !colD.isEmpty() ? colD : colC;
                    if (!uc.isEmpty()) req.setUnidadCompetencia(uc);
                }
            } else if ("SEC_6".equals(currentSection)) {
                if (colB.toLowerCase().contains("elemento de competencia")) {
                    String val = !colD.isEmpty() ? colD : (!colC.isEmpty() ? colC : cellStr(row, 4));
                    if (!val.isBlank()) {
                        req.getElementosCompetencia().add(val.trim());
                        if (colB.contains("1") && req.getElementoCompetencia1() == null) {
                            req.setElementoCompetencia1(val.trim());
                        } else if (colB.contains("2") && req.getElementoCompetencia2() == null) {
                            req.setElementoCompetencia2(val.trim());
                        }
                    }
                }
            } else if ("SEC_7".equals(currentSection)) {
                if (colB.toUpperCase().startsWith("UNIDAD ") || colB.toUpperCase().startsWith("UNIDAD:")) {
                    currentUnit = colB.trim();
                }

                // Detect dynamic Matriz 7 header columns (supports both Resultados de Aprendizaje and legacy Instrumentos de Evaluación)
                if (isMatriz7HeaderRow(row)) {
                    for (int c = 0; c < row.getLastCellNum(); c++) {
                        String hdr = normalizeHeader(cellStr(row, c));
                        if (hdr.isEmpty()) continue;
                        if (hdr.contains("N TEMA") || hdr.contains("N° TEMA") || hdr.contains("NO TEMA") || hdr.equals("TEMA")) {
                            nroTemaCol = c;
                        } else if (hdr.contains("TITULO DEL TEMA") || hdr.contains("TEMA ESPECIFICO") || hdr.contains("CONTENIDO")) {
                            titTemaCol = c;
                        } else if (hdr.contains("CONCEPTUAL")) {
                            concCol = c;
                        } else if (hdr.contains("PROCEDIMENTAL")) {
                            procCol = c;
                        } else if (hdr.contains("ACTITUDINAL")) {
                            actCol = c;
                        } else if (hdr.contains("CRITERIO")) {
                            critCol = c;
                        } else if (hdr.contains("RESULTADO") || hdr.contains("INSTRUMENTO") || hdr.contains("EVIDENCIA")) {
                            resultadoCol = c;
                        }
                    }
                    continue;
                }

                // Check if this row updates the week number in Col B
                Integer parsedWeek = parseNumericWeek(colB);
                if (parsedWeek != null) {
                    currentWeek = parsedWeek;
                    LocalDate wd = parseDateFromCells(colB);
                    if (wd != null) currentWeekDate = wd;
                }

                // Check if Col C contains a session ordinal (e.g. "1°", "2°", "3°" ...)
                Integer nroSes = parseOrdinal(colC);
                if (nroSes != null) {
                    String nroTema = cellStr(row, nroTemaCol);
                    String titTema = cellStr(row, titTemaCol);
                    String conc    = cellStr(row, concCol);
                    String proc    = cellStr(row, procCol);
                    String act     = cellStr(row, actCol);
                    String crit    = cellStr(row, critCol);
                    String resApr  = cellStr(row, resultadoCol);

                    String ut = currentUnit;
                    if (ut == null || ut.isEmpty()) {
                        ut = !nroTema.isEmpty() ? nroTema : ("Unidad " + (Math.min((currentWeek - 1) / 5 + 1, 4)));
                    }

                    String temaEsp;
                    if (!nroTema.isEmpty() && !titTema.isEmpty()) {
                        String cleanNro = nroTema.trim();
                        if (!cleanNro.endsWith(":") && !cleanNro.endsWith("-")) {
                            cleanNro += ":";
                        }
                        temaEsp = cleanNro + " " + titTema.trim();
                    } else if (!titTema.isEmpty()) {
                        temaEsp = titTema.trim();
                    } else if (!nroTema.isEmpty()) {
                        temaEsp = nroTema.trim();
                    } else {
                        temaEsp = "";
                    }

                    TipoSesion t = (nroTema + " " + titTema).toUpperCase().contains("PRACT") ? TipoSesion.PRACTICA : TipoSesion.TEORICA;
                    LocalDate sesDate = parseDateFromCells(colC, colB);
                    if (sesDate == null) sesDate = currentWeekDate;

                    outSessions.add(ScuSesionMatriz7Dto.builder()
                        .semana(currentWeek)
                        .nroSesion(nroSes)
                        .fechaProgramada(sesDate)
                        .tipoSesion(t)
                        .unidadTematica(ut)
                        .contenidoEspecifico(temaEsp)
                        .saberConceptual(conc)
                        .saberProcedimental(proc)
                        .saberActitudinal(act)
                        .criterioDesempeno(crit)
                        .resultadoAprendizaje(resApr)
                        .evidenciaAprendizaje(resApr)
                        .instrumentoEvaluacion(instrEnum(resApr))
                        .hitoEvaluativo(hitoEnum(nroTema + " " + titTema))
                        .build());
                }
            } else if ("SEC_8_PRACTICO".equals(currentSection)) {
                Integer parsedWeek = parseNumericWeek(colB);
                if (parsedWeek != null) {
                    String tit = cellStr(row, 2); // Col C
                    String act = cellStr(row, 4); // Col E
                    String proc = cellStr(row, 6); // Col G
                    String inst = cellStr(row, 8); // Col I
                    String evid = cellStr(row, 9); // Col J
                    LocalDate sesDate = parseDateFromCells(colB, colC);
                    if (sesDate == null) sesDate = LocalDate.now();

                    outSessions.add(ScuSesionMatriz7Dto.builder()
                            .semana(parsedWeek)
                            .nroSesion(outSessions.size() + 1)
                            .fechaProgramada(sesDate)
                            .tipoSesion(TipoSesion.PRACTICA)
                            .unidadTematica(!tit.isBlank() ? tit : ("Práctica Semana " + parsedWeek))
                            .contenidoEspecifico(!act.isBlank() ? act : tit)
                            .saberConceptual(tit)
                            .saberProcedimental(proc)
                            .saberActitudinal("Responsabilidad y bioseguridad")
                            .criterioDesempeno(proc)
                            .evidenciaAprendizaje(!evid.isBlank() ? evid : "Guía evaluada")
                            .instrumentoEvaluacion(instrEnum(inst))
                            .hitoEvaluativo(parsedWeek == 7 ? HitoEvaluativo.PRIMER_PARCIAL : (parsedWeek == 13 ? HitoEvaluativo.SEGUNDO_PARCIAL : (parsedWeek == 18 ? HitoEvaluativo.EXAMEN_FINAL : HitoEvaluativo.REGULAR)))
                            .build());
                }
            } else if ("SEC_8".equals(currentSection)) {
                if (colB.contains("En el Aula:")) {
                    req.setMetodologiaAula(colC);
                } else if (!colB.isEmpty() && !colB.toUpperCase().startsWith("8.") && !colB.toUpperCase().startsWith("9.")) {
                    if (metBuilder.length() > 0) metBuilder.append("\n");
                    metBuilder.append(colB);
                }
            } else if ("SEC_9".equals(currentSection)) {
                if (!colB.isEmpty() && !colB.startsWith("10.") && !colB.startsWith("11.") && !colB.startsWith("12.")) {
                    String textB = colB;
                    if (textB.contains("1er Parcial") || textB.contains("Nota teórica") || textB.contains("parámetros")) {
                        parseEvaluationScores(textB, req);
                        textB = cleanEvaluationTable(textB);
                    }
                    if (!textB.isBlank() && !textB.toUpperCase().startsWith("9. SISTEMA")) {
                        if (evalBuilder.length() > 0) evalBuilder.append("\n\n");
                        evalBuilder.append(textB);
                    }
                    if (!colF.isEmpty()) {
                        if (evalBuilder.length() > 0) evalBuilder.append("\n\n");
                        evalBuilder.append(colF);
                    }
                }
            } else if ("SEC_12".equals(currentSection)) {
                String normLine = !colF.isEmpty() ? colF : colB;
                if (!normLine.isEmpty() && !normLine.startsWith("10.") && !normLine.startsWith("11.") && !normLine.startsWith("12.") && !normLine.startsWith("13.") && !normLine.startsWith("14.")) {
                    if (normBuilder.length() > 0) normBuilder.append("\n");
                    normBuilder.append(normLine);
                }
            } else if ("SEC_14".equals(currentSection)) {
                if (!colB.isEmpty()) {
                    if (bibBuilder.length() > 0) bibBuilder.append("\n\n");
                    bibBuilder.append(colB);
                }
            }
        }

        if (justBuilder.length() > 0 && (req.getJustificacion() == null || req.getJustificacion().isEmpty())) {
            req.setJustificacion(justBuilder.toString());
        }
        if (propBuilder.length() > 0 && (req.getPropositoGeneral() == null || req.getPropositoGeneral().isEmpty())) {
            req.setPropositoGeneral(propBuilder.toString());
        }
        if (metBuilder.length() > 0 && (req.getMetodologiaAula() == null || req.getMetodologiaAula().isBlank())) {
            req.setMetodologiaAula(metBuilder.toString());
        }
        if (evalBuilder.length() > 0 && (req.getSistemaEvaluacion() == null || req.getSistemaEvaluacion().isEmpty())) {
            req.setSistemaEvaluacion(evalBuilder.toString());
        }
        if (normBuilder.length() > 0 && (req.getNormativaCurso() == null || req.getNormativaCurso().isEmpty())) {
            req.setNormativaCurso(normBuilder.toString());
        }
        if (bibBuilder.length() > 0 && (req.getBibliografiaOficial() == null || req.getBibliografiaOficial().isEmpty())) {
            req.setBibliografiaOficial(bibBuilder.toString());
        }

        // Persist parsed metadata and narrative sections into seccionesIdentificacion JSONB
        Map<String, Object> sec = req.getSeccionesIdentificacion();
        if (sec == null) {
            sec = new LinkedHashMap<>();
            req.setSeccionesIdentificacion(sec);
        }
        putIfText(sec, "carrera", req.getCarrera());
        putIfText(sec, "asignatura", req.getNombreAsignatura());
        putIfText(sec, "codigo", req.getCodigoAsignatura());
        putIfText(sec, "tipoCurso", req.getTipoCurso());
        putIfText(sec, "modalidad", req.getModalidad());
        putIfText(sec, "semestre", req.getSemestre());
        putIfText(sec, "preRequisito", req.getPreRequisito());
        putIfText(sec, "creditos", req.getCreditos());
        putIfText(sec, "cargaHorariaTotal", req.getCargaHorariaTotal());
        putIfText(sec, "horasTeoricasPracticas", req.getHorasTeoricasPracticas());
        putIfText(sec, "sesionesSemanales", req.getSesionesSemanales());
        putIfText(sec, "docente", req.getNombreDocente());
        putIfText(sec, "emailDocente", req.getEmailDocente());
        putIfText(sec, "formacionDocente", req.getFormacionDocente());
        putIfText(sec, "telefonoDocente", req.getTelefonoDocente());
        putIfText(sec, "justificacion", req.getJustificacion());
        putIfText(sec, "propositoGeneral", req.getPropositoGeneral());
        putIfText(sec, "competenciaGlobal", req.getCompetenciaGlobal());
        putIfText(sec, "unidadCompetencia", req.getUnidadCompetencia());
        if (req.getElementosCompetencia() != null && !req.getElementosCompetencia().isEmpty()) {
            sec.put("elementosCompetencia", new ArrayList<>(req.getElementosCompetencia()));
        }
        putIfText(sec, "metodologiaAula", req.getMetodologiaAula());
        putIfText(sec, "sistemaEvaluacion", req.getSistemaEvaluacion());
        putIfText(sec, "normativaCurso", req.getNormativaCurso());
        putIfText(sec, "bibliografiaOficial", req.getBibliografiaOficial());

        if (req.getMetodologiaAula() != null && !req.getMetodologiaAula().isBlank()
                && (req.getEstrategiasMetodologicas() == null || req.getEstrategiasMetodologicas().isEmpty())) {
            req.getEstrategiasMetodologicas().add(req.getMetodologiaAula());
        }
        if (req.getNormativaCurso() != null && !req.getNormativaCurso().isBlank()
                && (req.getNormasCurso() == null || req.getNormasCurso().isEmpty())) {
            req.getNormasCurso().add(req.getNormativaCurso());
        }
    }

    private void putIfText(Map<String, Object> target, String key, String value) {
        if (value != null && !value.isBlank()) {
            target.put(key, value.trim());
        }
    }


    private boolean isMatriz7HeaderRow(Row row) {
        if (row == null) return false;
        boolean hasCriterio = false;
        boolean hasLastCol = false;
        for (int c = 0; c < row.getLastCellNum(); c++) {
            String h = normalizeHeader(cellStr(row, c));
            if (h.contains("CRITERIO")) hasCriterio = true;
            if (h.contains("RESULTADO") || h.contains("INSTRUMENTO")) hasLastCol = true;
        }
        return hasCriterio && hasLastCol;
    }

    private String normalizeHeader(String s) {
        if (s == null || s.isBlank()) return "";
        return Normalizer.normalize(s.toUpperCase().trim(), Normalizer.Form.NFD)
                .replaceAll("[\\p{InCombiningDiacriticalMarks}]", "")
                .replaceAll("\\s+", " ");
    }

    private boolean matchesAnchor(String text, String... anchors) {
        if (text == null || text.isBlank()) return false;
        String t = text.trim().toUpperCase();
        for (String a : anchors) {
            if (t.contains(a.toUpperCase())) return true;
        }
        return false;
    }

    private Integer parseNumericWeek(String text) {
        if (text == null || text.isBlank()) return null;
        Pattern p = Pattern.compile("^(\\d+)");
        Matcher m = p.matcher(text.trim());
        if (m.find()) {
            try {
                int w = Integer.parseInt(m.group(1));
                return (w >= 1 && w <= 30) ? w : null;
            } catch (Exception ignored) {}
        }
        return null;
    }

    private LocalDate parseDateFromCells(String... texts) {
        Pattern p = Pattern.compile("(\\d{1,2})/(\\d{1,2})/(\\d{2,4})");
        for (String t : texts) {
            if (t == null || t.isBlank()) continue;
            Matcher m = p.matcher(t);
            if (m.find()) {
                try {
                    int d = Integer.parseInt(m.group(1));
                    int mo = Integer.parseInt(m.group(2));
                    int y = Integer.parseInt(m.group(3));
                    if (y < 100) y += 2000;
                    return LocalDate.of(y, mo, d);
                } catch (Exception ignored) {}
            }
        }
        return null;
    }

    private String cellStr(Row row, int colIndex) {
        if (row == null) return "";
        Cell c = row.getCell(colIndex);
        return rawStr(c);
    }

    private String rawStr(Cell cell) {
        if (cell == null) return "";
        String s = "";
        if (cell.getCellType() == CellType.STRING) s = cell.getStringCellValue().trim();
        else if (cell.getCellType() == CellType.NUMERIC) {
            double v = cell.getNumericCellValue();
            s = (v == Math.floor(v)) ? String.valueOf((long) v) : String.valueOf(v);
        }
        return cleanText(s);
    }

    private String cleanText(String str) {
        if (str == null || str.isEmpty()) return "";
        return str.replace("_x0093_", "\"")
                  .replace("_x0094_", "\"")
                  .replace("_x0092_", "'")
                  .replace("_x0091_", "'")
                  .replace("_x0096_", "-")
                  .replace("_x0097_", "-")
                  .replace("\u0093", "\"")
                  .replace("\u0094", "\"")
                  .replace("\u0092", "'")
                  .replace("\u0091", "'")
                  .replace("\u0096", "-")
                  .replace("\u0097", "-")
                  .replaceAll("[\\u007F-\\u009F]", "")
                  .trim();
    }

    private Integer parseOrdinal(String s) {
        if (s == null || s.isBlank()) return null;
        String trimmed = s.trim();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d+)").matcher(trimmed);
        if (m.find()) {
            try {
                int v = Integer.parseInt(m.group(1));
                return (v >= 1 && v <= 80) ? v : null;
            } catch (Exception ignored) {}
        }
        String d = trimmed.replaceAll("[^0-9]", "");
        if (!d.isEmpty()) {
            try {
                int v = Integer.parseInt(d);
                return (v >= 1 && v <= 80) ? v : null;
            } catch (Exception e) { return null; }
        }
        return null;
    }


    private InstrumentoEvaluacion instrEnum(String v) {
        if (v == null || v.isBlank()) return InstrumentoEvaluacion.RUBRICA;
        String n = v.toUpperCase();
        if (n.contains("COTEJO")) return InstrumentoEvaluacion.LISTA_COTEJO;
        if (n.contains("ESCRIT") || n.contains("EXAMEN") || n.contains("PRUEBA") || n.contains("CUESTIONARIO") || n.contains("SOLUCIONARIO") || n.contains("CLAVE")) return InstrumentoEvaluacion.PRUEBA_ESCRITA;
        if (n.contains("ESTIMAT") || n.contains("ESCALA") || n.contains("RANGO") || n.contains("APRECIACI") || n.contains("GUÍA") || n.contains("GUIA") || n.contains("REGISTRO") || n.contains("360")) return InstrumentoEvaluacion.ESCALA_ESTIMATIVA;
        return InstrumentoEvaluacion.RUBRICA;
    }

    private HitoEvaluativo hitoEnum(String label) {
        if (label == null) return HitoEvaluativo.REGULAR;
        String n = label.toUpperCase();
        if (n.contains("FINAL")) return HitoEvaluativo.EXAMEN_FINAL;
        if (n.contains("2DO") || n.contains("SEGUNDO")) return HitoEvaluativo.SEGUNDO_PARCIAL;
        if (n.contains("1ER") || n.contains("PRIMER")) return HitoEvaluativo.PRIMER_PARCIAL;
        if (n.contains("INSTANCIA")) return HitoEvaluativo.SEGUNDA_INSTANCIA;
        return HitoEvaluativo.REGULAR;
    }

    private void parseEvaluationScores(String text, ScuPacRequest req) {
        if (text == null) return;
        Pattern p = Pattern.compile("(\\d+)\\s+(\\d+)\\s+(\\d+)\\s+(\\d+)\\s+(\\d+)\\s+(\\d+)");
        Matcher m = p.matcher(text);
        if (m.find()) {
            try {
                req.setP1NotaTeorica(Integer.parseInt(m.group(1)));
                req.setP1NotaPractica(Integer.parseInt(m.group(2)));
                req.setP2NotaTeorica(Integer.parseInt(m.group(3)));
                req.setP2NotaPractica(Integer.parseInt(m.group(4)));
                req.setEfNotaTeorica(Integer.parseInt(m.group(5)));
                req.setEfNotaPractica(Integer.parseInt(m.group(6)));
            } catch (Exception ignored) {}
        }
    }

    private String cleanEvaluationTable(String text) {
        if (text == null) return "";
        String cleaned = text.replaceAll("(?s)1er Parcial.*?Nota práctica\\s*\\n\\s*\\d+\\s+\\d+\\s+\\d+\\s+\\d+\\s+\\d+\\s+\\d+", "");
        cleaned = cleaned.replaceAll("La evaluación considera los siguientes parámetros:\\s*", "");
        return cleaned.trim();
    }
}


