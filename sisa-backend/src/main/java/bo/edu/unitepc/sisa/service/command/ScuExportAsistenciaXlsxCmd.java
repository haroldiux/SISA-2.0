package bo.edu.unitepc.sisa.service.command;

import bo.edu.unitepc.sisa.domain.enums.EstadoAsistencia;
import bo.edu.unitepc.sisa.domain.model.AsistenciaEstudiante;
import bo.edu.unitepc.sisa.domain.model.AsistenciaSesion;
import bo.edu.unitepc.sisa.domain.model.SeguimientoAccionEstudiante;
import bo.edu.unitepc.sisa.domain.repository.AsistenciaEstudianteRepository;
import bo.edu.unitepc.sisa.domain.repository.AsistenciaSesionRepository;
import bo.edu.unitepc.sisa.domain.repository.SeguimientoAccionEstudianteRepository;
import bo.edu.unitepc.sisa.exception.ScuException;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Command for exporting official UNITEPC Attendance Matrix to formatted XLSX workbook stream.
 * Includes institutional headers, career cohort partitioning, date matrix, totals, 80% compliance rule,
 * and academic endorsement signature lines.
 *
 * @author GentleAI SISA Architecture Team
 */
@Service
public class ScuExportAsistenciaXlsxCmd {

    private static final Logger log = LoggerFactory.getLogger(ScuExportAsistenciaXlsxCmd.class);
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter SHORT_DATE_FMT = DateTimeFormatter.ofPattern("dd/MM");

    private final AsistenciaSesionRepository sesionRepository;
    private final AsistenciaEstudianteRepository estudianteRepository;
    private final SeguimientoAccionEstudianteRepository accionRepository;

