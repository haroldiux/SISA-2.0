package bo.edu.unitepc.sisa.domain.repository;

import bo.edu.unitepc.sisa.domain.model.AuditoriaInSituSea;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AuditoriaInSituSeaRepository extends JpaRepository<AuditoriaInSituSea, Long> {

    List<AuditoriaInSituSea> findAllByOrderByFechaHoraAuditoriaDesc();

    List<AuditoriaInSituSea> findBySedeIdOrderByFechaHoraAuditoriaDesc(Long sedeId);

    List<AuditoriaInSituSea> findByMateriaCodigoOrderByFechaHoraAuditoriaDesc(String materiaCodigo);
}
