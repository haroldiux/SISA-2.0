package bo.edu.unitepc.sisa.domain.repository;

import bo.edu.unitepc.sisa.domain.model.SeguimientoAccionCarrera;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface SeguimientoAccionCarreraRepository extends JpaRepository<SeguimientoAccionCarrera, Long> {

    List<SeguimientoAccionCarrera> findByCarreraCodigoAndGestionCodigoOrderByCreadoEnDesc(
            String carreraCodigo, String gestionCodigo);

    List<SeguimientoAccionCarrera> findByCarreraCodigoInAndGestionCodigoOrderByCreadoEnDesc(
            List<String> carreraCodigos, String gestionCodigo);

    List<SeguimientoAccionCarrera> findByMateriaCodigoAndGestionCodigoOrderByCreadoEnDesc(
            String materiaCodigo, String gestionCodigo);

    List<SeguimientoAccionCarrera> findByEscaladoDirAcademicaTrueOrderByCreadoEnDesc();

    List<SeguimientoAccionCarrera> findByEscaladoDirAcademicaTrueAndSedeIdOrderByCreadoEnDesc(Long sedeId);
}
