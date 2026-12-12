package bo.edu.unitepc.sisa.infrastructure.office;

import bo.edu.unitepc.sisa.api.request.ScuBibliografiaDto;
import bo.edu.unitepc.sisa.api.request.ScuProgramaAnaliticoRequest;
import bo.edu.unitepc.sisa.api.request.ScuTemaAnaliticoDto;
import bo.edu.unitepc.sisa.api.request.ScuUnidadAprendizajeDto;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dynamic parser for Programa Analitico PDF documents using Apache PDFBox.
 * Mirrors the structured output of {@link ProgramaAnaliticoDocxParser} so PDFs can be
 * audited by {@code CurricularLinterService} and persisted seamlessly.
 *
 * @author GentleAI SISA Architecture Team
 */
@Component
public class ProgramaAnaliticoPdfParser {

    private static final Logger log = LoggerFactory.getLogger(ProgramaAnaliticoPdfParser.class);

    private static final Pattern CODE_PATTERN =
            Pattern.compile("\\b([A-Z]{2,5}-\\d{3})\\b");
    private static final Pattern SEMESTER_PATTERN =
            Pattern.compile("(?i)(?:(\\d{1,2})\\s*[º°]?\\s*SEMESTRE|SEMESTRE\\s*[:\\s]+([0-9IVXº°]+))");
    private static final Pattern UNIT_PATTERN =
            Pattern.compile("^(?:UNIDAD\\s+(?:DE\\s+APRENDIZAJE\\s+)?)([IVXLCDM\\d]+)[.:\\s-]+(.*)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern TEMA_PATTERN =
            Pattern.compile("^TEMA\\s+(?:N[º°.]?\\s*)?(\\d+)[.:\\s-]+(.*)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern NUMBERED_TEMA_PATTERN =
            Pattern.compile("^(\\d{1,2}\\.\\d{1,2})[.:\\s-]+(.+)$");
    private static final Pattern BULLET_TEMA_PATTERN =
            Pattern.compile("^(?:[•\\-*]|\\.\\s+)\\s*(.+)$");

    public boolean isPdf(byte[] fileBytes, String filename) {
        if (filename != null && filename.toLowerCase(Locale.ROOT).trim().endsWith(".pdf")) {
            return true;
        }
        return fileBytes != null
                && fileBytes.length >= 5
                && fileBytes[0] == '%'
                && fileBytes[1] == 'P'
                && fileBytes[2] == 'D'
                && fileBytes[3] == 'F'
                && fileBytes[4] == '-';
    }

    public String extractText(byte[] pdfBytes) throws Exception {
        try (PDDocument doc = Loader.loadPDF(pdfBytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            String text = stripper.getText(doc);
            return text != null ? text : "";
        }
    }

    public ScuProgramaAnaliticoRequest parsePdf(byte[] pdfBytes, Long asignacionId) throws Exception {
        String rawText = extractText(pdfBytes);
        return parseFromText(rawText, asignacionId);
    }

    public ScuProgramaAnaliticoRequest parseFromText(String rawText, Long asignacionId) {
        List<String> lines = extractNonEmptyLines(rawText);
        ScuProgramaAnaliticoRequest req = new ScuProgramaAnaliticoRequest();
        req.setAsignacionId(asignacionId);

        String codigo = extractCodigoAsignatura(lines);
        String nombre = extractNombreAsignatura(lines, codigo);
        String semestre = extractSemestre(lines);

        req.setCodigoAsignatura(codigo);
        req.setNombreAsignatura(nombre);
        req.setSemestre(semestre);
        req.setCreditos(0);
        req.setHorasTeoricas(0);
        req.setHorasPracticas(0);
        req.setHorasSemestre(0);

        req.setCaracterizacion(extractSection(lines,
                new String[]{"CARACTERIZACI", "FUNDAMENTACI", "JUSTIFICACI"},
                "Asignatura fundamental para el perfil profesional del egresado"));
        req.setMacroCompetencia(extractSection(lines,
                new String[]{"MACROCOMPETENCIA", "COMPETENCIA"},
                "Aplica principios y metodologías para la resolución de problemas"));
        req.setSistemaEvaluacion(extractSection(lines,
                new String[]{"EVALUACI"},
                "Evaluación continua diagnóstica, formativa y sumativa por competencias"));

        List<ScuUnidadAprendizajeDto> unidades = extractUnidades(lines);
        if (unidades.isEmpty()) {
            unidades.add(ScuUnidadAprendizajeDto.builder()
                    .numeroUnidad(1)
                    .titulo("Unidad 1: Fundamentos Generales")
                    .saberesConceptuales("Conceptos esenciales y principios teóricos")
                    .saberesProcedimentales("Análisis, diseño y resolución de problemas")
                    .saberesActitudinales("Responsabilidad profesional y ética")
                    .criteriosDesempeno("Demuestra dominio de los saberes conceptuales")
                    .horasAcademicas(20)
                    .temas(new ArrayList<>())
                    .build());
        }

        List<ScuBibliografiaDto> biblio = extractBibliografia(lines);
        if (biblio.isEmpty()) {
            ScuBibliografiaDto b = new ScuBibliografiaDto();
            b.setTipo("BASICA");
            b.setCitaApa("UNITEPC. (2026). Guía Curricular Institucional. Cochabamba: UNITEPC.");
            b.setAutor("UNITEPC");
            b.setAnio(2026);
            b.setTitulo("Guía Curricular Institucional");
            biblio.add(b);
        }

        req.setUnidades(unidades);
        req.setBibliografia(biblio);
        return req;
    }

    public List<String> extractNonEmptyLines(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return List.of();
        }
        List<String> lines = new ArrayList<>();
        Arrays.stream(rawText.split("\\r?\\n"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .forEach(lines::add);
        return lines;
    }

    private String extractCodigoAsignatura(List<String> lines) {
        int limit = Math.min(lines.size(), 40);
        for (int i = 0; i < limit; i++) {
            Matcher m = CODE_PATTERN.matcher(lines.get(i).toUpperCase(Locale.ROOT));
            if (m.find()) {
                return m.group(1);
            }
        }
        return "";
    }

    private String extractNombreAsignatura(List<String> lines, String codigo) {
        int limit = Math.min(lines.size(), 50);
        for (int i = 0; i < limit; i++) {
            String line = lines.get(i);
            String upper = line.toUpperCase(Locale.ROOT);
            if (upper.startsWith("ASIGNATURA:") || upper.startsWith("MATERIA:") || upper.startsWith("NOMBRE DE LA ASIGNATURA:")) {
                String after = line.substring(line.indexOf(':') + 1).trim();
                if (!after.isEmpty()) {
                    return after;
                }
                if (i + 1 < lines.size()) {
                    return lines.get(i + 1).trim();
                }
            }
        }
        if (codigo != null && !codigo.isEmpty()) {
            for (int i = 0; i < limit; i++) {
                String line = lines.get(i);
                int idx = line.toUpperCase(Locale.ROOT).indexOf(codigo);
                if (idx >= 0) {
                    String after = line.substring(idx + codigo.length())
                            .replaceFirst("^[\\s•\\-:–]+", "")
                            .trim();
                    if (after.length() > 3 && !after.matches(".*\\b(CARACTERIZ|UNIDAD|SEMESTRE)\\b.*")) {
                        return after;
                    }
                    if (i + 1 < lines.size()) {
                        String next = lines.get(i + 1).trim();
                        if (next.length() > 3 && next.length() < 100) {
                            return next;
                        }
                    }
                }
            }
        }
        return "";
    }

    private String extractSemestre(List<String> lines) {
        int limit = Math.min(lines.size(), 45);
        for (int i = 0; i < limit; i++) {
            Matcher m = SEMESTER_PATTERN.matcher(lines.get(i));
            if (m.find()) {
                String g = m.group(1) != null ? m.group(1) : m.group(2);
                if (g != null && !g.isBlank()) {
                    return g.trim();
                }
            }
        }
        return "";
    }

    private String extractSection(List<String> lines, String[] keywords, String fallback) {
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            String upper = line.toUpperCase(Locale.ROOT);
            boolean matched = false;
            for (String kw : keywords) {
                if (upper.contains(kw)) {
                    matched = true;
                    break;
                }
            }
            if (!matched) continue;

            StringBuilder sb = new StringBuilder();
            int colonIdx = line.indexOf(':');
            if (colonIdx >= 0 && colonIdx + 1 < line.length()) {
                String after = line.substring(colonIdx + 1).trim();
                if (after.length() > 8) {
                    sb.append(after);
                }
            }
            for (int j = i + 1; j < lines.size() && j <= i + 8; j++) {
                String next = lines.get(j);
                String nextUp = next.toUpperCase(Locale.ROOT);
                if (isMajorSectionBoundary(nextUp)) {
                    break;
                }
                if (sb.length() > 0) sb.append(" ");
                sb.append(next);
            }
            String out = sb.toString().trim();
            if (out.length() > 10) {
                return out;
            }
        }
        return fallback;
    }

    private boolean isMajorSectionBoundary(String upper) {
        return upper.contains("MACROCOMPETENCIA")
                || upper.contains("COMPETENCIA")
                || upper.contains("OBJETIVO")
                || upper.startsWith("UNIDAD")
                || upper.contains("CONTENIDO")
                || upper.contains("EVALUACI")
                || upper.contains("BIBLIOGRAF")
                || upper.contains("REFERENCIAS");
    }

    private List<ScuUnidadAprendizajeDto> extractUnidades(List<String> lines) {
        List<ScuUnidadAprendizajeDto> list = new ArrayList<>();
        ScuUnidadAprendizajeDto currentUnit = null;
        ScuTemaAnaliticoDto currentTema = null;
        List<String> currentPuntos = new ArrayList<>();

        for (String text : lines) {
            String upper = text.toUpperCase(Locale.ROOT);
            if (upper.contains("BIBLIOGRAF")) {
                break;
            }

            Matcher mu = UNIT_PATTERN.matcher(text);
            Matcher mt = TEMA_PATTERN.matcher(text);
            Matcher mn = NUMBERED_TEMA_PATTERN.matcher(text);
            Matcher mb = BULLET_TEMA_PATTERN.matcher(text);

            if (mu.matches() || (upper.startsWith("UNIDAD") && (text.contains(":") || text.contains(".-")))) {
                if (currentTema != null) {
                    currentTema.setContenido(String.join("\n", currentPuntos));
                }
                currentTema = null;
                currentPuntos = new ArrayList<>();

                int num;
                String titulo;
                if (mu.matches()) {
                    num = parseRomanOrArabic(mu.group(1), list.size() + 1);
                    titulo = mu.group(2).replaceAll("^[.:\\s-]+", "").replaceAll("[.:\\s-]+$", "").trim();
                } else {
                    int sepIdx = text.indexOf(":");
                    if (sepIdx == -1) sepIdx = text.indexOf(".-");
                    String unitPrefix = sepIdx != -1 ? text.substring(0, sepIdx) : text;
                    num = parseRomanOrArabic(unitPrefix, list.size() + 1);
                    titulo = sepIdx != -1 ? text.substring(sepIdx + (text.charAt(sepIdx) == ':' ? 1 : 2)).trim() : text;
                }

                currentUnit = ScuUnidadAprendizajeDto.builder()
                        .numeroUnidad(num)
                        .titulo(titulo.isEmpty() ? ("Unidad " + num) : titulo)
                        .horasAcademicas(20)
                        .temas(new ArrayList<>())
                        .build();
                list.add(currentUnit);
            } else if ((mt.matches() || (upper.startsWith("TEMA") && (text.contains(":") || text.contains(".-") || text.contains(".")))) && currentUnit != null) {
                if (currentTema != null) {
                    currentTema.setContenido(String.join("\n", currentPuntos));
                }
                currentPuntos = new ArrayList<>();

                int numTema;
                String tituloTema;
                if (mt.matches()) {
                    numTema = parseNumSafe(mt.group(1), currentUnit.getTemas().size() + 1);
                    tituloTema = mt.group(2).replaceAll("^[.:\\s-]+", "").replaceAll("[.:\\s-]+$", "").trim();
                } else {
                    int sepIdx = text.indexOf(":");
                    if (sepIdx == -1) sepIdx = text.indexOf(".-");
                    if (sepIdx == -1) sepIdx = text.indexOf(".");
                    String temaPrefix = sepIdx != -1 ? text.substring(0, sepIdx) : text;
                    numTema = parseNumSafe(temaPrefix, currentUnit.getTemas().size() + 1);
                    tituloTema = sepIdx != -1 ? text.substring(sepIdx + 1).trim() : text;
                }

                currentTema = ScuTemaAnaliticoDto.builder()
                        .numeroTema(numTema)
                        .titulo(tituloTema.isEmpty() ? ("Tema " + numTema) : tituloTema)
                        .build();
                currentUnit.getTemas().add(currentTema);
            } else if (mn.matches() && currentUnit != null) {
                if (currentTema != null) {
                    currentTema.setContenido(String.join("\n", currentPuntos));
                }
                currentPuntos = new ArrayList<>();

                int numTema = currentUnit.getTemas().size() + 1;
                String tituloTema = mn.group(2).replaceAll("^[.:\\s-]+", "").replaceAll("[.:\\s-]+$", "").trim();
                currentTema = ScuTemaAnaliticoDto.builder()
                        .numeroTema(numTema)
                        .titulo(tituloTema.isEmpty() ? ("Tema " + numTema) : tituloTema)
                        .build();
                currentUnit.getTemas().add(currentTema);
            } else if (mb.matches() && currentUnit != null) {
                if (currentTema != null) {
                    currentTema.setContenido(String.join("\n", currentPuntos));
                }
                currentPuntos = new ArrayList<>();

                int numTema = currentUnit.getTemas().size() + 1;
                String tituloTema = mb.group(1).replaceAll("^[.:\\s-]+", "").replaceAll("[.:\\s-]+$", "").trim();
                currentTema = ScuTemaAnaliticoDto.builder()
                        .numeroTema(numTema)
                        .titulo(tituloTema.isEmpty() ? ("Tema " + numTema) : tituloTema)
                        .build();
                currentUnit.getTemas().add(currentTema);
            } else if (currentTema != null) {
                currentPuntos.add(text);
            }
        }

        if (currentTema != null) {
            currentTema.setContenido(String.join("\n", currentPuntos));
        }

        int globalTemaSeq = 1;
        for (ScuUnidadAprendizajeDto u : list) {
            if (u.getTemas() != null) {
                for (ScuTemaAnaliticoDto t : u.getTemas()) {
                    t.setNumeroTema(globalTemaSeq++);
                }
            }
        }

        for (ScuUnidadAprendizajeDto u : list) {
            if (u.getTemas() != null && !u.getTemas().isEmpty()) {
                StringBuilder sb = new StringBuilder();
                for (ScuTemaAnaliticoDto t : u.getTemas()) {
                    sb.append("Tema ").append(t.getNumeroTema()).append(": ").append(t.getTitulo()).append("\n");
                    if (t.getContenido() != null && !t.getContenido().isEmpty()) {
                        sb.append(t.getContenido()).append("\n");
                    }
                }
                u.setSaberesConceptuales(sb.toString().trim());
            } else {
                log.debug("PDF Unidad {} ('{}') sin temas explícitos detectados.", u.getNumeroUnidad(), u.getTitulo());
            }
            if (u.getSaberesProcedimentales() == null) u.setSaberesProcedimentales("Aplicación práctica y desarrollo de proyectos");
            if (u.getSaberesActitudinales() == null) u.setSaberesActitudinales("Responsabilidad profesional, ética y trabajo en equipo");
            if (u.getCriteriosDesempeno() == null) u.setCriteriosDesempeno("Demuestra dominio de los saberes conceptuales y procedimentales");
        }

        return list;
    }

    private List<ScuBibliografiaDto> extractBibliografia(List<String> lines) {
        List<ScuBibliografiaDto> list = new ArrayList<>();
        boolean inBasica = false;
        boolean inComp = false;

        for (String text : lines) {
            String upper = text.toUpperCase(Locale.ROOT);
            if (upper.contains("BIBLIOGRAFÍA COMPLEMENTARIA") || upper.contains("BIBLIOGRAFIA COMPLEMENTARIA")) {
                inComp = true;
                inBasica = false;
                continue;
            } else if (upper.contains("BIBLIOGRAFÍA") || upper.contains("BIBLIOGRAFIA") || upper.startsWith("REFERENCIAS")) {
                inBasica = true;
                inComp = false;
                continue;
            }

            if ((inBasica || inComp) && text.length() > 10) {
                ScuBibliografiaDto b = new ScuBibliografiaDto();
                b.setTipo(inComp ? "COMPLEMENTARIA" : "BASICA");
                b.setCitaApa(text);
                b.setAutor("UNITEPC");
                b.setAnio(2026);
                b.setTitulo(text);
                list.add(b);
            }
        }
        return list;
    }

    private int parseNumSafe(String s, int fallback) {
        if (s == null || s.isBlank()) return fallback;
        String digits = s.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) return fallback;
        try {
            return Integer.parseInt(digits);
        } catch (Exception e) {
            return fallback;
        }
    }

    private int parseRomanOrArabic(String s, int fallback) {
        if (s == null || s.isBlank()) return fallback;
        String clean = s.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        return switch (clean) {
            case "I" -> 1;
            case "II" -> 2;
            case "III" -> 3;
            case "IV" -> 4;
            case "V" -> 5;
            case "VI" -> 6;
            case "VII" -> 7;
            case "VIII" -> 8;
            case "IX" -> 9;
            case "X" -> 10;
            case "XI" -> 11;
            case "XII" -> 12;
            case "XIII" -> 13;
            case "XIV" -> 14;
            case "XV" -> 15;
            default -> parseNumSafe(clean, fallback);
        };
    }
}
