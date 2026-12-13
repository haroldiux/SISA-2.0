package bo.edu.unitepc.sisa.service.command;

import bo.edu.unitepc.sisa.api.request.ScuPacRequest;
import bo.edu.unitepc.sisa.api.request.ScuSesionMatriz7Dto;
import bo.edu.unitepc.sisa.api.response.ScuPacResponse;
import bo.edu.unitepc.sisa.domain.enums.EstadoPlanificacion;
import bo.edu.unitepc.sisa.domain.enums.HitoEvaluativo;
import bo.edu.unitepc.sisa.domain.enums.InstrumentoEvaluacion;
import bo.edu.unitepc.sisa.domain.enums.TipoSesion;
import bo.edu.unitepc.sisa.domain.model.AsignacionDocente;
import bo.edu.unitepc.sisa.domain.model.Pac;
import bo.edu.unitepc.sisa.domain.model.SesionMatriz7;
import bo.edu.unitepc.sisa.domain.repository.AsignacionDocenteRepository;
import bo.edu.unitepc.sisa.domain.repository.PacRepository;
import bo.edu.unitepc.sisa.exception.ScuException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Command for saving PAC planning and validating 20-week Matriz 7 structure.
 *
 * @author GentleAI SISA Architecture Team
 */
@Service
public class ScuSavePacCmd {

    private final PacRepository pacRepository;
    private final AsignacionDocenteRepository asignacionRepository;

    public ScuSavePacCmd(
            PacRepository pacRepository,
            AsignacionDocenteRepository asignacionRepository) {
        this.pacRepository = pacRepository;
        this.asignacionRepository = asignacionRepository;
    }

