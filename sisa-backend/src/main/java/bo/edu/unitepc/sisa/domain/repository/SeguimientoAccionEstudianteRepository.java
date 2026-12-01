package bo.edu.unitepc.sisa.domain.repository;

import bo.edu.unitepc.sisa.domain.model.SeguimientoAccionEstudiante;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface SeguimientoAccionEstudianteRepository extends JpaRepository<SeguimientoAccionEstudiante, Long> {

    List<SeguimientoAccionEstudiante> findByMateriaCodigoAndGestionCodigoOrderByCreadoEnDesc(
            String materiaCodigo, String gestionCodigo);

    List<SeguimientoAccionEstudiante> findByMateriaCodigoAndGestionCodigoAndEstudianteCodigoOrderByCreadoEnDesc(
            String materiaCodigo, String gestionCodigo, String estudianteCodigo);

    List<SeguimientoAccionEstudiante> findByCarreraCodigoAndGestionCodigoOrderByCreadoEnDesc(
            String carreraCodigo, String gestionCodigo);

    List<SeguimientoAccionEstudiante> findByCarreraCodigoInAndGestionCodigoOrderByCreadoEnDesc(
            List<String> carreraCodigos, String gestionCodigo);
}
