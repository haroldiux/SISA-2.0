package bo.edu.unitepc.sisa.service.command;

import bo.edu.unitepc.sisa.api.dto.ResumenMateriaSeguimientoResponse;
import bo.edu.unitepc.sisa.api.dto.ResumenMateriaSeguimientoResponse.MomentosStatsDto;
import bo.edu.unitepc.sisa.api.dto.ResumenMateriaSeguimientoResponse.RecursoHistogramaDto;
import bo.edu.unitepc.sisa.api.dto.ResumenMateriaSeguimientoResponse.SesionSeguimientoItemDto;
import bo.edu.unitepc.sisa.domain.model.Asignatura;
import bo.edu.unitepc.sisa.domain.model.SeaCarrera;
import bo.edu.unitepc.sisa.domain.model.SeaGrupo;
import bo.edu.unitepc.sisa.domain.model.SeaMateria;
import bo.edu.unitepc.sisa.domain.model.SeguimientoClase;
import bo.edu.unitepc.sisa.domain.model.Usuario;
import bo.edu.unitepc.sisa.domain.repository.AsignaturaRepository;
import bo.edu.unitepc.sisa.domain.repository.SeaCarreraRepository;
import bo.edu.unitepc.sisa.domain.repository.SeaGrupoRepository;
import bo.edu.unitepc.sisa.domain.repository.SeaMateriaRepository;
import bo.edu.unitepc.sisa.domain.repository.SeguimientoClaseRepository;
import bo.edu.unitepc.sisa.domain.repository.UsuarioRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Command for retrieving detailed pedagogical audit and session history of a course.
 *
 * @author GentleAI SISA Architecture Team
 */
@Service
public class ScuGetMateriaAuditoriaCmd {

    private final SeguimientoClaseRepository seguimientoRepository;
    private final AsignaturaRepository asignaturaRepository;
    private final UsuarioRepository usuarioRepository;

    @Autowired(required = false)
    private SeaGrupoRepository seaGrupoRepository;

    @Autowired(required = false)
    private SeaMateriaRepository seaMateriaRepository;

    @Autowired(required = false)
    private SeaCarreraRepository seaCarreraRepository;

    public ScuGetMateriaAuditoriaCmd(
            SeguimientoClaseRepository seguimientoRepository,
            AsignaturaRepository asignaturaRepository,
            UsuarioRepository usuarioRepository) {
        this.seguimientoRepository = seguimientoRepository;
        this.asignaturaRepository = asignaturaRepository;
        this.usuarioRepository = usuarioRepository;
    }

