package bo.edu.unitepc.sisa.service;

import bo.edu.unitepc.sisa.api.dto.SeguimientoAccionEstudianteDto;
import bo.edu.unitepc.sisa.api.request.GuardarAccionEstudiantilRequest;
import bo.edu.unitepc.sisa.domain.model.SeguimientoAccionEstudiante;
import bo.edu.unitepc.sisa.domain.model.Usuario;
import bo.edu.unitepc.sisa.domain.repository.SeguimientoAccionEstudianteRepository;
import bo.edu.unitepc.sisa.domain.repository.UsuarioRepository;
import bo.edu.unitepc.sisa.exception.ScuException;
import bo.edu.unitepc.sisa.infrastructure.security.TenantContext;
import bo.edu.unitepc.sisa.infrastructure.security.TenantInfo;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

/**
 * Service managing early-support and follow-up intervention actions for students at attendance risk.
 */
@Service
public class ScuAccionEstudiantilService {

    private static final Set<String> VALID_ESTADOS = Set.of("ABIERTO", "EN_SEGUIMIENTO", "RESUELTO");

    private final SeguimientoAccionEstudianteRepository accionRepository;
    private final UsuarioRepository usuarioRepository;

    public ScuAccionEstudiantilService(
            SeguimientoAccionEstudianteRepository accionRepository,
            UsuarioRepository usuarioRepository) {
        this.accionRepository = accionRepository;
        this.usuarioRepository = usuarioRepository;
    }

    @Transactional
    public SeguimientoAccionEstudianteDto registrarAccion(GuardarAccionEstudiantilRequest request) {
        ActorInfo actor = resolveCurrentActor();

        SeguimientoAccionEstudiante entity = new SeguimientoAccionEstudiante();
        entity.setMateriaCodigo(request.materiaCodigo().trim());
        entity.setMateriaNombre(request.materiaNombre() != null ? request.materiaNombre().trim() : null);
        entity.setCarreraCodigo(hasText(request.carreraCodigo()) ? request.carreraCodigo().trim() : "CARSIS");
        entity.setGestionCodigo(hasText(request.gestionCodigo()) ? request.gestionCodigo().trim() : "2-2026");
        entity.setEstudianteCodigo(request.estudianteCodigo().trim());
        entity.setEstudianteNombre(request.estudianteNombre().trim());
        entity.setTipoAlerta(hasText(request.tipoAlerta()) ? request.tipoAlerta().trim().toUpperCase() : "PREVENTIVO");
        entity.setTipoAccion(request.tipoAccion().trim().toUpperCase());
        entity.setDetalle(request.detalle().trim());
        entity.setEstado(normalizeEstado(request.estado(), "ABIERTO"));
        entity.setRegistradoPorUsername(actor.username());
        entity.setRegistradoPorNombre(actor.nombreCompleto());
        entity.setRegistradoPorRol(actor.rol());

        return mapToDto(this.accionRepository.save(entity));
    }

    @Transactional(readOnly = true)
    public List<SeguimientoAccionEstudianteDto> listarPorMateria(
            String materiaCodigo, String gestionCodigo, String estudianteCodigo) {
        String cleanMateria = materiaCodigo != null ? materiaCodigo.trim() : "";
        String cleanGestion = hasText(gestionCodigo) ? gestionCodigo.trim() : "2-2026";
        List<SeguimientoAccionEstudiante> rows = hasText(estudianteCodigo)
                ? this.accionRepository.findByMateriaCodigoAndGestionCodigoAndEstudianteCodigoOrderByCreadoEnDesc(
                        cleanMateria, cleanGestion, estudianteCodigo.trim())
                : this.accionRepository.findByMateriaCodigoAndGestionCodigoOrderByCreadoEnDesc(
                        cleanMateria, cleanGestion);
        return rows.stream().map(this::mapToDto).toList();
    }

