package bo.edu.unitepc.sisa.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;

/**
 * Almacenamiento binario del archivo de banco de preguntas asociado a un seguimiento
 * de clase en el que se finaliza un tema o unidad.
 */
@Entity
@Table(name = "seguimientos_preguntas_archivos")
@Getter
@Setter
@NoArgsConstructor
public class SeguimientoPreguntaArchivo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "seguimiento_id", nullable = false, unique = true)
    private SeguimientoClase seguimiento;

    @Column(name = "archivo_nombre", nullable = false, length = 255)
    private String archivoNombre;

    @Column(name = "archivo_tipo", nullable = false, length = 150)
    private String archivoTipo;

    @Column(name = "archivo_tamano", nullable = false)
    private Long archivoTamano;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "archivo_datos", nullable = false, columnDefinition = "BYTEA")
    private byte[] archivoDatos;

    @Column(name = "creado_en", nullable = false, updatable = false)
    private OffsetDateTime creadoEn = OffsetDateTime.now();

    @Column(name = "actualizado_en", nullable = false)
    private OffsetDateTime actualizadoEn = OffsetDateTime.now();

    @PrePersist
    @PreUpdate
    public void touchTimestamps() {
        if (this.creadoEn == null) {
            this.creadoEn = OffsetDateTime.now();
        }
        this.actualizadoEn = OffsetDateTime.now();
    }
}
