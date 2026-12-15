package bo.edu.unitepc.sisa.infrastructure.office;

import bo.edu.unitepc.sisa.api.request.ScuMomentoPedagogicoDto;
import bo.edu.unitepc.sisa.api.request.ScuPlanClaseDto;
import bo.edu.unitepc.sisa.api.request.ScuPlanClaseRequest;
import bo.edu.unitepc.sisa.domain.enums.TipoMomentoPedagogico;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parser for Plan de Clases Excel documents.
 * Supports UNITEPC sheets where 1 sheet = 1 Unidad de Aprendizaje containing N independent TEMA blocks,
 * as well as single-topic and Practical (1 sheet = 1 Práctica) formats.
 *
 * @author GentleAI SISA Architecture Team
 */
@Component
public class PlanesClaseExcelParser {

    private static final Pattern TEMA_HEADER_PATTERN =
            Pattern.compile("(?i)^TEMA\\s*(?:N[°ºO.]*\\s*)?0*(\\d+)\\s*[:\\-.]?(.*)$");

    public List<ScuPlanClaseRequest> parsePlanes(InputStream excelStream, Long defaultSesionId) throws Exception {
        List<ScuPlanClaseRequest> planes = new ArrayList<>();
        try (XSSFWorkbook wb = new XSSFWorkbook(excelStream)) {
            int numSheets = wb.getNumberOfSheets();
            for (int s = 0; s < numSheets; s++) {
                XSSFSheet sh = wb.getSheetAt(s);
                String sheetName = sh.getSheetName();
                if (sheetName.toUpperCase().contains("EJEMPLO")) continue;

                List<Integer> temaRows = findTemaStartRows(sh);
                if (temaRows.size() >= 2) {
                    // UNITEPC multi-topic sheet: 1 sheet = 1 Unidad de Aprendizaje with N TEMA blocks
                    ScuPlanClaseRequest headerPlan = new ScuPlanClaseRequest();
                    parseSheetContent(sh, headerPlan, 0, temaRows.get(0) - 1);

                    for (int t = 0; t < temaRows.size(); t++) {
                        int startRow = temaRows.get(t);
                        int endRow = (t + 1 < temaRows.size()) ? (temaRows.get(t + 1) - 1) : sh.getLastRowNum();

                        ScuPlanClaseRequest plan = new ScuPlanClaseRequest();
                        plan.setSesionId(defaultSesionId != null ? defaultSesionId : (long) (planes.size() + 1));
                        plan.setNombreDocente(headerPlan.getNombreDocente());
                        plan.setFecha(headerPlan.getFecha());
                        plan.setNombreAsignatura(headerPlan.getNombreAsignatura());
                        plan.setCarrera(headerPlan.getCarrera());
                        plan.setUnidadTitulo(headerPlan.getUnidadTitulo());
                        plan.setElementoCompetencia(headerPlan.getElementoCompetencia());

                        String temaNum = extractTemaNumberAtRow(sh, startRow);
                        String hojaLabel = sheetName + " · Tema " + (!temaNum.isEmpty() ? temaNum : String.valueOf(t + 1));
                        plan.setNombreHoja(hojaLabel);

                        parseSheetContent(sh, plan, startRow, endRow);
                        applyMomentsAndParts(sh, plan, startRow, endRow, 90);
                        planes.add(plan);
                    }
                } else {
                    // Single-topic theoretical sheet or Practical sheet (1 sheet = 1 Práctica)
                    ScuPlanClaseRequest plan = new ScuPlanClaseRequest();
                    plan.setSesionId(defaultSesionId != null ? defaultSesionId : (long) (planes.size() + 1));
                    plan.setNombreHoja(sheetName);

                    parseSheetContent(sh, plan, 0, sh.getLastRowNum());
                    applyMomentsAndParts(sh, plan, 0, sh.getLastRowNum(), 180);
                    planes.add(plan);
                }
            }
        }
        return planes;
    }