    @Transactional(readOnly = true)
    public ResumenMateriaSeguimientoResponse execute(String materiaCodigo, String gestionCodigo) {
        String cleanMateria = materiaCodigo != null ? materiaCodigo.trim() : "";

        // 1. Obtener historial cronologico de seguimientos
        List<SeguimientoClase> seguimientos = this.seguimientoRepository
                .findByMateriaCodigoOrderByFechaEjecucionAsc(cleanMateria);

        int totalSesionesRegistradas = seguimientos.size();

        // 2. Identificar datos de materia y carrera
        Optional<Asignatura> asigOpt = this.asignaturaRepository.findByCodigo(cleanMateria);
        String materiaNombre = asigOpt.map(Asignatura::getNombre).orElse(null);
        List<SeaMateria> seaMatches = (this.seaMateriaRepository != null && !cleanMateria.isBlank())
                ? this.seaMateriaRepository.findByCodigoIgnoreCase(cleanMateria)
                : List.of();
        if (materiaNombre == null && !seaMatches.isEmpty()) {
            materiaNombre = seaMatches.stream()
                    .map(SeaMateria::getNombre)
                    .filter(n -> n != null && !n.isBlank())
                    .findFirst()
                    .orElse(cleanMateria);
        }
        if (materiaNombre == null) {
            materiaNombre = cleanMateria;
        }
        String carreraCodigo = seguimientos.isEmpty()
                ? ""
                : seguimientos.get(0).getCarreraCodigo();
        if ((carreraCodigo == null || carreraCodigo.isBlank()) && !seaMatches.isEmpty() && this.seaCarreraRepository != null) {
            carreraCodigo = seaMatches.stream()
                    .map(SeaMateria::getCarreraId)
                    .filter(id -> id != null && !id.isBlank())
                    .map(id -> this.seaCarreraRepository.findById(id).map(SeaCarrera::getCodigo).orElse(""))
                    .filter(c -> c != null && !c.isBlank())
                    .findFirst()
                    .orElse("");
        }
        if (carreraCodigo == null || carreraCodigo.isBlank()) {
            carreraCodigo = asigOpt.map(a -> a.getCarrera() != null ? a.getCarrera().getCodigo() : "").orElse("");
        }

        // 3. Identificar docente titular (desde seguimiento o grupos SEA)
        String docenteCi = seguimientos.isEmpty() ? "" : seguimientos.get(0).getDocenteCi();
        if ((docenteCi == null || docenteCi.isBlank()) && !seaMatches.isEmpty() && this.seaGrupoRepository != null) {
            docenteCi = seaMatches.stream()
                    .flatMap(sm -> this.seaGrupoRepository.findByMateriaId(sm.getId()).stream())
                    .map(SeaGrupo::getDocenteCi)
                    .filter(ci -> ci != null && !ci.isBlank())
                    .findFirst()
                    .orElse("");
        }
        String docenteNombre = resolveDocenteNombre(docenteCi);

        // 4. Calcular metricas longitudinales de momentos pedagogicos (3 legacy + 5 oficiales)
        long countInicio = seguimientos.stream()
                .filter(s -> Boolean.TRUE.equals(s.getMomentoInicioCumplido()))
                .count();
        long countDesarrollo = seguimientos.stream()
                .filter(s -> Boolean.TRUE.equals(s.getMomentoDesarrolloCumplido()))
                .count();
        long countCierre = seguimientos.stream()
                .filter(s -> Boolean.TRUE.equals(s.getMomentoCierreCumplido()))
                .count();

        long countIntro = seguimientos.stream()
                .filter(s -> Boolean.TRUE.equals(s.getSecuenciaIntroduccion()))
                .count();
        long countRes = seguimientos.stream()
                .filter(s -> Boolean.TRUE.equals(s.getSecuenciaResultados()))
                .count();
        long countCont = seguimientos.stream()
                .filter(s -> Boolean.TRUE.equals(s.getSecuenciaContenidos()))
                .count();
        long countCuer = seguimientos.stream()
                .filter(s -> Boolean.TRUE.equals(s.getSecuenciaCuerpo()))
                .count();
        long countCier = seguimientos.stream()
                .filter(s -> Boolean.TRUE.equals(s.getSecuenciaCierre()))
                .count();
        long countSaberes = seguimientos.stream()
                .filter(s -> !Boolean.FALSE.equals(s.getSaberesCumplidos()))
                .count();
        long countInstrumentos = seguimientos.stream()
                .filter(s -> !Boolean.FALSE.equals(s.getInstrumentosCumplidos()))
                .count();

        BigDecimal inicioPct = calcPct(countInicio, totalSesionesRegistradas);
        BigDecimal desarrolloPct = calcPct(countDesarrollo, totalSesionesRegistradas);
        BigDecimal cierrePct = calcPct(countCierre, totalSesionesRegistradas);

        BigDecimal introPct = calcPct(countIntro, totalSesionesRegistradas);
        BigDecimal resPct = calcPct(countRes, totalSesionesRegistradas);
        BigDecimal contPct = calcPct(countCont, totalSesionesRegistradas);
        BigDecimal cuerPct = calcPct(countCuer, totalSesionesRegistradas);
        BigDecimal cierPct = calcPct(countCier, totalSesionesRegistradas);
        BigDecimal saberesPct = calcPct(countSaberes, totalSesionesRegistradas);
        BigDecimal instrumentosPct = calcPct(countInstrumentos, totalSesionesRegistradas);

        MomentosStatsDto momentos = new MomentosStatsDto(
                inicioPct,
                desarrolloPct,
                cierrePct,
                introPct,
                resPct,
                contPct,
                cuerPct,
                cierPct,
                saberesPct,
                instrumentosPct
        );

        // 5. Calcular puntaje real acumulado
        BigDecimal puntajeTotal = seguimientos.stream()
                .map(s -> s.getCumplimientoScore() != null ? s.getCumplimientoScore() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);

        // 6. Consultar histograma de recursos didacticos
        List<RecursoHistogramaDto> histograma = this.seguimientoRepository
                .getRecursosHistogramaByMateria(cleanMateria)
                .stream()
                .map(r -> new RecursoHistogramaDto(r.getRecurso(), r.getUsos()))
                .collect(Collectors.toList());

        // 7. Mapear sesiones cronologicas
        List<SesionSeguimientoItemDto> sesionesItems = seguimientos.stream()
                .map(s -> new SesionSeguimientoItemDto(
                        s.getId(),
                        s.getSesionMatriz7() != null ? s.getSesionMatriz7().getNroSesion() : null,
                        s.getSesionMatriz7() != null ? s.getSesionMatriz7().getSemana() : null,
                        s.getFechaEjecucion(),
                        s.getTipoClase(),
                        s.getComision(),
                        s.getTemaOficial(),
                        s.getTemaEjecutado(),
                        s.getMomentoInicioCumplido(),
                        s.getMomentoDesarrolloCumplido(),
                        s.getMomentoCierreCumplido(),
                        s.getEstadoCumplimiento(),
                        s.getCumplimientoScore(),
                        s.getObservacionesDocente(),
                        s.getSecuenciaIntroduccion(),
                        s.getSecuenciaResultados(),
                        s.getSecuenciaContenidos(),
                        s.getSecuenciaCuerpo(),
                        s.getSecuenciaCierre(),
                        s.getSaberesCumplidos() != null ? s.getSaberesCumplidos() : Boolean.TRUE,
                        s.getInstrumentosCumplidos() != null ? s.getInstrumentosCumplidos() : Boolean.TRUE,
                        s.getMotivoDificultad(),
                        Boolean.TRUE.equals(s.getInteraccionSocial()),
                        Boolean.TRUE.equals(s.getInternacionalizacion()),
                        Boolean.TRUE.equals(s.getInvestigacion()),
                        Boolean.TRUE.equals(s.getTemaFinalizado()),
                        s.getUnidadFinalizada(),
                        s.getPreguntasTexto(),
                        s.getPreguntasArchivoNombre(),
                        s.getPreguntasArchivoTipo(),
                        s.getPreguntasArchivoTamano(),
                        s.getPreguntasSubidasEn(),
                        s.tienePreguntasRegistradas()
                ))
                .collect(Collectors.toList());

        return new ResumenMateriaSeguimientoResponse(
                cleanMateria,
                materiaNombre,
                carreraCodigo,
                docenteCi,
                docenteNombre,
                totalSesionesRegistradas,
                puntajeTotal,
                momentos,
                histograma,
                sesionesItems
        );
    }

