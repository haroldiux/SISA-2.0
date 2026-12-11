package bo.edu.unitepc.sisa.infrastructure.office;

import bo.edu.unitepc.sisa.api.dto.curriculo.CurricularValidationReport;
import bo.edu.unitepc.sisa.api.request.ScuPacDto;
import bo.edu.unitepc.sisa.api.request.ScuPacRequest;
import bo.edu.unitepc.sisa.api.request.ScuSesionMatriz7Dto;
import bo.edu.unitepc.sisa.domain.enums.HitoEvaluativo;
import bo.edu.unitepc.sisa.domain.enums.InstrumentoEvaluacion;
import bo.edu.unitepc.sisa.domain.enums.TipoSesion;
import bo.edu.unitepc.sisa.domain.model.Pac;
import bo.edu.unitepc.sisa.domain.model.SesionMatriz7;
import bo.edu.unitepc.sisa.domain.repository.CarreraRepository;
import bo.edu.unitepc.sisa.infrastructure.office.strategy.impl.PacGeneralParser;
import bo.edu.unitepc.sisa.infrastructure.office.strategy.impl.PacPracticoParser;
import bo.edu.unitepc.sisa.service.linter.CurricularLinterService;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.core.io.DefaultResourceLoader;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies PAC Matriz 7 "Resultados de Aprendizaje" parsing, legacy alias compatibility,
 * Excel export header normalization, and Curricular Linter reporting.
 */
class PacResultadosAprendizajeParserTest {

    private final DefaultResourceLoader resourceLoader = new DefaultResourceLoader();
    private final PacGeneralParser pacGeneralParser = new PacGeneralParser(resourceLoader);
    private final PacExcelParser pacExcelParser = new PacExcelParser();
    private final PacPracticoParser pacPracticoParser = new PacPracticoParser(resourceLoader);

    private byte[] buildSamplePacWorkbook(String lastColumnHeader, String lastColumnValue) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            XSSFSheet sh = wb.createSheet("PAC");
            Row sec7 = sh.createRow(1);
            sec7.createCell(1).setCellValue("7. ESTRUCTURA DE UNIDADES DE APRENDIZAJE");

            Row hdr = sh.createRow(2);
            hdr.createCell(1).setCellValue("SEMANAS");
            hdr.createCell(2).setCellValue("SESIONES");
            hdr.createCell(3).setCellValue("N° TEMA");
            hdr.createCell(4).setCellValue("TITULO DEL TEMA");
            hdr.createCell(5).setCellValue("CONCEPTUAL");
            hdr.createCell(6).setCellValue("PROCEDIMENTAL");
            hdr.createCell(7).setCellValue("ACTITUDINAL");
            hdr.createCell(8).setCellValue("CRITERIOS DE DESEMPEÑO");
            hdr.createCell(9).setCellValue(lastColumnHeader);

            Row row = sh.createRow(3);
            row.createCell(1).setCellValue(1);
            row.createCell(2).setCellValue("1°");
            row.createCell(3).setCellValue("Tema 1:");
            row.createCell(4).setCellValue("Algoritmos y lógica");
            row.createCell(5).setCellValue("Define algoritmos");
            row.createCell(6).setCellValue("Diseña diagramas");
            row.createCell(7).setCellValue("Trabaja con orden");
            row.createCell(8).setCellValue("Resuelve ejercicios base");
            row.createCell(9).setCellValue(lastColumnValue);