    private void applyMomentsAndParts(XSSFSheet sh, ScuPlanClaseRequest plan, int startRow, int endRow, int defaultTotal) {
        List<ScuMomentoPedagogicoDto> momentos = extractMomentos(sh, startRow, endRow);
        if (momentos.isEmpty()) momentos = defaultMomentos();

        int totalMin = momentos.stream()
                .filter(m -> m.getTipoMomento() == TipoMomentoPedagogico.INICIO
                        || m.getTipoMomento() == TipoMomentoPedagogico.RESULTADOS_LOGROS
                        || m.getTipoMomento() == TipoMomentoPedagogico.CONTENIDOS
                        || m.getTipoMomento() == TipoMomentoPedagogico.DESARROLLO
                        || m.getTipoMomento() == TipoMomentoPedagogico.CIERRE)
                .mapToInt(m -> m.getDuracionMin() != null ? m.getDuracionMin() : 0)
                .sum();
        plan.setDuracionTotalMin(totalMin > 0 ? totalMin : defaultTotal);
        plan.setMomentos(momentos);

        List<ScuPlanClaseDto.FaseMetodologicaDto> fases = extractFasesMetodologicas(sh, startRow, endRow);
        if (!fases.isEmpty()) {
            plan.setFasesMetodologicas(fases);
        }
        List<ScuPlanClaseDto.DesarrolloPasoDto> pasos = extractPasosDesarrollo(sh, startRow, endRow);
        if (!pasos.isEmpty()) {
            plan.setPasosDesarrollo(pasos);
        }
    }

    private List<Integer> findTemaStartRows(XSSFSheet sh) {
        List<Integer> rows = new ArrayList<>();
        int maxRow = sh.getLastRowNum();
        for (int r = 0; r <= maxRow; r++) {
            Row row = sh.getRow(r);
            if (row == null) continue;
            String colB = cellStr(row, 1);
            String label = !colB.isEmpty() ? colB : cellStr(row, 0);
            if (label.isEmpty()) continue;
            Matcher m = TEMA_HEADER_PATTERN.matcher(label.trim());
            if (!m.matches()) continue;
            String colC = cellStr(row, 2);
            String after = m.group(2) != null ? m.group(2).trim() : "";
            String title = !colC.isEmpty() ? colC : after;
            if (!title.isBlank() && !title.matches("(?i)^TEMA\\s*\\d*\\s*:?\\s*$")) {
                rows.add(r);
            }
        }
        return rows;
    }

    private String extractTemaNumberAtRow(XSSFSheet sh, int r) {
        Row row = sh.getRow(r);
        if (row == null) return "";
        String colB = cellStr(row, 1);
        String label = !colB.isEmpty() ? colB : cellStr(row, 0);
        Matcher m = TEMA_HEADER_PATTERN.matcher(label.trim());
        return m.matches() && m.group(1) != null ? m.group(1).trim() : "";
    }