    @Transactional
    public ScuPacResponse execute(ScuPacRequest request) {
        String normalizedPacType = normalizePacType(request.getPacType());

        AsignacionDocente asignacion = null;
        if (request.getAsignacionId() != null) {
            Optional<AsignacionDocente> asigOpt = this.asignacionRepository.findById(request.getAsignacionId());
            if (asigOpt.isPresent()) {
                asignacion = asigOpt.get();
            } else if (!hasText(request.getCodigoAsignatura())) {
                throw new ScuException("ASIGNACION_NOT_FOUND", "Asignación no encontrada", HttpStatus.NOT_FOUND);
            }
        } else if (!hasText(request.getCodigoAsignatura())) {
            throw new ScuException("ASIGNACION_NOT_FOUND", "Asignación o código de asignatura requerido", HttpStatus.NOT_FOUND);
        }

        String matCode = safeMaxLen(hasText(request.getCodigoAsignatura())
                ? request.getCodigoAsignatura().trim().toUpperCase()
                : (asignacion != null && asignacion.getAsignatura() != null ? asignacion.getAsignatura().getCodigo().toUpperCase() : null), 30);
        if (asignacion != null && hasText(matCode) && asignacion.getAsignatura() != null
                && hasText(asignacion.getAsignatura().getCodigo())
                && !matCode.equalsIgnoreCase(asignacion.getAsignatura().getCodigo().trim())) {
            asignacion = null;
        }
        String docCi = safeMaxLen(hasText(request.getDocenteCi())
                ? request.getDocenteCi().trim()
                : (asignacion != null && asignacion.getDocente() != null ? asignacion.getDocente().getCi() : null), 30);
        String carCode = safeMaxLen(hasText(request.getCarrera())
                ? request.getCarrera().trim().toUpperCase()
                : (asignacion != null && asignacion.getCarrera() != null ? asignacion.getCarrera().getCodigo().toUpperCase() : null), 30);

        Optional<Pac> existingOpt = Optional.empty();
        if (asignacion != null) {
            existingOpt = this.pacRepository.findFirstByAsignacionIdAndPacTypeIgnoreCase(asignacion.getId(), normalizedPacType);
            if (existingOpt.isEmpty() && "TEORICO".equals(normalizedPacType)) {
                existingOpt = this.pacRepository.findByAsignacionId(asignacion.getId())
                        .filter(p -> !"PRACTICO".equalsIgnoreCase(p.getPacType()));
            }
        }
        if (existingOpt.isEmpty() && hasText(matCode) && hasText(docCi)) {
            existingOpt = this.pacRepository.findFirstByMateriaCodigoIgnoreCaseAndDocenteCiIgnoreCaseAndPacTypeIgnoreCaseOrderByActualizadoEnDesc(
                    matCode, docCi, normalizedPacType);
        }
        if (existingOpt.isEmpty() && hasText(matCode)) {
            existingOpt = this.pacRepository.findFirstByMateriaCodigoIgnoreCaseAndPacTypeIgnoreCaseOrderByActualizadoEnDesc(
                    matCode, normalizedPacType);
        }

        Pac pac = existingOpt.orElse(new Pac());
        pac.setAsignacion(asignacion);
        pac.setPacType(normalizedPacType);
        if (hasText(matCode)) pac.setMateriaCodigo(matCode);
        if (hasText(docCi)) pac.setDocenteCi(docCi);
        if (hasText(carCode)) pac.setCarreraCodigo(carCode);
        if (pac.getEstado() == null || EstadoPlanificacion.OBSERVADO.equals(pac.getEstado())) {
            pac.setEstado(EstadoPlanificacion.BORRADOR);
        }
        if (pac.getSeccionesIdentificacion() == null) pac.setSeccionesIdentificacion(new HashMap<>());
        if (request.getSeccionesIdentificacion() != null) {
            pac.setSeccionesIdentificacion(request.getSeccionesIdentificacion());
        }
        pac.setEstrategiasMetodologicas(request.getEstrategiasMetodologicas() != null ? request.getEstrategiasMetodologicas() : new ArrayList<>());
        pac.setRecursosDidacticos(request.getRecursosDidacticos() != null ? request.getRecursosDidacticos() : new ArrayList<>());
        pac.setNormasCurso(request.getNormasCurso() != null ? request.getNormasCurso() : new ArrayList<>());
        pac.setActualizadoEn(OffsetDateTime.now());

        TipoSesion defaultTipoSesion = "PRACTICO".equals(normalizedPacType) ? TipoSesion.PRACTICA : TipoSesion.TEORICA;

        // Update Sesiones Matriz 7 in-place by nroSesion to preserve FKs and avoid uq_pac_nro_sesion flush-order violations
        Map<Integer, SesionMatriz7> existingByNro = new HashMap<>();
        for (SesionMatriz7 existingSes : pac.getSesiones()) {
            if (existingSes.getNroSesion() != null) {
                existingByNro.putIfAbsent(existingSes.getNroSesion(), existingSes);
            }
        }

        Set<Integer> incomingNros = new HashSet<>();
        int fallbackNro = 1;
        if (request.getMatriz7() != null) {
            for (ScuSesionMatriz7Dto sDto : request.getMatriz7()) {
                int nro = (sDto.getNroSesion() != null && sDto.getNroSesion() > 0) ? sDto.getNroSesion() : fallbackNro;
                while (incomingNros.contains(nro)) {
                    nro++;
                }
                incomingNros.add(nro);
                fallbackNro = Math.max(fallbackNro + 1, nro + 1);

                SesionMatriz7 s = existingByNro.get(nro);
                boolean isNew = (s == null);
                if (isNew) {
                    s = new SesionMatriz7();
                    s.setNroSesion(nro);
                }
                s.setSemana(sDto.getSemana() != null ? sDto.getSemana() : 1);
                s.setFechaProgramada(sDto.getFechaProgramada() != null ? sDto.getFechaProgramada() : LocalDate.now());
                s.setTipoSesion(sDto.getTipoSesion() != null ? sDto.getTipoSesion() : defaultTipoSesion);
                s.setUnidadTematica(sDto.getUnidadTematica() != null ? sDto.getUnidadTematica() : "");
                s.setContenidoEspecifico(sDto.getContenidoEspecifico() != null ? sDto.getContenidoEspecifico() : "");
                s.setSaberConceptual(sDto.getSaberConceptual() != null ? sDto.getSaberConceptual() : "");
                s.setSaberProcedimental(sDto.getSaberProcedimental() != null ? sDto.getSaberProcedimental() : "");
                s.setSaberActitudinal(sDto.getSaberActitudinal() != null ? sDto.getSaberActitudinal() : "");
                s.setCriterioDesempeno(sDto.getCriterioDesempeno() != null ? sDto.getCriterioDesempeno() : "");
                String resultadoVal = hasText(sDto.getResultadoAprendizaje()) ? sDto.getResultadoAprendizaje()
                        : (sDto.getEvidenciaAprendizaje() != null ? sDto.getEvidenciaAprendizaje() : "");
                s.setEvidenciaAprendizaje(resultadoVal);
                s.setInstrumentoEvaluacion(sDto.getInstrumentoEvaluacion() != null ? sDto.getInstrumentoEvaluacion() : InstrumentoEvaluacion.RUBRICA);
                s.setHitoEvaluativo(sDto.getHitoEvaluativo() != null ? sDto.getHitoEvaluativo() : HitoEvaluativo.REGULAR);
                if (isNew) {
                    pac.addSesion(s);
                }
            }
        }
        pac.getSesiones().removeIf(existingSes ->
                existingSes.getNroSesion() == null || !incomingNros.contains(existingSes.getNroSesion()));

        Pac saved = this.pacRepository.save(pac);
        return this._mapToResponse(saved);
    }

