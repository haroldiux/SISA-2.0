package bo.edu.unitepc.sisa.domain.model;

import bo.edu.unitepc.sisa.infrastructure.persistence.converter.JsonbStringListConverter;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * In-situ classroom spot-audit record linked directly to live SEA schedule groups and campuses.
 */
@Entity
@Table(name = "auditorias_in_situ_sea")
@Getter
@Setter
@NoArgsConstructor
public class AuditoriaInSituSea {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sede_id")
    private Long sedeId;

    @Column(name = "sede_codigo", length = 20)
    private String sedeCodigo;

    @Column(nullable = false, length = 100)
    private String campus;

    @Column(length = 80)
    private String aula;

    @Column(name = "sea_grupo_id", length = 64)
    private String seaGrupoId;

    @Column(name = "codigo_grupo", length = 30)
    private String codigoGrupo;

    @Column(name = "tipo_clase", length = 30)
    private String tipoClase;

    @Column(name = "carrera_codigo", length = 30)
    private String carreraCodigo;

    @Column(name = "materia_codigo", length = 40)
    private String materiaCodigo;

    @Column(name = "materia_nombre", nullable = false, length = 200)
    private String materiaNombre;

    @Column(name = "docente_ci", length = 30)
    private String docenteCi;

    @Column(name = "docente_nombre", nullable = false, length = 200)
    private String docenteNombre;

    @Column(name = "horario_clase", length = 80)
    private String horarioClase;

    @Column(name = "accion_carrera_id")
    private Long accionCarreraId;

    @Column(name = "auditor_id")
    private Long auditorId;

    @Column(name = "auditor_username", length = 80)
    private String auditorUsername;

    @Column(name = "auditor_nombre", length = 150)
    private String auditorNombre;

    @Column(name = "fecha_hora_auditoria", nullable = false)
    private OffsetDateTime fechaHoraAuditoria = OffsetDateTime.now();

    @Column(name = "docente_presente", nullable = false)
    private Boolean docentePresente = Boolean.TRUE;

    @Column(nullable = false, length = 30)
    private String puntualidad = "PUNTUAL";

    @Column(name = "cumple_saberes", nullable = false)
    private Boolean cumpleSaberes = Boolean.TRUE;

    @Column(name = "cumple_secuencia", nullable = false)
    private Boolean cumpleSecuencia = Boolean.TRUE;

    @Column(name = "cumple_instrumentos", nullable = false)
    private Boolean cumpleInstrumentos = Boolean.TRUE;

    @Column(name = "concordancia_tema", nullable = false, length = 40)
    private String concordanciaTema = "CONFORME";

    @Column(name = "momento_observado", nullable = false, length = 40)
    private String momentoObservado = "DESARROLLO";

    @Convert(converter = JsonbStringListConverter.class)
    @Column(name = "recursos_verificados", nullable = false, columnDefinition = "JSONB")
    private List<String> recursosVerificados = new ArrayList<>();

    @Column(name = "estudiantes_presentes", nullable = false)
    private Integer estudiantesPresentes = 0;

    @Column(name = "estudiantes_inscritos", nullable = false)
    private Integer estudiantesInscritos = 0;

    @Column(nullable = false, length = 30)
    private String resultado = "CONFORME";

    @Column(columnDefinition = "TEXT")
    private String hallazgos;

    @Column(name = "hash_firma_digital", nullable = false, length = 64)
    private String hashFirmaDigital;

    @Column(name = "seed_tag", length = 40)
    private String seedTag;
}
