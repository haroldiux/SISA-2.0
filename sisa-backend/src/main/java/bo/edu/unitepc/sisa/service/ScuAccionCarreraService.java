package bo.edu.unitepc.sisa.service;

import bo.edu.unitepc.sisa.api.dto.SeguimientoAccionCarreraDto;
import bo.edu.unitepc.sisa.api.request.GuardarAccionCarreraRequest;
import bo.edu.unitepc.sisa.domain.model.SeguimientoAccionCarrera;
import bo.edu.unitepc.sisa.domain.model.Usuario;
import bo.edu.unitepc.sisa.domain.repository.SeguimientoAccionCarreraRepository;
import bo.edu.unitepc.sisa.domain.repository.UsuarioRepository;
import bo.edu.unitepc.sisa.exception.ScuException;
import bo.edu.unitepc.sisa.infrastructure.security.TenantContext;
import bo.edu.unitepc.sisa.infrastructure.security.TenantInfo;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * Service managing Career Director pedagogical actions, corrective commitments,
 * and recurrence escalations toward Academic Directorate.
 */
@Service
public class ScuAccionCarreraService {

    private static final Set<String> VALID_ESTADOS = Set.of("PENDIENTE", "EN_SEGUIMIENTO", "CUMPLIDO", "ESCALADO");

    private final SeguimientoAccionCarreraRepository accionRepository;
    private final UsuarioRepository usuarioRepository;

    public ScuAccionCarreraService(
            SeguimientoAccionCarreraRepository accionRepository,
            UsuarioRepository usuarioRepository) {
        this.accionRepository = accionRepository;
        this.usuarioRepository = usuarioRepository;
    }

    @Transactional
    public SeguimientoAccionCarreraDto registrarAccion(GuardarAccionCarreraRequest request) {
        ActorInfo actor = resolveCurrentActor();

        String tipoAccion = request.tipoAccion().trim().toUpperCase();
        boolean esEscalamiento = Boolean.TRUE.equals(request.escaladoDirAcademica())
                || "ESCALAR_REINCIDENCIA".equals(tipoAccion);

        String severidad = hasText(request.severidad())
                ? request.severidad().trim().toUpperCase()
                : (esEscalamiento ? "REINCIDENCIA_GRAVE" : "PREVENTIVA");

        SeguimientoAccionCarrera entity = new SeguimientoAccionCarrera();
        entity.setCarreraCodigo(request.carreraCodigo().trim().toUpperCase());
        entity.setMateriaCodigo(request.materiaCodigo().trim().toUpperCase());
        entity.setMateriaNombre(hasText(request.materiaNombre()) ? request.materiaNombre().trim() : null);
        entity.setDocenteCi(hasText(request.docenteCi()) ? request.docenteCi().trim() : null);
        entity.setDocenteNombre(hasText(request.docenteNombre()) ? request.docenteNombre().trim() : null);
        entity.setSedeId(actor.sedeId());
        entity.setGestionCodigo(hasText(request.gestionCodigo()) ? request.gestionCodigo().trim() : "2-2026");
        entity.setTipoAccion(tipoAccion);
        entity.setSeveridad(severidad);
        entity.setMotivoResumen(request.motivoResumen().trim());
        entity.setDetalle(request.detalle().trim());
        entity.setEscaladoDirAcademica(esEscalamiento);
        entity.setEstado(esEscalamiento ? "ESCALADO" : "PENDIENTE");
        entity.setFechaCompromiso(request.fechaCompromiso());
        entity.setRegistradoPorUsername(actor.username());
        entity.setRegistradoPorNombre(actor.nombreCompleto());
        entity.setRegistradoPorRol(actor.rol());

        return mapToDto(this.accionRepository.save(entity));
    }

    @Transactional(readOnly = true)
    public List<SeguimientoAccionCarreraDto> listarPorCarrera(
            String carreraCodigo, String materiaCodigo, String gestionCodigo) {
        String cleanGestion = hasText(gestionCodigo) ? gestionCodigo.trim() : "2-2026";
        List<String> codigos = resolveCarreraCodes(carreraCodigo);

        List<SeguimientoAccionCarrera> rows = codigos.size() > 1
                ? this.accionRepository.findByCarreraCodigoInAndGestionCodigoOrderByCreadoEnDesc(codigos, cleanGestion)
                : this.accionRepository.findByCarreraCodigoAndGestionCodigoOrderByCreadoEnDesc(
                        codigos.isEmpty() ? "CARSIS" : codigos.get(0), cleanGestion);

        if (hasText(materiaCodigo)) {
            String targetMateria = materiaCodigo.trim().toUpperCase();
            rows = rows.stream()
                    .filter(r -> targetMateria.equalsIgnoreCase(r.getMateriaCodigo()))
                    .toList();
        }
        return rows.stream().map(this::mapToDto).toList();
    }