    @Transactional(readOnly = true)
    public List<SeguimientoAccionEstudianteDto> listarPorCarrera(String carreraCodigo, String gestionCodigo) {
        String cleanCarrera = carreraCodigo != null ? carreraCodigo.trim() : "";
        String cleanGestion = hasText(gestionCodigo) ? gestionCodigo.trim() : "2-2026";
        return this.accionRepository
                .findByCarreraCodigoAndGestionCodigoOrderByCreadoEnDesc(cleanCarrera, cleanGestion)
                .stream()
                .map(this::mapToDto)
                .toList();
    }

    @Transactional
    public SeguimientoAccionEstudianteDto actualizarEstado(Long id, String nuevoEstado, String notaSeguimiento) {
        SeguimientoAccionEstudiante entity = this.accionRepository.findById(id)
                .orElseThrow(() -> new ScuException(
                        "ACCION_NOT_FOUND",
                        "No se encontró la acción de seguimiento #" + id,
                        HttpStatus.NOT_FOUND));

        String cleanEstado = normalizeEstado(nuevoEstado, entity.getEstado());
        entity.setEstado(cleanEstado);
        if (hasText(notaSeguimiento)) {
            ActorInfo actor = resolveCurrentActor();
            entity.setDetalle(entity.getDetalle() + "\n[Seguimiento " + actor.nombreCompleto() + "]: " + notaSeguimiento.trim());
        }
        return mapToDto(this.accionRepository.save(entity));
    }

    private String normalizeEstado(String rawEstado, String fallback) {
        if (!hasText(rawEstado)) {
            return fallback;
        }
        String upper = rawEstado.trim().toUpperCase();
        if (!VALID_ESTADOS.contains(upper)) {
            throw new ScuException(
                    "INVALID_ESTADO",
                    "Estado de seguimiento no válido. Valores permitidos: ABIERTO, EN_SEGUIMIENTO, RESUELTO",
                    HttpStatus.BAD_REQUEST);
        }
        return upper;
    }

    private ActorInfo resolveCurrentActor() {
        String username = null;
        String rol = null;

        TenantInfo info = TenantContext.getTenantInfo();
        if (info != null) {
            if (hasText(info.getUsername())) {
                username = info.getUsername().trim();
            }
            if (info.getRol() != null) {
                rol = info.getRol().name();
            }
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!hasText(username) && auth != null && hasText(auth.getName())) {
            username = auth.getName().trim();
        }
        if (!hasText(rol) && auth != null && auth.getAuthorities() != null && !auth.getAuthorities().isEmpty()) {
            rol = auth.getAuthorities().iterator().next().getAuthority();
        }
        if (!hasText(username)) {
            username = "docente.sisa";
        }
        if (!hasText(rol)) {
            rol = "ROLE_DOCENTE";
        }

        String nombreCompleto = username;
        if (this.usuarioRepository != null) {
            Usuario u = this.usuarioRepository.findByUsername(username).orElse(null);
            if (u != null) {
                String full = ((u.getNombres() != null ? u.getNombres() : "") + " "
                        + (u.getApellidos() != null ? u.getApellidos() : "")).trim();
                if (!full.isEmpty()) {
                    nombreCompleto = full;
                }
            }
        }
        return new ActorInfo(username, nombreCompleto, rol);
    }

    private SeguimientoAccionEstudianteDto mapToDto(SeguimientoAccionEstudiante entity) {
        return new SeguimientoAccionEstudianteDto(
                entity.getId(),
                entity.getMateriaCodigo(),
                entity.getMateriaNombre(),
                entity.getCarreraCodigo(),
                entity.getGestionCodigo(),
                entity.getEstudianteCodigo(),
                entity.getEstudianteNombre(),
                entity.getTipoAlerta(),
                entity.getTipoAccion(),
                entity.getDetalle(),
                entity.getEstado(),
                entity.getRegistradoPorUsername(),
                entity.getRegistradoPorNombre(),
                entity.getRegistradoPorRol(),
                entity.getCreadoEn(),
                entity.getActualizadoEn()
        );
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private record ActorInfo(String username, String nombreCompleto, String rol) {}
}