    public ScuExportAsistenciaXlsxCmd(
            AsistenciaSesionRepository sesionRepository,
            AsistenciaEstudianteRepository estudianteRepository) {
        this(sesionRepository, estudianteRepository, null);
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private bo.edu.unitepc.sisa.service.ParametroConfiguracionService parametroConfiguracionService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private bo.edu.unitepc.sisa.domain.repository.GestionRepository gestionRepository;

    @Autowired
    public ScuExportAsistenciaXlsxCmd(
            AsistenciaSesionRepository sesionRepository,
            AsistenciaEstudianteRepository estudianteRepository,
            SeguimientoAccionEstudianteRepository accionRepository) {
        this.sesionRepository = sesionRepository;
        this.estudianteRepository = estudianteRepository;
        this.accionRepository = accionRepository;
    }

    @Transactional(readOnly = true)
    public byte[] execute(String materiaCodigo, String gestionCodigo) {
        return execute(materiaCodigo, gestionCodigo, null);
    }

    @Transactional(readOnly = true)
    public byte[] execute(String materiaCodigo, String gestionCodigo, String docenteNombre) {
        String cleanMateria = materiaCodigo != null ? materiaCodigo.trim() : "";
        String cleanGestion = (gestionCodigo != null && !gestionCodigo.isBlank())
                ? gestionCodigo.trim()
                : resolveActiveGestionCodigo();

        List<AsistenciaSesion> sesiones = this.sesionRepository
                .findByMateriaCodigoAndGestionCodigoOrderByFechaDesc(cleanMateria, cleanGestion);

        // Sort chronologically ascending for the matrix columns
        sesiones.sort(Comparator.comparing(AsistenciaSesion::getFecha).thenComparing(AsistenciaSesion::getId));

        String materiaNombre = cleanMateria;
        String resolvedDocente = (docenteNombre != null && !docenteNombre.isBlank()) ? docenteNombre.trim() : "Docente sin asignar";

        if (!sesiones.isEmpty()) {
            if (sesiones.get(0).getMateriaNombre() != null && !sesiones.get(0).getMateriaNombre().isBlank()) {
                materiaNombre = sesiones.get(0).getMateriaNombre();
            }
            if (sesiones.get(0).getDocenteNombre() != null && !sesiones.get(0).getDocenteNombre().isBlank()) {
                resolvedDocente = sesiones.get(0).getDocenteNombre();
            } else if (sesiones.get(0).getRegistradoPor() != null && !sesiones.get(0).getRegistradoPor().isBlank()) {
                resolvedDocente = sesiones.get(0).getRegistradoPor();
            }
        }

        List<AsistenciaEstudiante> todasMarcas = this.estudianteRepository
                .findByMateriaAndGestion(cleanMateria, cleanGestion);

        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {

            Sheet sheet = workbook.createSheet("Asistencia Oficial");
            sheet.setDisplayGridlines(true);
            sheet.setPrintGridlines(true);

            // Palette definitions
            byte[] unitepcNavy = new byte[]{(byte) 30, (byte) 58, (byte) 138};       // #1E3A8A
            byte[] unitepcTeal = new byte[]{(byte) 15, (byte) 118, (byte) 110};      // #0F766E
            byte[] indigoHeader = new byte[]{(byte) 67, (byte) 56, (byte) 202};     // #4338CA
            byte[] violetHeader = new byte[]{(byte) 126, (byte) 34, (byte) 206};    // #7E22CE
            byte[] grayBg = new byte[]{(byte) 241, (byte) 245, (byte) 249};          // #F1F5F9
            byte[] lightGreen = new byte[]{(byte) 209, (byte) 250, (byte) 229};      // #D1FAE5
            byte[] lightRed = new byte[]{(byte) 254, (byte) 226, (byte) 226};        // #FEE2E2
            byte[] lightAmber = new byte[]{(byte) 254, (byte) 243, (byte) 199};      // #FEF3C7
            byte[] lightBlue = new byte[]{(byte) 224, (byte) 242, (byte) 254};       // #E0F2FE

            // Fonts
            XSSFFont titleFont = workbook.createFont();
            titleFont.setFontName("Calibri");
            titleFont.setFontHeightInPoints((short) 13);
            titleFont.setBold(true);
            titleFont.setColor(IndexedColors.WHITE.getIndex());

            XSSFFont subTitleFont = workbook.createFont();
            subTitleFont.setFontName("Calibri");
            subTitleFont.setFontHeightInPoints((short) 10);
            subTitleFont.setBold(true);
            subTitleFont.setColor(IndexedColors.WHITE.getIndex());

            XSSFFont boldFont = workbook.createFont();
            boldFont.setFontName("Calibri");
            boldFont.setFontHeightInPoints((short) 9);
            boldFont.setBold(true);

            XSSFFont boldWhiteFont = workbook.createFont();
            boldWhiteFont.setFontName("Calibri");
            boldWhiteFont.setFontHeightInPoints((short) 9);
            boldWhiteFont.setBold(true);
            boldWhiteFont.setColor(IndexedColors.WHITE.getIndex());

            XSSFFont regularFont = workbook.createFont();
            regularFont.setFontName("Calibri");
            regularFont.setFontHeightInPoints((short) 9);

            XSSFFont greenBoldFont = workbook.createFont();
            greenBoldFont.setFontName("Calibri");
            greenBoldFont.setFontHeightInPoints((short) 9);
            greenBoldFont.setBold(true);
            greenBoldFont.setColor(IndexedColors.DARK_GREEN.getIndex());

            XSSFFont redBoldFont = workbook.createFont();
            redBoldFont.setFontName("Calibri");
            redBoldFont.setFontHeightInPoints((short) 9);
            redBoldFont.setBold(true);
            redBoldFont.setColor(IndexedColors.RED.getIndex());

            // Styles
            XSSFCellStyle titleStyle = workbook.createCellStyle();
            titleStyle.setFont(titleFont);
            titleStyle.setAlignment(HorizontalAlignment.CENTER);
            titleStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            titleStyle.setFillForegroundColor(new XSSFColor(unitepcNavy, null));
            titleStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            XSSFCellStyle subtitleStyle = workbook.createCellStyle();
            subtitleStyle.setFont(subTitleFont);
            subtitleStyle.setAlignment(HorizontalAlignment.CENTER);
            subtitleStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            subtitleStyle.setFillForegroundColor(new XSSFColor(unitepcNavy, null));
            subtitleStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            XSSFCellStyle metaLabelStyle = workbook.createCellStyle();
            metaLabelStyle.setFont(boldFont);
            metaLabelStyle.setFillForegroundColor(new XSSFColor(grayBg, null));
            metaLabelStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            setThinBorders(metaLabelStyle);

            XSSFCellStyle metaValStyle = workbook.createCellStyle();
            metaValStyle.setFont(regularFont);
            setThinBorders(metaValStyle);

            XSSFCellStyle tableHeaderStyle = workbook.createCellStyle();
            tableHeaderStyle.setFont(boldWhiteFont);
            tableHeaderStyle.setAlignment(HorizontalAlignment.CENTER);
            tableHeaderStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            tableHeaderStyle.setWrapText(true);
            tableHeaderStyle.setFillForegroundColor(new XSSFColor(unitepcTeal, null));
            tableHeaderStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            setThinBorders(tableHeaderStyle);

            XSSFCellStyle dataLeftStyle = workbook.createCellStyle();
            dataLeftStyle.setFont(regularFont);
            dataLeftStyle.setAlignment(HorizontalAlignment.LEFT);
            dataLeftStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            setThinBorders(dataLeftStyle);

            XSSFCellStyle dataCenterStyle = workbook.createCellStyle();
            dataCenterStyle.setFont(regularFont);
            dataCenterStyle.setAlignment(HorizontalAlignment.CENTER);
            dataCenterStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            setThinBorders(dataCenterStyle);

            XSSFCellStyle markPStyle = workbook.createCellStyle();
            markPStyle.setFont(greenBoldFont);
            markPStyle.setAlignment(HorizontalAlignment.CENTER);
            markPStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            markPStyle.setFillForegroundColor(new XSSFColor(lightGreen, null));
            markPStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            setThinBorders(markPStyle);

            XSSFCellStyle markFStyle = workbook.createCellStyle();
            markFStyle.setFont(redBoldFont);
            markFStyle.setAlignment(HorizontalAlignment.CENTER);
            markFStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            markFStyle.setFillForegroundColor(new XSSFColor(lightRed, null));
            markFStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            setThinBorders(markFStyle);

            XSSFCellStyle markAStyle = workbook.createCellStyle();
            markAStyle.setFont(boldFont);
            markAStyle.setAlignment(HorizontalAlignment.CENTER);
            markAStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            markAStyle.setFillForegroundColor(new XSSFColor(lightAmber, null));
            markAStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            setThinBorders(markAStyle);

            XSSFCellStyle markLStyle = workbook.createCellStyle();
            markLStyle.setFont(boldFont);
            markLStyle.setAlignment(HorizontalAlignment.CENTER);
            markLStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            markLStyle.setFillForegroundColor(new XSSFColor(lightBlue, null));
            markLStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            setThinBorders(markLStyle);

            XSSFCellStyle habilitadoStyle = workbook.createCellStyle();
            habilitadoStyle.setFont(greenBoldFont);
            habilitadoStyle.setAlignment(HorizontalAlignment.CENTER);
            habilitadoStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            habilitadoStyle.setFillForegroundColor(new XSSFColor(lightGreen, null));
            habilitadoStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            setThinBorders(habilitadoStyle);

            XSSFCellStyle inhabilitadoStyle = workbook.createCellStyle();
            inhabilitadoStyle.setFont(redBoldFont);
            inhabilitadoStyle.setAlignment(HorizontalAlignment.CENTER);
            inhabilitadoStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            inhabilitadoStyle.setFillForegroundColor(new XSSFColor(lightRed, null));
            inhabilitadoStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            setThinBorders(inhabilitadoStyle);

            XSSFCellStyle summaryStyle = workbook.createCellStyle();
            summaryStyle.setFont(boldFont);
            summaryStyle.setAlignment(HorizontalAlignment.CENTER);
            summaryStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            summaryStyle.setFillForegroundColor(new XSSFColor(grayBg, null));
            summaryStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            setThinBorders(summaryStyle);

            int totalCols = Math.max(10, 4 + sesiones.size() + 6); // Col 0..3 (fixed) + N dates + 6 totals (P, F, A, L, %, Estado)

            // Row 0: UNITEPC Main Header
            Row row0 = sheet.createRow(0);
            row0.setHeightInPoints(24);
            for (int c = 0; c < totalCols; c++) {
                Cell cell = row0.createCell(c);
                cell.setCellStyle(titleStyle);
            }
            row0.getCell(0).setCellValue("UNIVERSIDAD TÉCNICA PRIVADA COSMOS - UNITEPC");
            sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, totalCols - 1));

            // Row 1: Subtitle
            Row row1 = sheet.createRow(1);
            row1.setHeightInPoints(18);
            for (int c = 0; c < totalCols; c++) {
                Cell cell = row1.createCell(c);
                cell.setCellStyle(subtitleStyle);
            }
            row1.getCell(0).setCellValue("REGISTRO OFICIAL DE ASISTENCIA Y CONTROL DE CUMPLIMIENTO (REGLA 80%)");
            sheet.addMergedRegion(new CellRangeAddress(1, 1, 0, totalCols - 1));

            // Rows 3-5: Metadata block
            Row row3 = sheet.createRow(3);
            Cell c3_0 = row3.createCell(0); c3_0.setCellValue("Asignatura / Cátedra:"); c3_0.setCellStyle(metaLabelStyle);
            Cell c3_1 = row3.createCell(1); c3_1.setCellValue(cleanMateria + " - " + materiaNombre); c3_1.setCellStyle(metaValStyle);
            Cell c3_3 = row3.createCell(3); c3_3.setCellValue("Gestión Académica:"); c3_3.setCellStyle(metaLabelStyle);
            Cell c3_4 = row3.createCell(4); c3_4.setCellValue(cleanGestion); c3_4.setCellStyle(metaValStyle);

            Row row4 = sheet.createRow(4);
            Cell c4_0 = row4.createCell(0); c4_0.setCellValue("Docente Titular:"); c4_0.setCellStyle(metaLabelStyle);
            Cell c4_1 = row4.createCell(1); c4_1.setCellValue(resolvedDocente); c4_1.setCellStyle(metaValStyle);
            Cell c4_3 = row4.createCell(3); c4_3.setCellValue("Fecha Emisión:"); c4_3.setCellStyle(metaLabelStyle);
            Cell c4_4 = row4.createCell(4); c4_4.setCellValue(LocalDate.now().format(DATE_FMT)); c4_4.setCellStyle(metaValStyle);

            Row row5 = sheet.createRow(5);
            Cell c5_0 = row5.createCell(0); c5_0.setCellValue("Total Sesiones:"); c5_0.setCellStyle(metaLabelStyle);
            Cell c5_1 = row5.createCell(1); c5_1.setCellValue(sesiones.size() + " clases registradas"); c5_1.setCellStyle(metaValStyle);
            Cell c5_3 = row5.createCell(3); c5_3.setCellValue("Normativa 80%:"); c5_3.setCellStyle(metaLabelStyle);
            Cell c5_4 = row5.createCell(4); c5_4.setCellValue(">= 80% Habilitado a Examen Final"); c5_4.setCellStyle(metaValStyle);

            // Table Headers at Row 7
            int tableHeaderRowIdx = 7;
            Row headerRow = sheet.createRow(tableHeaderRowIdx);
            headerRow.setHeightInPoints(28);

            String[] fixedHeaders = {"Nº", "Código Estudiantil", "Apellidos y Nombres", "Carrera"};
            for (int i = 0; i < fixedHeaders.length; i++) {
                Cell c = headerRow.createCell(i);
                c.setCellValue(fixedHeaders[i]);
                c.setCellStyle(tableHeaderStyle);
            }

            // Date Matrix Columns
            int colIdx = 4;
            for (AsistenciaSesion s : sesiones) {
                Cell c = headerRow.createCell(colIdx++);
                String dateLabel = s.getFecha().format(SHORT_DATE_FMT) + "\n" +
                        ("PRACTICA".equalsIgnoreCase(s.getTipoClase()) ? "(P)" : "(T)");
                c.setCellValue(dateLabel);
                c.setCellStyle(tableHeaderStyle);
            }

            // Trailing Metric Columns
            String[] metricHeaders = {"Total P", "Total F", "Total A", "Total L", "% Asist.", "Dictamen 80%"};
            for (String mh : metricHeaders) {
                Cell c = headerRow.createCell(colIdx++);
                c.setCellValue(mh);
                c.setCellStyle(tableHeaderStyle);
            }

            // Organize marks into lookup: sesionId -> (estudianteCodigo -> AsistenciaEstudiante)
            Map<Long, Map<String, AsistenciaEstudiante>> marksBySessionAndStudent = new HashMap<>();
            for (AsistenciaEstudiante m : todasMarcas) {
                if (m.getSesion() != null && m.getSesion().getId() != null) {
                    marksBySessionAndStudent
                            .computeIfAbsent(m.getSesion().getId(), k -> new HashMap<>())
                            .put(m.getEstudianteCodigo(), m);
                }
            }

            // Group students by career
            Map<String, List<AsistenciaEstudiante>> marksByStudent = todasMarcas.stream()
                    .collect(Collectors.groupingBy(AsistenciaEstudiante::getEstudianteCodigo, LinkedHashMap::new, Collectors.toList()));

            // Extract unique students with their metadata
            class StudentRowData {
                final String code;
                final String name;
                final String careerCode;
                final String careerName;

                StudentRowData(String code, String name, String careerCode, String careerName) {
                    this.code = code;
                    this.name = name;
                    this.careerCode = (careerCode != null && !careerCode.isBlank()) ? careerCode : "GENERAL";
                    this.careerName = (careerName != null && !careerName.isBlank()) ? careerName : "Carrera";
                }
            }

            List<StudentRowData> students = new ArrayList<>();
            for (Map.Entry<String, List<AsistenciaEstudiante>> entry : marksByStudent.entrySet()) {
                AsistenciaEstudiante first = entry.getValue().get(0);
                students.add(new StudentRowData(first.getEstudianteCodigo(), first.getEstudianteNombre(), first.getCarreraCodigo(), first.getCarreraNombre()));
            }

            // Group by career
            Map<String, List<StudentRowData>> byCareer = students.stream()
                    .collect(Collectors.groupingBy(s -> s.careerCode + " - " + s.careerName, LinkedHashMap::new, Collectors.toList()));

            int currentRowIdx = tableHeaderRowIdx + 1;
            int studentSeq = 1;

            int grandTotalP = 0;
            int grandTotalF = 0;
            int grandTotalA = 0;
            int grandTotalL = 0;
            double grandTotalPctSum = 0;

            class StudentAlertData {
                final String code, name, careerCode, nivel, motivo;
                final int p, f, a, l, consec;
                final double pct;

                StudentAlertData(String code, String name, String careerCode, int p, int f, int a, int l,
                                 double pct, int consec, String nivel, String motivo) {
                    this.code = code; this.name = name; this.careerCode = careerCode;
                    this.p = p; this.f = f; this.a = a; this.l = l;
                    this.pct = pct; this.consec = consec; this.nivel = nivel; this.motivo = motivo;
                }
            }
            List<StudentAlertData> alertRows = new ArrayList<>();

            for (Map.Entry<String, List<StudentRowData>> careerEntry : byCareer.entrySet()) {
                String careerTitle = careerEntry.getKey();
                List<StudentRowData> careerStudents = careerEntry.getValue();
                careerStudents.sort(Comparator.comparing(s -> s.name, String.CASE_INSENSITIVE_ORDER));

                // Career Divider Row
                Row careerDivider = sheet.createRow(currentRowIdx++);
                careerDivider.setHeightInPoints(20);
                byte[] cohortColor = careerTitle.toUpperCase().contains("TELECOM") ? violetHeader : indigoHeader;

                XSSFCellStyle careerStyle = workbook.createCellStyle();
                careerStyle.setFont(boldWhiteFont);
                careerStyle.setAlignment(HorizontalAlignment.LEFT);
                careerStyle.setVerticalAlignment(VerticalAlignment.CENTER);
                careerStyle.setFillForegroundColor(new XSSFColor(cohortColor, null));
                careerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
                setThinBorders(careerStyle);

                for (int c = 0; c < totalCols; c++) {
                    Cell cell = careerDivider.createCell(c);
                    cell.setCellStyle(careerStyle);
                }
                careerDivider.getCell(0).setCellValue("CARRERA: " + careerTitle.toUpperCase() + " (" + careerStudents.size() + " ESTUDIANTES)");
                sheet.addMergedRegion(new CellRangeAddress(currentRowIdx - 1, currentRowIdx - 1, 0, totalCols - 1));

                // Student Rows in this Career
                for (StudentRowData sData : careerStudents) {
                    Row sRow = sheet.createRow(currentRowIdx++);
                    sRow.setHeightInPoints(18);

                    Cell seqCell = sRow.createCell(0); seqCell.setCellValue(studentSeq++); seqCell.setCellStyle(dataCenterStyle);
                    Cell codeCell = sRow.createCell(1); codeCell.setCellValue(sData.code); codeCell.setCellStyle(dataCenterStyle);
                    Cell nameCell = sRow.createCell(2); nameCell.setCellValue(sData.name); nameCell.setCellStyle(dataLeftStyle);
                    Cell carCell = sRow.createCell(3); carCell.setCellValue(sData.careerCode); carCell.setCellStyle(dataCenterStyle);

                    int pCount = 0;
                    int fCount = 0;
                    int aCount = 0;
                    int lCount = 0;
                    int trailingAbsences = 0;

                    int dateCol = 4;
                    for (AsistenciaSesion s : sesiones) {
                        Cell markCell = sRow.createCell(dateCol++);
                        Map<String, AsistenciaEstudiante> sessionMarks = marksBySessionAndStudent.get(s.getId());
                        AsistenciaEstudiante mark = sessionMarks != null ? sessionMarks.get(sData.code) : null;

                        if (mark != null && mark.getEstado() != null) {
                            String code = mark.getEstado().getCodigo();
                            markCell.setCellValue(code);
                            if (mark.getEstado() == EstadoAsistencia.PRESENTE) {
                                markCell.setCellStyle(markPStyle);
                                pCount++;
                                trailingAbsences = 0;
                            } else if (mark.getEstado() == EstadoAsistencia.FALTA) {
                                markCell.setCellStyle(markFStyle);
                                fCount++;
                                trailingAbsences++;
                            } else if (mark.getEstado() == EstadoAsistencia.ATRASO) {
                                markCell.setCellStyle(markAStyle);
                                aCount++;
                                trailingAbsences = 0;
                            } else if (mark.getEstado() == EstadoAsistencia.LICENCIA) {
                                markCell.setCellStyle(markLStyle);
                                lCount++;
                                trailingAbsences = 0;
                            } else {
                                markCell.setCellStyle(dataCenterStyle);
                                trailingAbsences = 0;
                            }
                        } else {
                            markCell.setCellValue("-");
                            markCell.setCellStyle(dataCenterStyle);
                        }
                    }

                    double minPctThreshold = 80.0;
                    double warnPctThreshold = 85.0;
                    int consecThreshold = 2;
                    if (this.parametroConfiguracionService != null) {
                        var cfg = this.parametroConfiguracionService.resolveEffectiveConfig(sData.careerCode, null);
                        if (cfg != null) {
                            if (cfg.asistenciaMinimaPct() != null) minPctThreshold = cfg.asistenciaMinimaPct().doubleValue();
                            if (cfg.asistenciaAlertaPct() != null) warnPctThreshold = cfg.asistenciaAlertaPct().doubleValue();
                            if (cfg.faltasConsecutivasAlerta() != null) consecThreshold = cfg.faltasConsecutivasAlerta();
                        }
                    }

                    int totalSesiones = Math.max(1, sesiones.size());
                    double weightedPoints = pCount + (0.5 * aCount) + lCount;
                    double pct = sesiones.isEmpty() ? 100.0 :
                            BigDecimal.valueOf((weightedPoints / totalSesiones) * 100.0).setScale(1, RoundingMode.HALF_UP).doubleValue();
                    boolean cumple = pct >= minPctThreshold;

                    if (!cumple || trailingAbsences >= consecThreshold || aCount >= 3 || fCount >= 2 || pct < warnPctThreshold) {
                        String nivel = (!cumple || trailingAbsences >= (consecThreshold + 1) || (aCount >= 4 && pct < warnPctThreshold)) ? "CRITICO" : "ATENCION";
                        List<String> motivos = new ArrayList<>();
                        if (!cumple) {
                            motivos.add("Asistencia < " + (int) minPctThreshold + "% (" + pct + "%)");
                        } else if (pct < warnPctThreshold) {
                            motivos.add("Zona preventiva (" + pct + "% < " + (int) warnPctThreshold + "%)");
                        }
                        if (trailingAbsences >= consecThreshold) {
                            motivos.add(trailingAbsences + " faltas consecutivas");
                        } else if (fCount >= 2) {
                            motivos.add(fCount + " faltas acumuladas");
                        }
                        if (aCount >= 3) {
                            motivos.add(aCount + " atrasos recurrentes");
                        }
                        alertRows.add(new StudentAlertData(
                                sData.code, sData.name, sData.careerCode,
                                pCount, fCount, aCount, lCount, pct, trailingAbsences,
                                nivel, String.join(" · ", motivos)
                        ));
                    }

                    grandTotalP += pCount;
                    grandTotalF += fCount;
                    grandTotalA += aCount;
                    grandTotalL += lCount;
                    grandTotalPctSum += pct;

                    Cell cp = sRow.createCell(dateCol++); cp.setCellValue(pCount); cp.setCellStyle(dataCenterStyle);
                    Cell cf = sRow.createCell(dateCol++); cf.setCellValue(fCount); cf.setCellStyle(dataCenterStyle);
                    Cell ca = sRow.createCell(dateCol++); ca.setCellValue(aCount); ca.setCellStyle(dataCenterStyle);
                    Cell cl = sRow.createCell(dateCol++); cl.setCellValue(lCount); cl.setCellStyle(dataCenterStyle);
                    Cell cpct = sRow.createCell(dateCol++); cpct.setCellValue(pct + "%"); cpct.setCellStyle(dataCenterStyle);
                    Cell cEstado = sRow.createCell(dateCol);
                    cEstado.setCellValue(cumple ? "HABILITADO" : "INHABILITADO");
                    cEstado.setCellStyle(cumple ? habilitadoStyle : inhabilitadoStyle);
                }
            }

            // Summary Totals Row
            Row summaryRow = sheet.createRow(currentRowIdx++);
            summaryRow.setHeightInPoints(20);
            for (int c = 0; c < totalCols; c++) {
                Cell sc = summaryRow.createCell(c);
                sc.setCellStyle(summaryStyle);
            }
            summaryRow.getCell(0).setCellValue("TOTALES Y PROMEDIO GENERAL DE ASISTENCIA");
            sheet.addMergedRegion(new CellRangeAddress(currentRowIdx - 1, currentRowIdx - 1, 0, 3 + sesiones.size()));

            int sumCol = 4 + sesiones.size();
            summaryRow.getCell(sumCol++).setCellValue(grandTotalP);
            summaryRow.getCell(sumCol++).setCellValue(grandTotalF);
            summaryRow.getCell(sumCol++).setCellValue(grandTotalA);
            summaryRow.getCell(sumCol++).setCellValue(grandTotalL);

            double avgPct = students.isEmpty() ? 100.0 :
                    BigDecimal.valueOf(grandTotalPctSum / students.size()).setScale(1, RoundingMode.HALF_UP).doubleValue();
            summaryRow.getCell(sumCol++).setCellValue(avgPct + "%");
            summaryRow.getCell(sumCol).setCellValue(avgPct >= 80.0 ? "REGULAR (>=80%)" : "ALERTA (<80%)");

            // Signature Block
            currentRowIdx += 4;
            Row sigLineRow = sheet.createRow(currentRowIdx++);
            sigLineRow.setHeightInPoints(18);

            XSSFCellStyle topBorderStyle = workbook.createCellStyle();
            topBorderStyle.setBorderTop(BorderStyle.MEDIUM);
            topBorderStyle.setFont(boldFont);
            topBorderStyle.setAlignment(HorizontalAlignment.CENTER);

            int docSigStart = 1;
            int docSigEnd = Math.min(3, totalCols - 1);
            int dirSigStart = Math.max(docSigEnd + 2, totalCols - 4);
            int dirSigEnd = totalCols - 1;

            for (int c = docSigStart; c <= docSigEnd; c++) {
                Cell sc = sigLineRow.createCell(c);
                sc.setCellStyle(topBorderStyle);
            }
            sigLineRow.getCell(docSigStart).setCellValue("Docente Titular de Asignatura");
            if (docSigEnd > docSigStart) {
                sheet.addMergedRegion(new CellRangeAddress(currentRowIdx - 1, currentRowIdx - 1, docSigStart, docSigEnd));
            }

            if (dirSigStart < totalCols) {
                for (int c = dirSigStart; c <= dirSigEnd; c++) {
                    Cell sc = sigLineRow.createCell(c);
                    sc.setCellStyle(topBorderStyle);
                }
                sigLineRow.getCell(dirSigStart).setCellValue("Director / Jefe de Carrera");
                if (dirSigEnd > dirSigStart) {
                    sheet.addMergedRegion(new CellRangeAddress(currentRowIdx - 1, currentRowIdx - 1, dirSigStart, dirSigEnd));
                }
            }

            Row sigNameRow = sheet.createRow(currentRowIdx);
            sigNameRow.setHeightInPoints(16);
            Cell docNameCell = sigNameRow.createCell(docSigStart);
            docNameCell.setCellValue(resolvedDocente);
            docNameCell.setCellStyle(dataCenterStyle);
            if (docSigEnd > docSigStart) {
                sheet.addMergedRegion(new CellRangeAddress(currentRowIdx, currentRowIdx, docSigStart, docSigEnd));
            }

            if (dirSigStart < totalCols) {
                Cell dirNameCell = sigNameRow.createCell(dirSigStart);
                dirNameCell.setCellValue("Dirección de Carrera");
                dirNameCell.setCellStyle(dataCenterStyle);
                if (dirSigEnd > dirSigStart) {
                    sheet.addMergedRegion(new CellRangeAddress(currentRowIdx, currentRowIdx, dirSigStart, dirSigEnd));
                }
            }

            // Adjust column widths
            sheet.setColumnWidth(0, 1500);  // Nº
            sheet.setColumnWidth(1, 3800);  // Code
            sheet.setColumnWidth(2, 8500);  // Name
            sheet.setColumnWidth(3, 3000);  // Career
            for (int i = 0; i < sesiones.size(); i++) {
                sheet.setColumnWidth(4 + i, 2200); // Date cols
            }
            int trailStart = 4 + sesiones.size();
            sheet.setColumnWidth(trailStart++, 2200); // P
            sheet.setColumnWidth(trailStart++, 2200); // F
            sheet.setColumnWidth(trailStart++, 2200); // A
            sheet.setColumnWidth(trailStart++, 2200); // L
            sheet.setColumnWidth(trailStart++, 2600); // %
            sheet.setColumnWidth(trailStart, 3800);   // Estado

            // Second Sheet: Alertas y Seguimiento Estudiantil
            Sheet alertSheet = workbook.createSheet("Alertas y Seguimiento");
            alertSheet.setDisplayGridlines(true);
            alertSheet.setPrintGridlines(true);

            Map<String, List<SeguimientoAccionEstudiante>> accionesPorEst = (this.accionRepository != null)
                    ? this.accionRepository.findByMateriaCodigoAndGestionCodigoOrderByCreadoEnDesc(cleanMateria, cleanGestion)
                            .stream()
                            .collect(Collectors.groupingBy(SeguimientoAccionEstudiante::getEstudianteCodigo))
                    : Collections.emptyMap();

            int alertCols = 13;
            Row aTitleRow = alertSheet.createRow(0);
            aTitleRow.setHeightInPoints(24);
            for (int c = 0; c < alertCols; c++) {
                Cell cell = aTitleRow.createCell(c);
                cell.setCellStyle(titleStyle);
            }
            aTitleRow.getCell(0).setCellValue("UNITEPC SISA — ALERTAS TEMPRANAS Y APOYO ESTUDIANTIL (" + cleanMateria + " · " + cleanGestion + ")");
            alertSheet.addMergedRegion(new CellRangeAddress(0, 0, 0, alertCols - 1));

            Row aHeadRow = alertSheet.createRow(2);
            aHeadRow.setHeightInPoints(24);
            String[] aHeaders = {"Nº", "Código", "Apellidos y Nombres", "Carrera", "P", "F", "A", "L", "% Asist.", "Faltas Consec.", "Nivel Alerta", "Motivo / Riesgo", "Acciones de Apoyo"};
            for (int c = 0; c < aHeaders.length; c++) {
                Cell cell = aHeadRow.createCell(c);
                cell.setCellValue(aHeaders[c]);
                cell.setCellStyle(tableHeaderStyle);
            }

            alertRows.sort(Comparator.comparing((StudentAlertData r) -> "CRITICO".equals(r.nivel) ? 0 : 1)
                    .thenComparingDouble(r -> r.pct)
                    .thenComparing(r -> r.name, String.CASE_INSENSITIVE_ORDER));

            int aRowIdx = 3;
            if (alertRows.isEmpty()) {
                Row emptyRow = alertSheet.createRow(aRowIdx);
                emptyRow.setHeightInPoints(20);
                for (int c = 0; c < alertCols; c++) {
                    Cell cell = emptyRow.createCell(c);
                    cell.setCellStyle(habilitadoStyle);
                }
                emptyRow.getCell(0).setCellValue("Sin estudiantes en alerta temprana ni con atrasos o faltas recurrentes.");
                alertSheet.addMergedRegion(new CellRangeAddress(aRowIdx, aRowIdx, 0, alertCols - 1));
            } else {
                int seq = 1;
                for (StudentAlertData ar : alertRows) {
                    Row r = alertSheet.createRow(aRowIdx++);
                    r.setHeightInPoints(20);
                    Cell c0 = r.createCell(0); c0.setCellValue(seq++); c0.setCellStyle(dataCenterStyle);
                    Cell c1 = r.createCell(1); c1.setCellValue(ar.code); c1.setCellStyle(dataCenterStyle);
                    Cell c2 = r.createCell(2); c2.setCellValue(ar.name); c2.setCellStyle(dataLeftStyle);
                    Cell c3 = r.createCell(3); c3.setCellValue(ar.careerCode); c3.setCellStyle(dataCenterStyle);
                    Cell c4 = r.createCell(4); c4.setCellValue(ar.p); c4.setCellStyle(dataCenterStyle);
                    Cell c5 = r.createCell(5); c5.setCellValue(ar.f); c5.setCellStyle(dataCenterStyle);
                    Cell c6 = r.createCell(6); c6.setCellValue(ar.a); c6.setCellStyle(dataCenterStyle);
                    Cell c7 = r.createCell(7); c7.setCellValue(ar.l); c7.setCellStyle(dataCenterStyle);
                    Cell c8 = r.createCell(8); c8.setCellValue(ar.pct + "%"); c8.setCellStyle(dataCenterStyle);
                    Cell c9 = r.createCell(9); c9.setCellValue(ar.consec); c9.setCellStyle(dataCenterStyle);
                    Cell c10 = r.createCell(10); c10.setCellValue(ar.nivel);
                    c10.setCellStyle("CRITICO".equals(ar.nivel) ? inhabilitadoStyle : markAStyle);
                    Cell c11 = r.createCell(11); c11.setCellValue(ar.motivo); c11.setCellStyle(dataLeftStyle);

                    List<SeguimientoAccionEstudiante> stAccs = accionesPorEst.getOrDefault(ar.code, Collections.emptyList());
                    String accSummary = stAccs.isEmpty()
                            ? "Sin acciones registradas"
                            : stAccs.size() + " acción(es) — [" + stAccs.get(0).getEstado() + "] " + stAccs.get(0).getTipoAccion();
                    Cell c12 = r.createCell(12); c12.setCellValue(accSummary); c12.setCellStyle(dataLeftStyle);
                }
            }

            int[] aWidths = {1400, 3600, 8200, 2800, 1500, 1500, 1500, 1500, 2600, 3000, 3200, 9000, 8500};
            for (int c = 0; c < aWidths.length; c++) {
                alertSheet.setColumnWidth(c, aWidths[c]);
            }

            workbook.write(baos);
            return baos.toByteArray();
        } catch (Exception e) {
            log.error("Error generating UNITEPC Attendance Excel: {}", e.getMessage(), e);
            throw new ScuException(
                    "OFFICE_EXPORT_ERROR",
                    "Error al generar documento Excel de Asistencia: " + e.getMessage(),
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    e
            );
        }
    }

    private String resolveActiveGestionCodigo() {
        if (this.gestionRepository != null) {
            return this.gestionRepository.findByEstado(bo.edu.unitepc.sisa.domain.enums.EstadoGestion.EN_CURSO)
                    .stream().findFirst()
                    .map(bo.edu.unitepc.sisa.domain.model.Gestion::getCodigo)
                    .orElse("2-2026");
        }
        return "2-2026";
    }

    private void setThinBorders(CellStyle style) {
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
    }
}