    private static String normalizePacType(String raw) {
        if (raw == null || raw.isBlank()) return "TEORICO";
        String u = raw.trim().toUpperCase();
        if (u.contains("PRAC")) return "PRACTICO";
        return "TEORICO";
    }

    private static String safeMaxLen(String s, int max) {
        if (s == null) return null;
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

    private static boolean hasText(String s) {
        return s != null && !s.trim().isEmpty();
    }

    private ScuPacResponse _mapToResponse(Pac p) {
        List<ScuSesionMatriz7Dto> sDtos = p.getSesiones().stream()
                .map(s -> ScuSesionMatriz7Dto.builder()
                        .id(s.getId())
                        .semana(s.getSemana())
                        .nroSesion(s.getNroSesion())
                        .fechaProgramada(s.getFechaProgramada())
                        .tipoSesion(s.getTipoSesion())
                        .unidadTematica(s.getUnidadTematica())
                        .contenidoEspecifico(s.getContenidoEspecifico())
                        .saberConceptual(s.getSaberConceptual())
                        .saberProcedimental(s.getSaberProcedimental())
                        .saberActitudinal(s.getSaberActitudinal())
                        .criterioDesempeno(s.getCriterioDesempeno())
                        .resultadoAprendizaje(s.getEvidenciaAprendizaje())
                        .evidenciaAprendizaje(s.getEvidenciaAprendizaje())
                        .instrumentoEvaluacion(s.getInstrumentoEvaluacion())
                        .hitoEvaluativo(s.getHitoEvaluativo())
                        .build())
                .collect(Collectors.toList());

        return ScuPacResponse.builder()
                .id(p.getId())
                .asignacionId(p.getAsignacion() != null ? p.getAsignacion().getId() : null)
                .estado(p.getEstado())
                .seccionesIdentificacion(p.getSeccionesIdentificacion())
                .estrategiasMetodologicas(p.getEstrategiasMetodologicas())
                .recursosDidacticos(p.getRecursosDidacticos())
                .normasCurso(p.getNormasCurso())
                .observacionesRevision(p.getObservacionesRevision())
                .revisadoPorId(p.getRevisadoPor() != null ? p.getRevisadoPor().getId() : null)
                .revisadoPorNombre(p.getRevisadoPor() != null ? p.getRevisadoPor().getNombreCompleto() : null)
                .revisadoEn(p.getRevisadoEn())
                .matriz7(sDtos)
                .creadoEn(p.getCreadoEn())
                .actualizadoEn(p.getActualizadoEn())
                .build();
    }
}