    private BigDecimal calcPct(long count, int total) {
        if (total <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return BigDecimal.valueOf(count * 100.0 / total).setScale(2, RoundingMode.HALF_UP);
    }

    private String resolveDocenteNombre(String docenteCi) {
        if (docenteCi == null || docenteCi.isBlank()) {
            return "Docente sin asignar";
        }
        String cleanCi = docenteCi.trim();
        Optional<Usuario> usuarioOpt = this.usuarioRepository.findByCi(cleanCi)
                .or(() -> this.usuarioRepository.findByUsername(cleanCi));
        if (usuarioOpt.isPresent()) {
            Usuario u = usuarioOpt.get();
            String full = ((u.getNombres() != null ? u.getNombres() : "") + " "
                    + (u.getApellidos() != null ? u.getApellidos() : "")).trim();
            if (!full.isEmpty()) {
                return full;
            }
        }
        if (this.seaGrupoRepository != null) {
            Optional<String> seaName = this.seaGrupoRepository.findByDocenteCiFlexible(cleanCi).stream()
                    .map(SeaGrupo::getDocenteNombre)
                    .filter(n -> n != null && !n.isBlank())
                    .findFirst();
            if (seaName.isPresent()) {
                return seaName.get();
            }
        }
        return "Docente (CI: " + cleanCi + ")";
    }
}
