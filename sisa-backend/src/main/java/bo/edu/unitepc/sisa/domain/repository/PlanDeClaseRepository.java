package bo.edu.unitepc.sisa.domain.repository;

import bo.edu.unitepc.sisa.domain.model.PlanDeClase;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA repository for PlanDeClase entity.
 *
 * @author GentleAI SISA Architecture Team
 */
@Repository
public interface PlanDeClaseRepository
        extends JpaRepository<PlanDeClase, Long>, JpaSpecificationExecutor<PlanDeClase> {

    Optional<PlanDeClase> findBySesionId(Long sesionId);

    @Modifying
    @Query(value = "DELETE FROM planes_clase WHERE sesion_id IN (:sesionIds)", nativeQuery = true)
    int deleteBySesionIdIn(@Param("sesionIds") Collection<Long> sesionIds);

    @Query(value = """
        SELECT COUNT(pc.id)
        FROM planes_clase pc
        JOIN sesiones_matriz7 sm ON pc.sesion_id = sm.id
        JOIN pacs p ON sm.pac_id = p.id
        LEFT JOIN asignaciones_docentes ad ON p.asignacion_id = ad.id
        LEFT JOIN asignaturas a ON ad.asignatura_id = a.id
        WHERE UPPER(COALESCE(p.materia_codigo, a.codigo)) = UPPER(:materiaCodigo)
        """, nativeQuery = true)
    long countPlanesByMateriaCodigo(@Param("materiaCodigo") String materiaCodigo);

    @Query(value = """
        SELECT UPPER(COALESCE(p.materia_codigo, a.codigo)) AS materia_codigo, COUNT(pc.id) AS total_planes
        FROM planes_clase pc
        JOIN sesiones_matriz7 sm ON pc.sesion_id = sm.id
        JOIN pacs p ON sm.pac_id = p.id
        LEFT JOIN asignaciones_docentes ad ON p.asignacion_id = ad.id
        LEFT JOIN asignaturas a ON ad.asignatura_id = a.id
        WHERE UPPER(COALESCE(p.materia_codigo, a.codigo)) IN (:codigos)
        GROUP BY UPPER(COALESCE(p.materia_codigo, a.codigo))
        """, nativeQuery = true)
    List<Object[]> countPlanesGroupedByCodigos(@Param("codigos") Collection<String> codigos);
}
