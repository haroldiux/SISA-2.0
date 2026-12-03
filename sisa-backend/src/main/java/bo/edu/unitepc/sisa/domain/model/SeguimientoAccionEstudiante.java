package bo.edu.unitepc.sisa.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;

/**
 * Early-support / intervention action log for students showing recurring absences,
 * recurring tardiness, or falling below the institutional 80% attendance threshold.
 */
@Entity
@Table(name = "seguimiento_acciones_estudiantiles")
@Getter
@Setter
@NoArgsConstructor
public class SeguimientoAccionEstudiante {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "materia_codigo", nullable = false, length = 30)
    private String materiaCodigo;

    @Column(name = "materia_nombre", length = 200)
    private String materiaNombre;

    @Column(name = "carrera_codigo", nullable = false, length = 30)
    private String carreraCodigo = "CARSIS";

    @Column(name = "gestion_codigo", nullable = false, length = 20)
    private String gestionCodigo = "2-2026";

    @Column(name = "estudiante_codigo", nullable = false, length = 60)
    private String estudianteCodigo;

    @Column(name = "estudiante_nombre", nullable = false, length = 200)
    private String estudianteNombre;

    @Column(name = "tipo_alerta", nullable = false, length = 40)
    private String tipoAlerta = "PREVENTIVO";

    @Column(name = "tipo_accion", nullable = false, length = 60)
    private String tipoAccion = "ENTREVISTA_APOYO";

    @Column(nullable = false, columnDefinition = "TEXT")
    private String detalle;

    @Column(nullable = false, length = 25)
    private String estado = "ABIERTO";

    @Column(name = "registrado_por_username", length = 80)
    private String registradoPorUsername;

    @Column(name = "registrado_por_nombre", length = 150)
    private String registradoPorNombre;

    @Column(name = "registrado_por_rol", length = 40)
    private String registradoPorRol;

    @Column(name = "seed_tag", length = 40)
    private String seedTag;

    @Column(name = "creado_en", nullable = false, updatable = false)
    private OffsetDateTime creadoEn = OffsetDateTime.now();

    @Column(name = "actualizado_en", nullable = false)
    private OffsetDateTime actualizadoEn = OffsetDateTime.now();

    @PrePersist
    @PreUpdate
    public void touchTimestamps() {
        OffsetDateTime now = OffsetDateTime.now();
        if (this.creadoEn == null) {
            this.creadoEn = now;
        }
        this.actualizadoEn = now;
    }
}
