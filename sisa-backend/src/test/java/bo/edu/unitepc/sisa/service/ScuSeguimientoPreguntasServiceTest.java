package bo.edu.unitepc.sisa.service;

import bo.edu.unitepc.sisa.api.dto.SeguimientoClaseDto;
import bo.edu.unitepc.sisa.domain.enums.EstadoCumplimientoTema;
import bo.edu.unitepc.sisa.domain.enums.TipoSesion;
import bo.edu.unitepc.sisa.domain.model.SeguimientoClase;
import bo.edu.unitepc.sisa.domain.model.SeguimientoPreguntaArchivo;
import bo.edu.unitepc.sisa.domain.repository.SeguimientoClaseRepository;
import bo.edu.unitepc.sisa.domain.repository.SeguimientoPreguntaArchivoRepository;
import bo.edu.unitepc.sisa.exception.ScuException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ScuSeguimientoPreguntasServiceTest {

    @Mock
    private SeguimientoClaseRepository seguimientoRepository;

    @Mock
    private SeguimientoPreguntaArchivoRepository archivoRepository;

    @InjectMocks
    private ScuSeguimientoPreguntasService service;

    private SeguimientoClase seguimiento;

    @BeforeEach
    void setUp() {
        seguimiento = new SeguimientoClase();
        seguimiento.setId(77L);
        seguimiento.setMateriaCodigo("SIS-213");
        seguimiento.setCarreraCodigo("CARSIS");
        seguimiento.setDocenteCi("4892104");
        seguimiento.setFechaEjecucion(LocalDate.now());
        seguimiento.setTipoClase(TipoSesion.TEORICA);
        seguimiento.setComision("TA-01");
        seguimiento.setEstadoCumplimiento(EstadoCumplimientoTema.TOTALMENTE_CUMPLIDO);
    }

    @Test
    @DisplayName("Subir archivo PDF de banco de preguntas actualiza metadatos y marca temaFinalizado")
    void uploadPreguntasArchivo_PdfSuccess() {
        byte[] content = "%PDF-1.4 Preguntas Unidad 3".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile(
                "file", "banco_unidad3.pdf", "application/pdf", content);

        when(seguimientoRepository.findById(77L)).thenReturn(Optional.of(seguimiento));
        when(archivoRepository.findBySeguimientoId(77L)).thenReturn(Optional.empty());
        when(archivoRepository.save(any(SeguimientoPreguntaArchivo.class))).thenAnswer(i -> i.getArgument(0));
        when(seguimientoRepository.save(any(SeguimientoClase.class))).thenAnswer(i -> i.getArgument(0));

        SeguimientoClaseDto dto = service.uploadPreguntasArchivo(77L, file);

        assertNotNull(dto);
        assertTrue(dto.temaFinalizado());
        assertTrue(dto.preguntasCompletas());
        assertEquals("banco_unidad3.pdf", dto.preguntasArchivoNombre());
        assertEquals("application/pdf", dto.preguntasArchivoTipo());
        assertEquals((long) content.length, dto.preguntasArchivoTamano());
        assertNotNull(dto.preguntasSubidasEn());
        verify(archivoRepository).save(any(SeguimientoPreguntaArchivo.class));
        verify(seguimientoRepository).save(seguimiento);
    }

    @Test
    @DisplayName("Rechazar extensión no permitida (.exe)")
    void uploadPreguntasArchivo_InvalidExtensionThrowsBadRequest() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "malware.exe", "application/octet-stream", "MZ".getBytes(StandardCharsets.UTF_8));

        when(seguimientoRepository.findById(77L)).thenReturn(Optional.of(seguimiento));

        ScuException ex = assertThrows(ScuException.class, () -> service.uploadPreguntasArchivo(77L, file));
        assertEquals("ERR_EXTENSION_NO_PERMITIDA", ex.getErrorCode());
        assertEquals(HttpStatus.BAD_REQUEST, ex.getHttpStatus());
        verify(archivoRepository, never()).save(any());
    }

    @Test
    @DisplayName("Eliminar archivo limpia metadatos y conserva preguntasSubidasEn si hay texto")
    void deletePreguntasArchivo_KeepsTimestampIfTextoExists() {
        seguimiento.setTemaFinalizado(true);
        seguimiento.setPreguntasTexto("1. ¿Qué es polimorfismo?");
        seguimiento.setPreguntasArchivoNombre("preguntas.docx");
        seguimiento.setPreguntasArchivoTipo("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        seguimiento.setPreguntasArchivoTamano(120L);

        SeguimientoPreguntaArchivo existing = new SeguimientoPreguntaArchivo();
        existing.setId(10L);
        existing.setSeguimiento(seguimiento);

        when(seguimientoRepository.findById(77L)).thenReturn(Optional.of(seguimiento));
        when(archivoRepository.findBySeguimientoId(77L)).thenReturn(Optional.of(existing));
        when(seguimientoRepository.save(any(SeguimientoClase.class))).thenAnswer(i -> i.getArgument(0));

        SeguimientoClaseDto dto = service.deletePreguntasArchivo(77L);

        assertNull(dto.preguntasArchivoNombre());
        assertNull(dto.preguntasArchivoTamano());
        assertTrue(dto.preguntasCompletas());
        verify(archivoRepository).delete(existing);
    }
}