            wb.write(baos);
            return baos.toByteArray();
        }
    }

    @Test
    @DisplayName("Parses official RESULTADOS DE APRENDIZAJE header in PacGeneralParser and PacExcelParser")
    void parsesResultadosDeAprendizajeColumn() throws Exception {
        String expectedOutcome = "Implementa algoritmos secuenciales verificados mediante pruebas de escritorio";
        byte[] bytes = buildSamplePacWorkbook("RESULTADOS DE APRENDIZAJE", expectedOutcome);

        ScuPacDto dto = pacGeneralParser.parse(new ByteArrayInputStream(bytes), "PAC_NEW.xlsx");
        assertEquals(1, dto.getMatriz7().size());
        assertEquals(expectedOutcome, dto.getMatriz7().get(0).getResultadoAprendizaje());
        assertEquals(expectedOutcome, dto.getMatriz7().get(0).getEvidenciaAprendizaje());

        ScuPacRequest req = pacExcelParser.parsePac(new ByteArrayInputStream(bytes), 1L);
        assertEquals(1, req.getMatriz7().size());
        assertEquals(expectedOutcome, req.getMatriz7().get(0).getResultadoAprendizaje());
        assertEquals(expectedOutcome, req.getMatriz7().get(0).getEvidenciaAprendizaje());
    }

    @Test
    @DisplayName("Accepts legacy INSTRUMENTOS DE EVALUACION header alias when importing older PAC files")
    void acceptsLegacyInstrumentosAlias() throws Exception {
        String legacyVal = "Rúbrica analítica de desempeño";
        byte[] bytes = buildSamplePacWorkbook("INSTRUMENTOS DE EVALUACION", legacyVal);

        ScuPacDto dto = pacGeneralParser.parse(new ByteArrayInputStream(bytes), "PAC_LEGACY.xlsx");
        assertEquals(1, dto.getMatriz7().size());
        assertEquals(legacyVal, dto.getMatriz7().get(0).getResultadoAprendizaje());

        ScuPacRequest req = pacExcelParser.parsePac(new ByteArrayInputStream(bytes), 1L);
        assertEquals(1, req.getMatriz7().size());
        assertEquals(legacyVal, req.getMatriz7().get(0).getResultadoAprendizaje());
    }

    @Test
    @DisplayName("Exports RESULTADOS DE APRENDIZAJE header in template-based and programmatic PAC General Excel")
    void exportsResultadosDeAprendizajeHeader() throws Exception {
        ScuPacDto dto = new ScuPacDto();
        dto.setCarrera("Ingeniería de Sistemas");
        dto.setNombreAsignatura("Programación I");
        dto.setCodigoAsignatura("SIS-113");
        dto.setMatriz7(List.of(ScuSesionMatriz7Dto.builder()
                .semana(1)
                .nroSesion(1)
                .fechaProgramada(LocalDate.now())
                .tipoSesion(TipoSesion.TEORICA)
                .unidadTematica("Unidad 1")
                .contenidoEspecifico("Tema 1")
                .saberConceptual("Conceptos")
                .saberProcedimental("Práctica")
                .saberActitudinal("Actitud")
                .criterioDesempeno("Criterio")
                .resultadoAprendizaje("Demuestra dominio de algoritmos secuenciales")
                .evidenciaAprendizaje("Demuestra dominio de algoritmos secuenciales")
                .instrumentoEvaluacion(InstrumentoEvaluacion.RUBRICA)
                .hitoEvaluativo(HitoEvaluativo.REGULAR)
                .build()));

        byte[] generated = pacGeneralParser.generate(dto, null);
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(generated))) {
            XSSFSheet sh = wb.getSheetAt(0);
            boolean foundResultadosHeader = false;
            boolean foundLegacyHeader = false;
            for (int r = 0; r <= sh.getLastRowNum(); r++) {
                Row row = sh.getRow(r);
                if (row == null || row.getCell(9) == null) continue;
                String val = row.getCell(9).toString().toUpperCase();
                if (val.contains("RESULTADOS DE APRENDIZAJE")) foundResultadosHeader = true;
                if (val.contains("INSTRUMENTOS DE EVALUACION")) foundLegacyHeader = true;
            }
            assertTrue(foundResultadosHeader, "Exported PAC General workbook must contain RESULTADOS DE APRENDIZAJE header");
            assertFalse(foundLegacyHeader, "Exported PAC General workbook must not contain legacy INSTRUMENTOS DE EVALUACION header");
        }

        OfficeTemplateService templateService = new OfficeTemplateService(resourceLoader, Mockito.mock(CarreraRepository.class));
        Pac pac = new Pac();
        pac.setPacType("GRAL");
        SesionMatriz7 ses = new SesionMatriz7();
        ses.setSemana(1);
        ses.setNroSesion(1);
        ses.setContenidoEspecifico("Tema 1");
        ses.setSaberConceptual("Conceptos");
        ses.setSaberProcedimental("Práctica");
        ses.setSaberActitudinal("Actitud");
        ses.setCriterioDesempeno("Criterio");
        ses.setEvidenciaAprendizaje("Resultado esperado");
        pac.setSesiones(List.of(ses));

        byte[] exported = templateService.exportPacXlsx(pac, null, "GRAL", null);
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(exported))) {
            XSSFSheet sh = wb.getSheetAt(0);
            String hdr = sh.getRow(52).getCell(9).getStringCellValue();
            assertEquals("RESULTADOS DE APRENDIZAJE", hdr);
        }
    }

    @Test
    @DisplayName("CurricularLinterService counts Resultados de Aprendizaje and flags missing outcome cell")
    void linterReportsResultadosCountAndWarningWhenBlank() throws Exception {
        byte[] bytes = buildSamplePacWorkbook("RESULTADOS DE APRENDIZAJE", "");
        CurricularLinterService linter = new CurricularLinterService(null, pacExcelParser, null, pacPracticoParser);

        CurricularValidationReport report = linter.validateCronogramaMatriz7Xlsx(bytes, "PAC.xlsx", 1L, "SIS-113", "Programación I", 1);
        assertEquals(0, report.getResumenContenido().get("totalResultadosCompletos"));
        assertTrue(report.getDiscrepancias().stream().anyMatch(d -> "RESULTADO_APRENDIZAJE_VACIO".equals(d.getCodigoRegla())));
    }
}