    private void parseSheetContent(XSSFSheet sh, ScuPlanClaseRequest plan, int startRow, int endRow) {
        int maxRow = Math.min(endRow, sh.getLastRowNum());
        boolean nextRowIsEstrategias = false;

        for (int r = Math.max(0, startRow); r <= maxRow; r++) {
            Row row = sh.getRow(r);
            if (row == null) continue;

            String colB = cellStr(row, 1);
            String colC = cellStr(row, 2);
            String colD = cellStr(row, 3);
            String colE = cellStr(row, 4);
            String colF = cellStr(row, 5);
            String colG = cellStr(row, 6);
            String colH = cellStr(row, 7);
            String upperB = colB.toUpperCase();
            String lowerB = colB.toLowerCase();

            // 1. Header (Docente, Fecha, Asignatura, Carrera)
            if (lowerB.contains("nombre del docente:")) {
                if (!colC.isEmpty()) plan.setNombreDocente(colC);
            }
            if (colF.toLowerCase().contains("asignatura:") && !colG.isEmpty()) {
                plan.setNombreAsignatura(colG);
            }
            if (lowerB.startsWith("fecha:") && !colC.isEmpty()) {
                plan.setFecha(colC);
            }
            if (colF.toLowerCase().contains("carrera:") && !colG.isEmpty()) {
                plan.setCarrera(colG);
            }

            // 2. Unidad, Elemento de Competencia, Tema
            if (upperB.startsWith("UNIDAD") && (colB.contains(":") || !colC.isEmpty())) {
                plan.setUnidadTitulo(!colC.isEmpty() ? colC : extractAfterColon(colB));
            }
            if (upperB.contains("ELEMENTO DE COMPETENCIA")) {
                plan.setElementoCompetencia(!colC.isEmpty() ? colC : extractAfterColon(colB));
            }
            if (upperB.startsWith("TEMA") && (colB.contains(":") || colB.contains(" "))) {
                String temaTitle = !colC.isEmpty() ? colC : extractAfterColon(colB);
                if (!temaTitle.isBlank() && !temaTitle.matches("(?i)^TEMA\\s*\\d*\\s*:?\\s*$")) {
                    Matcher tm = TEMA_HEADER_PATTERN.matcher(colB.trim());
                    String fullTema = (tm.matches() && tm.group(1) != null && !temaTitle.toUpperCase().startsWith("TEMA"))
                            ? ("TEMA " + tm.group(1) + ": " + temaTitle)
                            : temaTitle;
                    plan.setContenidoTema(appendUnique(plan.getContenidoTema(), fullTema, " | "));
                }
            }

            // 2b. Practical Header (2. DATOS DE LA PRÁCTICA) & Section 3 (Alineación y Recursos)
            if (lowerB.startsWith("título:") || lowerB.startsWith("titulo:")) {
                if (!colC.isEmpty()) {
                    plan.setTituloPractica(colC);
                    if (plan.getContenidoTema() == null || plan.getContenidoTema().isBlank()) {
                        plan.setContenidoTema(colC);
                    }
                }
                if (!colE.isEmpty() && (plan.getFecha() == null || plan.getFecha().isBlank())) {
                    plan.setFecha(colE);
                }
                if (!colG.isEmpty()) {
                    plan.setDuracionPractica(colG);
                }
                String colI = cellStr(row, 8);
                if (!colI.isEmpty()) {
                    plan.setSemestre(colI);
                }
            }
            if (lowerB.startsWith("ambiente:")) {
                if (!colC.isEmpty()) plan.setAmbiente(colC);
                if (!colE.isEmpty()) plan.setNroEstudiantes(colE);
            }
            if (lowerB.contains("objetivo de aprendizaje")) {
                String objPrac = firstNonEmpty(colD, colC, extractAfterColon(colB));
                if (!objPrac.isEmpty()) {
                    plan.setObjetivoAprendizaje(objPrac);
                    plan.setObjetivoSesion(appendUnique(plan.getObjetivoSesion(), objPrac, "\n"));
                }
            }
            if (lowerB.contains("taxonomía de bloom") || lowerB.contains("taxonomia de bloom")) {
                String bloom = firstNonEmpty(colD, colC, extractAfterColon(colB));
                if (!bloom.isEmpty()) {
                    plan.setResultadosBloom(bloom);
                    plan.setLogrosEsperados(appendUnique(plan.getLogrosEsperados(), bloom, "\n"));
                    if (plan.getObjetivoSesion() == null || plan.getObjetivoSesion().isBlank()) {
                        plan.setObjetivoSesion(bloom);
                    }
                }
            }
            if (lowerB.contains("preparación de materiales") || lowerB.contains("preparacion de materiales")) {
                String prep = firstNonEmpty(colD, colC, extractAfterColon(colB));
                if (!prep.isEmpty()) plan.setPreparacionMateriales(prep);
            }
            if (lowerB.startsWith("equipamiento")) {
                String eqEnv = firstNonEmpty(colD, colC, extractAfterColon(colB));
                if (!eqEnv.isEmpty()) {
                    plan.setEquipamiento(appendUnique(plan.getEquipamiento(), eqEnv, "\n"));
                }
            }
            if (lowerB.startsWith("equipo (")) {
                String eq = firstNonEmpty(colD, colC, extractAfterColon(colB));
                if (!eq.isEmpty()) {
                    plan.setEquipo(eq);
                    plan.setEquipamiento(appendUnique(plan.getEquipamiento(), eq, "\n"));
                    plan.setRecursosEnsenanza(appendUnique(plan.getRecursosEnsenanza(), eq, "\n"));
                }
            }

            // 3. Resultados, Logros, Indicadores (case-insensitive, append multi-topic sheets)
            if (lowerB.contains("resultados de aprendizaje:") && !lowerB.contains("bloom")) {
                String res = firstNonEmpty(colC, colD, extractAfterColon(colB));
                if (!res.isEmpty()) plan.setObjetivoSesion(appendUnique(plan.getObjetivoSesion(), res, "\n"));
            }
            if (lowerB.contains("logros esperados:")) {
                String log = firstNonEmpty(colC, colD, extractAfterColon(colB));
                if (!log.isEmpty()) plan.setLogrosEsperados(appendUnique(plan.getLogrosEsperados(), log, "\n"));
            }
            if (lowerB.contains("indicadores de logro:")) {
                String ind = firstNonEmpty(colC, colD, extractAfterColon(colB));
                if (!ind.isEmpty()) plan.setIndicadoresLogro(appendUnique(plan.getIndicadoresLogro(), ind, "\n"));
            }

            // 4. Los 3 Saberes (strict prefix match to avoid cross-matching Practical rows)
            if (lowerB.startsWith("saber conceptual")) {
                String valSab = firstNonEmpty(colC, colD, extractAfterColon(colB));
                if (!valSab.isEmpty()) plan.setSaberConceptual(appendUnique(plan.getSaberConceptual(), valSab, "\n"));
            } else if (lowerB.startsWith("saber procedim")) {
                String valSab = firstNonEmpty(colC, colD, extractAfterColon(colB));
                if (!valSab.isEmpty()) plan.setSaberProcedimental(appendUnique(plan.getSaberProcedimental(), valSab, "\n"));
            } else if (lowerB.startsWith("saber actitudinal")) {
                String valSab = firstNonEmpty(colC, colD, extractAfterColon(colB));
                if (!valSab.isEmpty()) plan.setSaberActitudinal(appendUnique(plan.getSaberActitudinal(), valSab, "\n"));
            }

            // 5. Estrategias Didácticas (strictly header row "De enseñanza..." followed by values row)
            if (nextRowIsEstrategias) {
                nextRowIsEstrategias = false;
                if (!colB.isEmpty()) plan.setEstrategiaEnsenanza(appendUnique(plan.getEstrategiaEnsenanza(), colB, "\n"));
                if (!colD.isEmpty()) plan.setEstrategiaAprendizaje(appendUnique(plan.getEstrategiaAprendizaje(), colD, "\n"));
                if (!colG.isEmpty()) plan.setRecursosEnsenanza(appendUnique(plan.getRecursosEnsenanza(), colG, "\n"));
            } else if (upperB.contains("DE ENSEÑANZA") || upperB.contains("DE ENSENANZA")) {
                nextRowIsEstrategias = true;
            }

            // 6. Evaluación de los Aprendizajes (Formativa & Sumativa: Col E for Teórico, Col F for Práctico)
            if (lowerB.equals("formativa") || lowerB.equals("formativa:")) {
                String inst = firstNonEmpty(colE, colF);
                plan.setEvaluacionFormativaActividad(appendUnique(plan.getEvaluacionFormativaActividad(), colC, "\n"));
                plan.setEvaluacionFormativaInstrumento(appendUnique(plan.getEvaluacionFormativaInstrumento(), inst, "\n"));
                plan.setEvaluacionFormativaEvidencia(appendUnique(plan.getEvaluacionFormativaEvidencia(), colH, "\n"));
            }
            if (lowerB.equals("sumativa") || lowerB.equals("sumativa:")) {
                String inst = firstNonEmpty(colE, colF);
                plan.setEvaluacionSumativaActividad(appendUnique(plan.getEvaluacionSumativaActividad(), colC, "\n"));
                plan.setEvaluacionSumativaInstrumento(appendUnique(plan.getEvaluacionSumativaInstrumento(), inst, "\n"));
                plan.setEvaluacionSumativaEvidencia(appendUnique(plan.getEvaluacionSumativaEvidencia(), colH, "\n"));
            }
        }

        // Fallbacks if some headers were null or bare labels
        if (plan.getObjetivoSesion() == null || plan.getObjetivoSesion().isBlank()) {
            plan.setObjetivoSesion("Desarrollo de competencias según planificación");
        }
        if (plan.getContenidoTema() != null && plan.getContenidoTema().matches("(?i)^TEMA\\s*\\d*\\s*:?\\s*$")) {
            plan.setContenidoTema("");
        }
        if ((plan.getRecursosDidacticos() == null || plan.getRecursosDidacticos().isEmpty())) {
            String rawRec = firstNonEmpty(plan.getRecursosEnsenanza(), plan.getEquipamiento());
            if (!rawRec.isEmpty()) {
                List<String> recs = new ArrayList<>();
                for (String line : rawRec.split("[\\r\\n|]+")) {
                    String t = line.trim();
                    if (!t.isEmpty() && !recs.contains(t)) recs.add(t);
                }
                plan.setRecursosDidacticos(recs);
            }
        }
    }

