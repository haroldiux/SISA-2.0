package bo.edu.unitepc.sisa.domain.repository;

import bo.edu.unitepc.sisa.domain.model.SeguimientoPreguntaArchivo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface SeguimientoPreguntaArchivoRepository extends JpaRepository<SeguimientoPreguntaArchivo, Long> {

    Optional<SeguimientoPreguntaArchivo> findBySeguimientoId(Long seguimientoId);

    void deleteBySeguimientoId(Long seguimientoId);
}
