package bo.edu.unitepc.sisa.domain.model;

import bo.edu.unitepc.sisa.domain.enums.EstadoCumplimientoTema;
import bo.edu.unitepc.sisa.domain.enums.TipoSesion;
import bo.edu.unitepc.sisa.infrastructure.persistence.converter.JsonbStringListConverter;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Entidad de persistencia relacional para el registro de seguimiento didactico de aula.
 *
 * @author GentleAI SISA Architecture Team
 */
@Entity
@Table(
        name = "seguimientos_clases",
        uniqueConstraints = {
                @UniqueConstraint(name = "uq_seguimiento_sesion_matriz7", columnNames = {"sesion_matriz7_id"}),
                @UniqueConstraint(
                        name = "uq_seguimiento_materia_fecha_comision",
                        columnNames = {"materia_codigo", "fecha_ejecucion", "tipo_clase", "comision"}
                )
        }
)
@Getter
@Setter
@NoArgsConstructor
public class SeguimientoClase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sesion_matriz7_id")
    private SesionMatriz7 sesionMatriz7;

    @Column(name = "materia_codigo", nullable = false, length = 30)
    private String materiaCodigo;

    @Column(name = "carrera_codigo", nullable = false, length = 30)
    private String carreraCodigo = "CARSIS";

    @Column(name = "docente_ci", nullable = false, length = 30)
    private String docenteCi;

    @Column(name = "fecha_ejecucion", nullable = false)
    private LocalDate fechaEjecucion;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_clase", nullable = false, length = 20)
    private TipoSesion tipoClase = TipoSesion.TEORICA;

    @Column(name = "comision", nullable = false, length = 20)
    private String comision = "TA-01";

    @Column(name = "tema_oficial", length = 500)
    private String temaOficial;

    @Column(name = "tema_ejecutado", length = 500)
    private String temaEjecutado;

    @Convert(converter = JsonbStringListConverter.class)
    @Column(name = "recursos_planificados", nullable = false, columnDefinition = "JSONB")
    private List<String> recursosPlanificados = new ArrayList<>();

    @Convert(converter = JsonbStringListConverter.class)
    @Column(name = "recursos_utilizados", nullable = false, columnDefinition = "JSONB")
    private List<String> recursosUtilizados = new ArrayList<>();

    @Column(name = "momento_inicio_cumplido", nullable = false)
    private Boolean momentoInicioCumplido = Boolean.TRUE;

    @Column(name = "momento_desarrollo_cumplido", nullable = false)
    private Boolean momentoDesarrolloCumplido = Boolean.TRUE;

    @Column(name = "momento_cierre_cumplido", nullable = false)
    private Boolean momentoCierreCumplido = Boolean.TRUE;

    @Column(name = "secuencia_introduccion", nullable = false)
    private Boolean secuenciaIntroduccion = Boolean.TRUE;

    @Column(name = "secuencia_resultados", nullable = false)
    private Boolean secuenciaResultados = Boolean.TRUE;

    @Column(name = "secuencia_contenidos", nullable = false)
    private Boolean secuenciaContenidos = Boolean.TRUE;

    @Column(name = "secuencia_cuerpo", nullable = false)
    private Boolean secuenciaCuerpo = Boolean.TRUE;

    @Column(name = "secuencia_cierre", nullable = false)
    private Boolean secuenciaCierre = Boolean.TRUE;

    @Column(name = "saberes_cumplidos", nullable = false)
    private Boolean saberesCumplidos = Boolean.TRUE;

    @Column(name = "instrumentos_cumplidos", nullable = false)
    private Boolean instrumentosCumplidos = Boolean.TRUE;

    @Column(name = "interaccion_social", nullable = false)
    private Boolean interaccionSocial = Boolean.FALSE;

    @Column(name = "internacionalizacion", nullable = false)
    private Boolean internacionalizacion = Boolean.FALSE;

    @Column(name = "investigacion", nullable = false)
    private Boolean investigacion = Boolean.FALSE;

    @Column(name = "tema_finalizado", nullable = false)
    private Boolean temaFinalizado = Boolean.FALSE;

    @Column(name = "unidad_finalizada", length = 300)
    private String unidadFinalizada;

    @Column(name = "preguntas_texto", columnDefinition = "TEXT")
    private String preguntasTexto;

    @Column(name = "preguntas_archivo_nombre", length = 255)
    private String preguntasArchivoNombre;

    @Column(name = "preguntas_archivo_tipo", length = 150)
    private String preguntasArchivoTipo;

    @Column(name = "preguntas_archivo_tamano")
    private Long preguntasArchivoTamano;

    @Column(name = "preguntas_subidas_en")
    private OffsetDateTime preguntasSubidasEn;

    @Column(name = "motivo_dificultad", length = 255)
    private String motivoDificultad;

    @Convert(converter = JsonbStringListConverter.class)
    @Column(name = "saberes_planificados", nullable = false, columnDefinition = "JSONB")
    private List<String> saberesPlanificados = new ArrayList<>();

    @Convert(converter = JsonbStringListConverter.class)
    @Column(name = "saberes_cumplidos_detalle", nullable = false, columnDefinition = "JSONB")
    private List<String> saberesCumplidosDetalle = new ArrayList<>();

    @Convert(converter = JsonbStringListConverter.class)
    @Column(name = "instrumentos_planificados", nullable = false, columnDefinition = "JSONB")
    private List<String> instrumentosPlanificados = new ArrayList<>();

    @Convert(converter = JsonbStringListConverter.class)
    @Column(name = "instrumentos_cumplidos_detalle", nullable = false, columnDefinition = "JSONB")
    private List<String> instrumentosCumplidosDetalle = new ArrayList<>();

    @Column(name = "es_reposicion", nullable = false)
    private Boolean esReposicion = Boolean.FALSE;

    @Column(name = "seguimiento_origen_id")
    private Long seguimientoOrigenId;

    @Column(name = "sesion_origen_numero")
    private Integer sesionOrigenNumero;

    @Column(name = "estado_reposicion", nullable = false, length = 25)
    private String estadoReposicion = "NO_APLICA";

    @Column(name = "aula_reposicion", length = 120)
    private String aulaReposicion;

    @Column(name = "horario_reposicion", length = 60)
    private String horarioReposicion;

    @Transient
    public boolean tienePreguntasRegistradas() {
        boolean tieneArchivo = this.preguntasArchivoNombre != null && !this.preguntasArchivoNombre.isBlank();
        boolean tieneTexto = this.preguntasTexto != null && !this.preguntasTexto.isBlank();
        return tieneArchivo || tieneTexto;
    }

    @Enumerated(EnumType.STRING)
    @Column(name = "estado_cumplimiento", nullable = false, length = 30)
    private EstadoCumplimientoTema estadoCumplimiento = EstadoCumplimientoTema.TOTALMENTE_CUMPLIDO;

    @Column(name = "cumplimiento_score", nullable = false, precision = 3, scale = 2)
    private BigDecimal cumplimientoScore = new BigDecimal("1.00");

    @Column(name = "observaciones_docente", columnDefinition = "TEXT")
    private String observacionesDocente;

    @Column(name = "seed_tag", length = 40)
    private String seedTag;

    @Column(name = "creado_en", nullable = false, updatable = false)
    private OffsetDateTime creadoEn = OffsetDateTime.now();

    @Column(name = "actualizado_en", nullable = false)
    private OffsetDateTime actualizadoEn = OffsetDateTime.now();

    @PrePersist
    @PreUpdate
    public void sincronizarScoreYTimestamps() {
        if (this.estadoCumplimiento != null) {
            this.cumplimientoScore = this.estadoCumplimiento.getScore();
        }
        this.actualizadoEn = OffsetDateTime.now();
    }
}