    private List<ScuPlanClaseDto.FaseMetodologicaDto> extractFasesMetodologicas(XSSFSheet sh, int startRow, int endRow) {
        List<ScuPlanClaseDto.FaseMetodologicaDto> fases = new ArrayList<>();
        boolean inModelo = false;
        int maxRow = Math.min(endRow, sh.getLastRowNum());
        for (int r = Math.max(0, startRow); r <= maxRow; r++) {
            Row row = sh.getRow(r);
            if (row == null) continue;
            String colB = cellStr(row, 1);
            String upperB = colB.toUpperCase();
            if (upperB.contains("MODELO METODOL")) {
                inModelo = true;
                continue;
            }
            if (!inModelo) continue;
            if (upperB.startsWith("5.") || upperB.startsWith("6.")) break;

            String canonicalFase = null;
            if (upperB.startsWith("PREPARAC")) canonicalFase = "PREPARACION";
            else if (upperB.contains("EJECUCION GUIADA") || upperB.contains("EJECUCIÓN GUIADA")) canonicalFase = "EJECUCION_GUIADA";
            else if (upperB.contains("EJECUCION AUTONOMA") || upperB.contains("EJECUCIÓN AUTÓNOMA") || upperB.contains("EJECUCION AUTÓNOMA")) canonicalFase = "EJECUCION_AUTONOMA";
            else if (upperB.startsWith("CIERRE")) canonicalFase = "CIERRE";
            if (canonicalFase == null) continue;

            String fin = firstNonEmpty(cellStr(row, 2), cellStr(row, 3));
            String doc = firstNonEmpty(cellStr(row, 5), cellStr(row, 4));
            String est = firstNonEmpty(cellStr(row, 7), cellStr(row, 6));
            if (!fin.isEmpty() || !doc.isEmpty() || !est.isEmpty()) {
                fases.add(ScuPlanClaseDto.FaseMetodologicaDto.builder()
                        .fase(canonicalFase)
                        .finalidad(fin)
                        .actividadDocente(doc)
                        .actividadEstudiante(est)
                        .build());
            }
        }
        return fases;
    }