    @Transactional
    public SeguimientoAccionCarreraDto actualizarEstado(
            Long id, String nuevoEstado, String respuestaSeguimiento, Boolean escalarDirAcademica) {
        SeguimientoAccionCarrera entity = this.accionRepository.findById(id)
                .orElseThrow(() -> new ScuException(
                        "ACCION_CARRERA_NOT_FOUND",
                        "No se encontró la acción de seguimiento de carrera #" + id,
                        HttpStatus.NOT_FOUND));

        String cleanEstado = normalizeEstado(nuevoEstado, entity.getEstado());
        if (Boolean.TRUE.equals(escalarDirAcademica) || "ESCALADO".equals(cleanEstado)) {
            entity.setEscaladoDirAcademica(Boolean.TRUE);
            entity.setSeveridad("REINCIDENCIA_GRAVE");
            cleanEstado = "ESCALADO";
        }
        entity.setEstado(cleanEstado);

        if (hasText(respuestaSeguimiento)) {
            ActorInfo actor = resolveCurrentActor();
            String existing = hasText(entity.getRespuestaSeguimiento()) ? entity.getRespuestaSeguimiento() + "\n" : "";
            entity.setRespuestaSeguimiento(existing + "[" + actor.nombreCompleto() + "]: " + respuestaSeguimiento.trim());
        }

        return mapToDto(this.accionRepository.save(entity));
    }

    public static List<String> resolveCarreraCodes(String carreraCodigo) {
        if (!hasText(carreraCodigo)) {
            return List.of("CARSIS", "SIS");
        }
        String upper = carreraCodigo.trim().toUpperCase();
        Set<String> codes = new LinkedHashSet<>();
        codes.add(upper);
        Map<String, String> aliases = Map.of(
                "CARSIS", "SIS",
                "SIS", "CARSIS",
                "CARTEL", "TEL",
                "TEL", "CARTEL"
        );
        if (aliases.containsKey(upper)) {
            codes.add(aliases.get(upper));
        }
        return new ArrayList<>(codes);
    }

    private String normalizeEstado(String rawEstado, String fallback) {
        if (!hasText(rawEstado)) {
            return fallback;
        }
        String upper = rawEstado.trim().toUpperCase();
        if (!VALID_ESTADOS.contains(upper)) {
            throw new ScuException(
                    "INVALID_ESTADO",
                    "Estado no válido. Valores permitidos: PENDIENTE, EN_SEGUIMIENTO, CUMPLIDO, ESCALADO",
                    HttpStatus.BAD_REQUEST);
        }
        return upper;
    }

    private ActorInfo resolveCurrentActor() {
        String username = null;
        String rol = null;
        Long sedeId = null;

        TenantInfo info = TenantContext.getTenantInfo();
        if (info != null) {
            if (hasText(info.getUsername())) {
                username = info.getUsername().trim();
            }
            if (info.getRol() != null) {
                rol = info.getRol().name();
            }
            sedeId = info.getSedeId();
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!hasText(username) && auth != null && hasText(auth.getName())) {
            username = auth.getName().trim();
        }
        if (!hasText(rol) && auth != null && auth.getAuthorities() != null && !auth.getAuthorities().isEmpty()) {
            rol = auth.getAuthorities().iterator().next().getAuthority();
        }
        if (!hasText(username)) {
            username = "director.carrera";
        }
        if (!hasText(rol)) {
            rol = "ROLE_DIR_CARRERA";
        }

        String nombreCompleto = username;
        if (this.usuarioRepository != null) {
            Usuario u = this.usuarioRepository.findByUsername(username).orElse(null);
            if (u != null) {
                if (sedeId == null && u.getSede() != null) {
                    sedeId = u.getSede().getId();
                }
                String full = ((u.getNombres() != null ? u.getNombres() : "") + " "
                        + (u.getApellidos() != null ? u.getApellidos() : "")).trim();
                if (!full.isEmpty()) {
                    nombreCompleto = full;
                }
            }
        }
        return new ActorInfo(username, nombreCompleto, rol, sedeId);
    }

    private SeguimientoAccionCarreraDto mapToDto(SeguimientoAccionCarrera entity) {
        return new SeguimientoAccionCarreraDto(
                entity.getId(),
                entity.getCarreraCodigo(),
                entity.getMateriaCodigo(),
                entity.getMateriaNombre(),
                entity.getDocenteCi(),
                entity.getDocenteNombre(),
                entity.getSedeId(),
                entity.getGestionCodigo(),
                entity.getTipoAccion(),
                entity.getSeveridad(),
                entity.getMotivoResumen(),
                entity.getDetalle(),
                entity.getEstado(),
                Boolean.TRUE.equals(entity.getEscaladoDirAcademica()),
                entity.getFechaCompromiso(),
                entity.getRespuestaSeguimiento(),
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

    private record ActorInfo(String username, String nombreCompleto, String rol, Long sedeId) {}
}
