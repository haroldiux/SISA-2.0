package bo.edu.unitepc.sisa.domain.repository;

import bo.edu.unitepc.sisa.domain.enums.EstadoPlanificacion;
import bo.edu.unitepc.sisa.domain.model.Pac;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA repository for PAC entity with Sede/Carrera multi-tenant queries.
 *
 * @author GentleAI SISA Architecture Team
 */
@Repository
public interface PacRepository extends JpaRepository<Pac, Long>, JpaSpecificationExecutor<Pac> {

    @Query(value = "SELECT * FROM pacs WHERE asignacion_id = :asignacionId " +
            "ORDER BY CASE WHEN UPPER(COALESCE(pac_type, 'TEORICO')) IN ('TEORICO', 'REGULAR', 'GRAL') THEN 0 ELSE 1 END, id ASC LIMIT 1",
            nativeQuery = true)
    Optional<Pac> findByAsignacionId(@Param("asignacionId") Long asignacionId);

    Optional<Pac> findFirstByAsignacionIdAndPacTypeIgnoreCase(Long asignacionId, String pacType);

    List<Pac> findByEstado(EstadoPlanificacion estado);

    @Query("SELECT p FROM Pac p WHERE p.asignacion.docente.id = :docenteId AND p.asignacion.gestion.id = :gestionId")
    List<Pac> findByDocenteAndGestion(@Param("docenteId") Long docenteId, @Param("gestionId") Long gestionId);

    @Query("SELECT p FROM Pac p WHERE p.asignacion.carrera.id = :carreraId AND p.asignacion.gestion.id = :gestionId")
    List<Pac> findByCarreraAndGestion(@Param("carreraId") Long carreraId, @Param("gestionId") Long gestionId);

    @Query("SELECT p FROM Pac p WHERE p.asignacion.campus.sede.id = :sedeId AND p.asignacion.gestion.id = :gestionId")
    List<Pac> findBySedeAndGestion(@Param("sedeId") Long sedeId, @Param("gestionId") Long gestionId);

    @Query("SELECT p FROM Pac p LEFT JOIN p.asignacion ad LEFT JOIN ad.asignatura a " +
            "WHERE UPPER(COALESCE(p.materiaCodigo, a.codigo)) = UPPER(:codigo) ORDER BY p.actualizadoEn DESC")
    List<Pac> findByAsignaturaCodigoIgnoreCase(@Param("codigo") String codigo);

    List<Pac> findByMateriaCodigoIgnoreCaseOrderByActualizadoEnDesc(String materiaCodigo);

    Optional<Pac> findFirstByMateriaCodigoIgnoreCaseAndDocenteCiIgnoreCaseAndPacTypeIgnoreCaseOrderByActualizadoEnDesc(
            String materiaCodigo, String docenteCi, String pacType);

    Optional<Pac> findFirstByMateriaCodigoIgnoreCaseAndPacTypeIgnoreCaseOrderByActualizadoEnDesc(
            String materiaCodigo, String pacType);

    List<Pac> findByDocenteCiIgnoreCaseOrderByActualizadoEnDesc(String docenteCi);

    @Query("SELECT DISTINCT p FROM Pac p WHERE UPPER(p.carreraCodigo) IN :codigos ORDER BY p.actualizadoEn DESC")
    List<Pac> findByCarreraCodigoInIgnoreCase(@Param("codigos") List<String> codigos);

    @Query(value = """
        SELECT UPPER(COALESCE(p.materia_codigo, a.codigo)) AS materia_codigo,
               UPPER(COALESCE(p.pac_type, 'TEORICO')) AS pac_type,
               COUNT(sm.id) AS sesiones_count
        FROM pacs p
        JOIN sesiones_matriz7 sm ON sm.pac_id = p.id
        LEFT JOIN asignaciones_docentes ad ON p.asignacion_id = ad.id
        LEFT JOIN asignaturas a ON ad.asignatura_id = a.id
        WHERE UPPER(COALESCE(p.materia_codigo, a.codigo)) IN (:codigos)
        GROUP BY UPPER(COALESCE(p.materia_codigo, a.codigo)), UPPER(COALESCE(p.pac_type, 'TEORICO'))
        """, nativeQuery = true)
    List<Object[]> countSesionesGroupedByMateriaAndType(@Param("codigos") List<String> codigos);
}