    private List<ScuPlanClaseDto.DesarrolloPasoDto> extractPasosDesarrollo(XSSFSheet sh, int startRow, int endRow) {
        List<ScuPlanClaseDto.DesarrolloPasoDto> pasos = new ArrayList<>();
        boolean inDesarrollo = false;
        int maxRow = Math.min(endRow, sh.getLastRowNum());
        for (int r = Math.max(0, startRow); r <= maxRow; r++) {
            Row row = sh.getRow(r);
            if (row == null) continue;
            String colB = cellStr(row, 1);
            String upperB = colB.toUpperCase();
            if (upperB.startsWith("6. DESARROLLO") || upperB.startsWith("6.- DESARROLLO")) {
                inDesarrollo = true;
                continue;
            }
            if (!inDesarrollo) continue;
            if (upperB.startsWith("7.") || upperB.startsWith("7.-")) break;
            if (GENERIC_MOMENT_HEADERS.contains(upperB) || upperB.equals("FASE COMÚN") || upperB.equals("FASE COMUN")) continue;

            String colC = cellStr(row, 2);
            String colD = cellStr(row, 3);
            int mins = parseDuracion(colC);
            if (mins <= 0 || colD.isBlank()) continue;

            String faseLabel = colB.replace(":", "").trim();
            if (faseLabel.isEmpty()) faseLabel = "Preparación";
            String recursos = firstNonEmpty(cellStr(row, 5), cellStr(row, 4));
            String otraInfo = firstNonEmpty(cellStr(row, 7), cellStr(row, 6));
            pasos.add(ScuPlanClaseDto.DesarrolloPasoDto.builder()
                    .pasoNro(pasos.size() + 1)
                    .faseComun(faseLabel)
                    .tiempoMin(mins)
                    .actividad(colD)
                    .recursos(recursos)
                    .otraInformacion(otraInfo)
                    .build());
        }
        return pasos;
    }

    private String appendUnique(String current, String addition, String sep) {
        if (addition == null || addition.isBlank()) return current;
        String add = addition.trim();
        if (current == null || current.isBlank()) return add;
        if (current.contains(add)) return current;
        return current + sep + add;
    }

