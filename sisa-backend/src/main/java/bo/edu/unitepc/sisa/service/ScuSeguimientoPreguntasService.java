package bo.edu.unitepc.sisa.service;

import bo.edu.unitepc.sisa.api.dto.SeguimientoClaseDto;
import bo.edu.unitepc.sisa.domain.model.SeguimientoClase;
import bo.edu.unitepc.sisa.domain.model.SeguimientoPreguntaArchivo;
import bo.edu.unitepc.sisa.domain.repository.SeguimientoClaseRepository;
import bo.edu.unitepc.sisa.domain.repository.SeguimientoPreguntaArchivoRepository;
import bo.edu.unitepc.sisa.exception.ScuException;
import bo.edu.unitepc.sisa.service.command.ScuSaveSeguimientoClaseCmd;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Servicio para gestión de archivos de banco de preguntas vinculados a seguimientos
 * de clase con tema o unidad finalizada.
 */
@Service
public class ScuSeguimientoPreguntasService {

    private static final long MAX_FILE_SIZE_BYTES = 20L * 1024L * 1024L;
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("pdf", "docx", "xlsx", "txt");
    private static final Map<String, String> EXTENSION_MIME_TYPES = Map.of(
            "pdf", "application/pdf",
            "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "txt", "text/plain; charset=UTF-8"
    );

    private final SeguimientoClaseRepository seguimientoRepository;
    private final SeguimientoPreguntaArchivoRepository archivoRepository;

    public ScuSeguimientoPreguntasService(
            SeguimientoClaseRepository seguimientoRepository,
            SeguimientoPreguntaArchivoRepository archivoRepository) {
        this.seguimientoRepository = seguimientoRepository;
        this.archivoRepository = archivoRepository;
    }

    @Transactional
    public SeguimientoClaseDto uploadPreguntasArchivo(Long seguimientoId, MultipartFile file) {
        if (seguimientoId == null) {
            throw new ScuException("ERR_SEGUIMIENTO_REQUERIDO", "Debe indicar el identificador del seguimiento", HttpStatus.BAD_REQUEST);
        }
        SeguimientoClase seguimiento = this.seguimientoRepository.findById(seguimientoId)
                .orElseThrow(() -> new ScuException(
                        "ERR_SEGUIMIENTO_NO_ENCONTRADO",
                        "No se encontró el seguimiento de clase solicitado",
                        HttpStatus.NOT_FOUND
                ));

        if (file == null || file.isEmpty()) {
            throw new ScuException("ERR_ARCHIVO_VACIO", "Debe seleccionar un archivo de banco de preguntas válido", HttpStatus.BAD_REQUEST);
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new ScuException("ERR_ARCHIVO_GRANDE", "El archivo supera el límite máximo permitido de 20 MB", HttpStatus.BAD_REQUEST);
        }

        String originalName = sanitizeFilename(file.getOriginalFilename());
        String ext = extractExtension(originalName);
        if (!ALLOWED_EXTENSIONS.contains(ext)) {
            throw new ScuException(
                    "ERR_EXTENSION_NO_PERMITIDA",
                    "Formato no permitido. Solo se aceptan archivos .pdf, .docx, .xlsx o .txt",
                    HttpStatus.BAD_REQUEST
            );
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new ScuException("ERR_LECTURA_ARCHIVO", "No se pudo leer el contenido del archivo enviado", HttpStatus.BAD_REQUEST);
        }

        String contentType = resolveContentType(file.getContentType(), ext);
        OffsetDateTime ahora = OffsetDateTime.now();

        SeguimientoPreguntaArchivo archivo = this.archivoRepository.findBySeguimientoId(seguimientoId)
                .orElseGet(SeguimientoPreguntaArchivo::new);
        archivo.setSeguimiento(seguimiento);
        archivo.setArchivoNombre(originalName);
        archivo.setArchivoTipo(contentType);
        archivo.setArchivoTamano((long) bytes.length);
        archivo.setArchivoDatos(bytes);
        archivo.setActualizadoEn(ahora);
        this.archivoRepository.save(archivo);

        seguimiento.setTemaFinalizado(Boolean.TRUE);
        seguimiento.setPreguntasArchivoNombre(originalName);
        seguimiento.setPreguntasArchivoTipo(contentType);
        seguimiento.setPreguntasArchivoTamano((long) bytes.length);
        seguimiento.setPreguntasSubidasEn(ahora);
        seguimiento.setActualizadoEn(ahora);
        SeguimientoClase saved = this.seguimientoRepository.save(seguimiento);

        return ScuSaveSeguimientoClaseCmd.mapToDto(saved, null);
    }

    @Transactional(readOnly = true)
    public SeguimientoPreguntaArchivo getPreguntasArchivo(Long seguimientoId) {
        if (seguimientoId == null) {
            throw new ScuException("ERR_SEGUIMIENTO_REQUERIDO", "Debe indicar el identificador del seguimiento", HttpStatus.BAD_REQUEST);
        }
        return this.archivoRepository.findBySeguimientoId(seguimientoId)
                .orElseThrow(() -> new ScuException(
                        "ERR_ARCHIVO_NO_ENCONTRADO",
                        "No existe un archivo de banco de preguntas adjunto para esta sesión",
                        HttpStatus.NOT_FOUND
                ));
    }

    @Transactional
    public SeguimientoClaseDto deletePreguntasArchivo(Long seguimientoId) {
        if (seguimientoId == null) {
            throw new ScuException("ERR_SEGUIMIENTO_REQUERIDO", "Debe indicar el identificador del seguimiento", HttpStatus.BAD_REQUEST);
        }
        SeguimientoClase seguimiento = this.seguimientoRepository.findById(seguimientoId)
                .orElseThrow(() -> new ScuException(
                        "ERR_SEGUIMIENTO_NO_ENCONTRADO",
                        "No se encontró el seguimiento de clase solicitado",
                        HttpStatus.NOT_FOUND
                ));

        this.archivoRepository.findBySeguimientoId(seguimientoId)
                .ifPresent(this.archivoRepository::delete);

        seguimiento.setPreguntasArchivoNombre(null);
        seguimiento.setPreguntasArchivoTipo(null);
        seguimiento.setPreguntasArchivoTamano(null);
        if (seguimiento.getPreguntasTexto() == null || seguimiento.getPreguntasTexto().isBlank()) {
            seguimiento.setPreguntasSubidasEn(null);
        }
        seguimiento.setActualizadoEn(OffsetDateTime.now());
        SeguimientoClase saved = this.seguimientoRepository.save(seguimiento);
        return ScuSaveSeguimientoClaseCmd.mapToDto(saved, null);
    }

    private String sanitizeFilename(String raw) {
        String name = (raw != null && !raw.isBlank()) ? raw.trim() : "banco-preguntas.pdf";
        int lastSlash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (lastSlash >= 0 && lastSlash + 1 < name.length()) {
            name = name.substring(lastSlash + 1);
        }
        name = name.replaceAll("[\\r\\n\\t\"]", "_");
        if (name.length() > 240) {
            String ext = extractExtension(name);
            name = name.substring(0, 230) + (ext.isEmpty() ? "" : "." + ext);
        }
        return name;
    }

    private String extractExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return "";
        }
        return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private String resolveContentType(String provided, String ext) {
        if (provided != null && !provided.isBlank()
                && !"application/octet-stream".equalsIgnoreCase(provided.trim())) {
            return provided.trim();
        }
        return EXTENSION_MIME_TYPES.getOrDefault(ext, "application/octet-stream");
    }
}
