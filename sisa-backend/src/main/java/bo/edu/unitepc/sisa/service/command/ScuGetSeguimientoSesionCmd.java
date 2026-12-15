package bo.edu.unitepc.sisa.service.command;

import bo.edu.unitepc.sisa.api.dto.SeguimientoClaseDto;
import bo.edu.unitepc.sisa.domain.enums.TipoSesion;
import bo.edu.unitepc.sisa.domain.repository.SeguimientoClaseRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Command for querying class didactic tracking associated with a specific Matriz 7 session or session context.
 *
 * @author GentleAI SISA Architecture Team
 */
@Service
public class ScuGetSeguimientoSesionCmd {

    private final SeguimientoClaseRepository seguimientoRepository;

    public ScuGetSeguimientoSesionCmd(SeguimientoClaseRepository seguimientoRepository) {
        this.seguimientoRepository = seguimientoRepository;
    }

    @Transactional(readOnly = true)
    public Optional<SeguimientoClaseDto> execute(Long sesionMatriz7Id) {
        if (sesionMatriz7Id == null) {
            return Optional.empty();
        }
        return this.seguimientoRepository.findBySesionMatriz7Id(sesionMatriz7Id)
                .map(s -> ScuSaveSeguimientoClaseCmd.mapToDto(s, null));
    }

    @Transactional(readOnly = true)
    public Optional<SeguimientoClaseDto> executeByContext(
            Long sesionMatriz7Id,
            String materiaCodigo,
            LocalDate fechaEjecucion,
            TipoSesion tipoClase,
            String comision) {
        if (sesionMatriz7Id != null) {
            Optional<SeguimientoClaseDto> byMatriz = execute(sesionMatriz7Id);
            if (byMatriz.isPresent()) {
                return byMatriz;
            }
        }
        if (materiaCodigo == null || materiaCodigo.isBlank() || fechaEjecucion == null || tipoClase == null || comision == null || comision.isBlank()) {
            return Optional.empty();
        }
        return this.seguimientoRepository
                .findByMateriaCodigoAndFechaEjecucionAndTipoClaseAndComision(
                        materiaCodigo.trim(),
                        fechaEjecucion,
                        tipoClase,
                        comision.trim()
                )
                .map(s -> ScuSaveSeguimientoClaseCmd.mapToDto(s, null));
    }

    @Transactional(readOnly = true)
    public List<SeguimientoClaseDto> listReposicionesByMateria(String materiaCodigo) {
        if (materiaCodigo == null || materiaCodigo.isBlank()) {
            return List.of();
        }
        return this.seguimientoRepository
                .findByMateriaCodigoAndEsReposicionTrueOrderByFechaEjecucionAsc(materiaCodigo.trim())
                .stream()
                .map(s -> ScuSaveSeguimientoClaseCmd.mapToDto(s, null))
                .toList();
    }
}