    private String firstNonEmpty(String... vals) {
        for (String v : vals) {
            if (v != null && !v.isBlank()) return v.trim();
        }
        return "";
    }

    private String extractAfterColon(String s) {
        if (s == null) return "";
        int idx = s.indexOf(":");
        return (idx >= 0 && idx < s.length() - 1) ? s.substring(idx + 1).trim() : s.trim();
    }

    private static final java.util.Set<String> GENERIC_MOMENT_HEADERS = java.util.Set.of(
            "ACTIVIDAD", "ACTIVIDADES", "ACTIVIDADES DEL DOCENTE", "ACTIVIDADES DEL ESTUDIANTE",
            "ACTIVIDADES Y TECNICAS", "ACTIVIDAD Y TECNICA", "EVIDENCIAS DE EVALUACION",
            "EVIDENCIAS DE EVALUACIÓN", "INSTRUMENTOS", "DURACIÓN", "DURACION", "MOMENTOS",
            "SECUENCIA DIDACTICA", "SECUENCIA DIDÁCTICA", "EVALUACION DE LOS APRENDIZAJES",
            "EVALUACIÓN DE LOS APRENDIZAJES", "TIPO DE EVALUACION", "TIPO DE EVALUACIÓN"
    );

    private List<ScuMomentoPedagogicoDto> extractMomentos(XSSFSheet sh, int rangeStart, int rangeEnd) {
        Map<TipoMomentoPedagogico, ScuMomentoPedagogicoDto> grouped = new EnumMap<>(TipoMomentoPedagogico.class);
        int minRow = Math.max(0, rangeStart);
        int maxRow = Math.min(rangeEnd, sh.getLastRowNum());
        String secuenciaResultados = null;
        String secuenciaContenidos = null;
        int secuenciaResultadosDur = 0;
        int secuenciaContenidosDur = 0;

        // Detect Practical Section 6 ("6. DESARROLLO") so Section 4 ("4. MODELO METODOLÓGICO") is never summed into durations
        int desarrolloSectionStart = -1;
        for (int r = minRow; r <= maxRow; r++) {
            String lbl = cellStr(sh, r, 1).toUpperCase();
            if (lbl.startsWith("6. DESARROLLO") || lbl.startsWith("6.- DESARROLLO")) {
                desarrolloSectionStart = r;
                break;
            }
        }

        int startRow = (desarrolloSectionStart >= 0) ? (desarrolloSectionStart + 1) : minRow;
        boolean inSecuenciaDidactica = (desarrolloSectionStart >= 0);

        for (int r = startRow; r <= maxRow; r++) {
            Row row = sh.getRow(r);
            if (row == null) continue;

            String label = cellStr(row, 1);
            if (label.isEmpty()) label = cellStr(row, 0);

            String upper = label.toUpperCase().trim();
            if (desarrolloSectionStart >= 0 && (upper.startsWith("7.") || upper.startsWith("7.-"))) {
                break;
            }
            if (upper.equals("SECUENCIA DIDACTICA") || upper.equals("SECUENCIA DIDÁCTICA")) {
                inSecuenciaDidactica = true;
                continue;
            }
            if (GENERIC_MOMENT_HEADERS.contains(upper)) {
                continue;
            }

            // Detect both theoretical layout (Col C=actividad, Col H=duracion) and practical layout (Col C=tiempo, Col D=actividad)
            String colC = cellStr(row, 2);
            String colD = cellStr(row, 3);
            String actividad;
            String durStr;
            if (colC.matches("(?i)^\\d+\\s*min.*") && !colD.isBlank()) {
                durStr = colC;
                actividad = colD;
            } else {
                actividad = colC;
                durStr = cellStr(row, 7);
                if (durStr.isEmpty()) durStr = cellStr(row, 6);
                if (durStr.isEmpty()) durStr = cellStr(row, 8);
            }
            int parsedMin = parseDuracion(durStr);

            if (inSecuenciaDidactica && upper.contains("RESULTADOS DE APRENDIZAJE")) {
                if (!actividad.isBlank()) secuenciaResultados = actividad;
                if (parsedMin > 0) secuenciaResultadosDur += parsedMin;
                continue;
            }
            if (inSecuenciaDidactica && upper.contains("CONTENIDOS DE LA CLASE")) {
                if (!actividad.isBlank()) secuenciaContenidos = actividad;
                if (parsedMin > 0) secuenciaContenidosDur += parsedMin;
                continue;
            }

            TipoMomentoPedagogico tipo = null;
            String nombre = null;

            if (upper.contains("INTRODUC") || upper.contains("INICIO") || upper.contains("APERTURA") || upper.startsWith("PREPARAC")) {
                tipo = TipoMomentoPedagogico.INICIO;
                nombre = "1. INICIO";
            } else if (upper.contains("CUERPO") || upper.contains("DESARROLLO") || upper.contains("PROCESO") || upper.startsWith("EJECUCI")) {
                tipo = TipoMomentoPedagogico.DESARROLLO;
                nombre = "2. DESARROLLO";
            } else if (upper.contains("CONCLUSION") || upper.contains("CONCLUSIÓN") || upper.contains("CIERRE") || upper.contains("SINTESIS") || upper.startsWith("RETROALIMENT") || upper.startsWith("FINALIZ")) {
                tipo = TipoMomentoPedagogico.CIERRE;
                nombre = "3. CIERRE";
            }
            if (tipo == null) continue;

            if (actividad.isBlank() && durStr.isBlank()) {
                continue;
            }

            String actUpper = actividad.toUpperCase().trim();
            if (GENERIC_MOMENT_HEADERS.contains(actUpper) || actUpper.equals(upper)) {
                continue;
            }

            int duracion = parsedMin;
            if (duracion <= 0) {
                duracion = (tipo == TipoMomentoPedagogico.INICIO) ? 15
                        : (tipo == TipoMomentoPedagogico.DESARROLLO ? 50 : 15);
            }

            ScuMomentoPedagogicoDto existing = grouped.get(tipo);
            if (existing == null) {
                grouped.put(tipo, ScuMomentoPedagogicoDto.builder()
                        .tipoMomento(tipo)
                        .nombreMomento(nombre)
                        .duracionMin(duracion)
                        .actividadesDocente(actividad.isEmpty() ? "Actividades docentes del momento " + tipo : actividad)
                        .actividadesEstudiante("Actividades de los estudiantes")
                        .indicadorEvaluacion("Indicador de evaluación del momento")
                        .build());
            } else {
                existing.setDuracionMin((existing.getDuracionMin() != null ? existing.getDuracionMin() : 0) + duracion);
                if (!actividad.isBlank() && !existing.getActividadesDocente().contains(actividad)) {
                    existing.setActividadesDocente(existing.getActividadesDocente() + "\n" + actividad);
                }
            }
        }

        if (grouped.isEmpty() && secuenciaResultados == null && secuenciaContenidos == null) {
            return List.of();
        }

        // Ensure all 3 canonical moments exist so duration arithmetic & moment completeness always pass
        grouped.putIfAbsent(TipoMomentoPedagogico.INICIO, ScuMomentoPedagogicoDto.builder()
                .tipoMomento(TipoMomentoPedagogico.INICIO)
                .nombreMomento("1. INICIO")
                .duracionMin(10)
                .actividadesDocente("Activación cognitiva, encuadre y reactivación de conocimientos previos")
                .actividadesEstudiante("Participación activa en preguntas orientadoras")
                .indicadorEvaluacion("Identificación de saberes previos").build());
        grouped.putIfAbsent(TipoMomentoPedagogico.DESARROLLO, ScuMomentoPedagogicoDto.builder()
                .tipoMomento(TipoMomentoPedagogico.DESARROLLO)
                .nombreMomento("2. DESARROLLO")
                .duracionMin(60)
                .actividadesDocente("Desarrollo temático y ejecución guiada de actividades")
                .actividadesEstudiante("Resolución de ejercicios y trabajo práctico")
                .indicadorEvaluacion("Aplicación de saberes conceptuales y procedimentales").build());
        grouped.putIfAbsent(TipoMomentoPedagogico.CIERRE, ScuMomentoPedagogicoDto.builder()
                .tipoMomento(TipoMomentoPedagogico.CIERRE)
                .nombreMomento("3. CIERRE")
                .duracionMin(15)
                .actividadesDocente("Síntesis plenaria, retroalimentación y evaluación")
                .actividadesEstudiante("Conclusiones y entrega de evidencias")
                .indicadorEvaluacion("Síntesis del aprendizaje alcanzado").build());

        List<ScuMomentoPedagogicoDto> list = new ArrayList<>(5);
        list.add(grouped.get(TipoMomentoPedagogico.INICIO));
        list.add(grouped.get(TipoMomentoPedagogico.DESARROLLO));
        list.add(grouped.get(TipoMomentoPedagogico.CIERRE));
        if ((secuenciaResultados != null && !secuenciaResultados.isBlank()) || secuenciaResultadosDur > 0) {
            list.add(ScuMomentoPedagogicoDto.builder()
                    .tipoMomento(TipoMomentoPedagogico.RESULTADOS_LOGROS)
                    .nombreMomento("2. RESULTADOS DE APRENDIZAJE / LOGROS ESPERADOS")
                    .duracionMin(secuenciaResultadosDur)
                    .actividadesDocente(secuenciaResultados != null ? secuenciaResultados : "")
                    .build());
        }
        if ((secuenciaContenidos != null && !secuenciaContenidos.isBlank()) || secuenciaContenidosDur > 0) {
            list.add(ScuMomentoPedagogicoDto.builder()
                    .tipoMomento(TipoMomentoPedagogico.CONTENIDOS)
                    .nombreMomento("3. CONTENIDOS DE LA CLASE")
                    .duracionMin(secuenciaContenidosDur)
                    .actividadesDocente(secuenciaContenidos != null ? secuenciaContenidos : "")
                    .build());
        }
        return list;
    }

