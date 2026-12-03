package bo.edu.unitepc.sisa.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * Career Director intervention or escalation record targeting a subject and teacher.
 * Supports early corrective measures and escalation of recurring non-compliance to Academic Directorate.
 */
@Entity
@Table(name = "seguimiento_acciones_carrera")
@Getter
@Setter
@NoArgsConstructor
public class SeguimientoAccionCarrera {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "carrera_codigo", nullable = false, length = 30)
    private String carreraCodigo;

    @Column(name = "materia_codigo", nullable = false, length = 30)
    private String materiaCodigo;

    @Column(name = "materia_nombre", length = 200)
    private String materiaNombre;

    @Column(name = "docente_ci", length = 30)
    private String docenteCi;

    @Column(name = "docente_nombre", length = 200)
    private String docenteNombre;

    @Column(name = "sede_id")
    private Long sedeId;

    @Column(name = "gestion_codigo", nullable = false, length = 20)
    private String gestionCodigo = "2-2026";

    @Column(name = "tipo_accion", nullable = false, length = 60)
    private String tipoAccion;

    @Column(nullable = false, length = 30)
    private String severidad = "PREVENTIVA";

    @Column(name = "motivo_resumen", nullable = false, length = 255)
    private String motivoResumen;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String detalle;

    @Column(nullable = false, length = 30)
    private String estado = "PENDIENTE";

    @Column(name = "escalado_dir_academica", nullable = false)
    private Boolean escaladoDirAcademica = Boolean.FALSE;

    @Column(name = "fecha_compromiso")
    private LocalDate fechaCompromiso;

    @Column(name = "respuesta_seguimiento", columnDefinition = "TEXT")
    private String respuestaSeguimiento;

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