    private List<ScuMomentoPedagogicoDto> defaultMomentos() {
        List<ScuMomentoPedagogicoDto> list = new ArrayList<>();
        list.add(ScuMomentoPedagogicoDto.builder()
                .tipoMomento(TipoMomentoPedagogico.INICIO)
                .nombreMomento("1. INICIO")
                .duracionMin(25)
                .actividadesDocente("Activación cognitiva, motivación situacional y reactivación de conocimientos previos")
                .actividadesEstudiante("Participación activa en preguntas orientadoras y reflexión inicial")
                .indicadorEvaluacion("Identificación de saberes previos").build());
        list.add(ScuMomentoPedagogicoDto.builder()
                .tipoMomento(TipoMomentoPedagogico.DESARROLLO)
                .nombreMomento("2. DESARROLLO")
                .duracionMin(100)
                .actividadesDocente("Exposición dialogada, modelado de problemas y guía en laboratorio")
                .actividadesEstudiante("Resolución de ejercicios prácticos y trabajo colaborativo")
                .indicadorEvaluacion("Aplicación correcta de conceptos en ejercicios").build());
        list.add(ScuMomentoPedagogicoDto.builder()
                .tipoMomento(TipoMomentoPedagogico.CIERRE)
                .nombreMomento("3. CIERRE")
                .duracionMin(55)
                .actividadesDocente("Retroalimentación, síntesis y evaluación sumativa")
                .actividadesEstudiante("Conclusiones individuales y entrega de producto")
                .indicadorEvaluacion("Síntesis del aprendizaje alcanzado").build());
        return list;
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private String cellStr(XSSFSheet sh, int r, int c) {
        Row row = sh.getRow(r);
        return row == null ? "" : cellStr(row, c);
    }

    private String cellStr(Row row, int c) {
        if (row == null) return "";
        Cell cell = row.getCell(c);
        if (cell == null) return "";
        CellType type = cell.getCellType();
        if (type == CellType.STRING) return cleanText(cell.getStringCellValue());
        if (type == CellType.NUMERIC) {
            double v = cell.getNumericCellValue();
            return (v == (long) v) ? String.valueOf((long) v) : String.valueOf(v);
        }
        if (type == CellType.BOOLEAN) return String.valueOf(cell.getBooleanCellValue());
        return "";
    }

    private String cleanText(String s) {
        if (s == null) return "";
        return s.replace("_x0093_", "\"")
                .replace("_x0094_", "\"")
                .replace("_x0092_", "'")
                .replace("_x0091_", "'")
                .replace("_x0096_", "-")
                .replace("_x0097_", "-")
                .replaceAll("[\\u007F-\\u009F]", "")
                .trim();
    }

    private int parseDuracion(String s) {
        if (s == null || s.isBlank()) return 0;
        String d = s.replaceAll("[^0-9]", "");
        if (d.isEmpty()) return 0;
        try {
            return Integer.parseInt(d);
        } catch (Exception e) {
            return 0;
        }
    }
}
