package bo.edu.unitepc.sisa.service;

import bo.edu.unitepc.sisa.domain.enums.TipoSesion;
import bo.edu.unitepc.sisa.domain.model.*;
import bo.edu.unitepc.sisa.domain.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Servicio de hidratación integral de Carpeta Docente (Programa Analítico, PAC Teórico,
 * PAC Práctico, Planes de Clase Teóricos y Planes de Clase Prácticos) por materia.
 */
@Service
public class ScuCarpetaDocenteService {

    private final PacRepository pacRepository;
    private final ProgramaAnaliticoRepository programaAnaliticoRepository;
    private final PlanDeClaseRepository planDeClaseRepository;
    private final UsuarioRepository usuarioRepository;

    public ScuCarpetaDocenteService(
            PacRepository pacRepository,
            ProgramaAnaliticoRepository programaAnaliticoRepository,
            PlanDeClaseRepository planDeClaseRepository,
            UsuarioRepository usuarioRepository) {
        this.pacRepository = pacRepository;
        this.programaAnaliticoRepository = programaAnaliticoRepository;
        this.planDeClaseRepository = planDeClaseRepository;
        this.usuarioRepository = usuarioRepository;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getCarpetaByMateria(String codigo, String nombre, String docenteCi) {
        String targetCod = norm(codigo);
        String targetNom = norm(nombre);
        String targetCi = docenteCi != null ? docenteCi.trim() : "";

        List<Pac> matchedPacs = findMatchingPacs(targetCod, targetNom, targetCi);
        Pac pacTeorico = pickPacByType(matchedPacs, false);
        Pac pacPractico = pickPacByType(matchedPacs, true);

        ProgramaAnalitico prog = findMatchingPrograma(targetCod, targetNom, pacTeorico, pacPractico);

        Map<String, Object> out = new LinkedHashMap<>();
        boolean found = prog != null || pacTeorico != null || pacPractico != null;
        out.put("found", found);

        String resolvedCod = firstNonBlank(
                codigo,
                pacTeorico != null ? resolveCodigo(pacTeorico) : null,
                pacPractico != null ? resolveCodigo(pacPractico) : null);
        String resolvedNom = firstNonBlank(
                nombre,
                pacTeorico != null ? resolveNombre(pacTeorico) : null,
                pacPractico != null ? resolveNombre(pacPractico) : null);
        out.put("codigoResuelto", resolvedCod);
        out.put("nombreResuelto", resolvedNom);

        Pac referencePac = pacTeorico != null ? pacTeorico : pacPractico;
        out.put("programaAnalitico", prog != null ? mapPrograma(prog, referencePac) : null);
        out.put("pacTeorico", pacTeorico != null ? mapPac(pacTeorico, false) : null);
        out.put("pacPractico", pacPractico != null ? mapPac(pacPractico, true) : null);

        List<PlanDeClase> allPlanes = this.planDeClaseRepository.findAll();
        out.put("planesTeoricos", collectPlanes(allPlanes, pacTeorico, targetCod, targetNom, false));
        out.put("planesPracticos", collectPlanes(allPlanes, pacPractico, targetCod, targetNom, true));
        return out;
    }

    private List<Pac> findMatchingPacs(String targetCod, String targetNom, String targetCi) {
        List<Pac> all = this.pacRepository.findAll();
        List<Pac> matches = new ArrayList<>();
        for (Pac p : all) {
            String pCod = norm(resolveCodigo(p));
            String pNom = norm(resolveNombre(p));
            boolean matchCod = !targetCod.isEmpty() && targetCod.equals(pCod);
            boolean matchNom = !targetNom.isEmpty() && targetNom.equals(pNom);
            if (matchCod || matchNom) {
                matches.add(p);
            }
        }
        if (!targetCi.isEmpty() && matches.size() > 1) {
            List<Pac> ciMatches = matches.stream()
                    .filter(p -> targetCi.equalsIgnoreCase(resolveDocenteCi(p)))
                    .collect(Collectors.toList());
            if (!ciMatches.isEmpty()) {
                return ciMatches;
            }
        }
        matches.sort(Comparator.comparing(
                Pac::getActualizadoEn, Comparator.nullsLast(Comparator.reverseOrder())));
        return matches;
    }

    private static Pac pickPacByType(List<Pac> pacs, boolean wantPractico) {
        for (Pac p : pacs) {
            boolean isPrac = "PRACTICO".equalsIgnoreCase(p.getPacType());
            if (isPrac == wantPractico) {
                return p;
            }
        }
        return null;
    }

    private ProgramaAnalitico findMatchingPrograma(
            String targetCod, String targetNom, Pac pacTeo, Pac pacPra) {
        if (pacTeo != null && pacTeo.getAsignacion() != null) {
            Optional<ProgramaAnalitico> opt =
                    this.programaAnaliticoRepository.findByAsignacionId(pacTeo.getAsignacion().getId());
            if (opt.isPresent()) return opt.get();
        }
        if (pacPra != null && pacPra.getAsignacion() != null) {
            Optional<ProgramaAnalitico> opt =
                    this.programaAnaliticoRepository.findByAsignacionId(pacPra.getAsignacion().getId());
            if (opt.isPresent()) return opt.get();
        }
        for (ProgramaAnalitico pa : this.programaAnaliticoRepository.findAll()) {
            String directCod = norm(pa.getMateriaCodigo());
            String directNom = norm(pa.getMateriaNombre());
            if ((!targetCod.isEmpty() && targetCod.equals(directCod))
                    || (!targetNom.isEmpty() && targetNom.equals(directNom))) {
                return pa;
            }
            AsignacionDocente asig = pa.getAsignacion();
            if (asig == null || asig.getAsignatura() == null) continue;
            String aCod = norm(asig.getAsignatura().getCodigo());
            String aNom = norm(asig.getAsignatura().getNombre());
            if ((!targetCod.isEmpty() && targetCod.equals(aCod))
                    || (!targetNom.isEmpty() && targetNom.equals(aNom))) {
                return pa;
            }
        }
        return null;
    }

    private Map<String, Object> mapPrograma(ProgramaAnalitico p, Pac referencePac) {
        Map<String, Object> m = new LinkedHashMap<>();
        AsignacionDocente asig = p.getAsignacion();
        Asignatura mat = asig != null ? asig.getAsignatura() : null;
        m.put("id", p.getId());
        m.put("asignacionId", asig != null ? asig.getId() : null);
        m.put("codigoAsignatura", mat != null ? mat.getCodigo() : p.getMateriaCodigo());
        m.put("nombreAsignatura", mat != null ? mat.getNombre() : p.getMateriaNombre());
        m.put("semestre", p.getSemestre() != null && !p.getSemestre().isBlank()
                ? p.getSemestre()
                : (mat != null && mat.getSemestre() != null ? String.valueOf(mat.getSemestre()) : null));
        m.put("creditos", p.getCreditos() != null ? p.getCreditos() : (mat != null ? mat.getCreditos() : null));
        m.put("horasTeoricas", p.getHorasTeoricas() != null ? p.getHorasTeoricas() : (mat != null ? mat.getHorasTeoricas() : null));
        m.put("horasPracticas", p.getHorasPracticas() != null ? p.getHorasPracticas() : (mat != null ? mat.getHorasPracticas() : null));
        m.put("horasSemestre", p.getHorasSemestre());
        m.put("numeroHojas", p.getNumeroHojas());
        m.put("estado", p.getEstado() != null ? p.getEstado().name() : "APROBADO");
        m.put("caracterizacion", p.getCaracterizacion());
        m.put("macroCompetencia", p.getMacroCompetencia());
        m.put("sistemaEvaluacion", p.getSistemaEvaluacion());

        List<UnidadAprendizaje> rawUnidades = p.getUnidades() != null
                ? p.getUnidades().stream()
                    .sorted(Comparator.comparingInt(u -> u.getNumeroUnidad() != null ? u.getNumeroUnidad() : 0))
                    .collect(Collectors.toList())
                : Collections.emptyList();

        int globalTema = 1;
        List<Map<String, Object>> uList = new ArrayList<>();
        java.util.regex.Pattern temaHeaderPattern = java.util.regex.Pattern.compile(
                "^(?i)Tema\\s+(\\d+)\\s*[:.\\-]+\\s*(.+)$");
        for (int idx = 0; idx < rawUnidades.size(); idx++) {
            UnidadAprendizaje u = rawUnidades.get(idx);
            int numUnit = u.getNumeroUnidad() != null ? u.getNumeroUnidad() : (idx + 1);
            Map<String, Object> um = new LinkedHashMap<>();
            um.put("id", u.getId());
            um.put("numeroUnidad", numUnit);
            um.put("titulo", u.getTitulo());
            um.put("saberesConceptuales", u.getSaberesConceptuales());
            um.put("saberesProcedimentales", u.getSaberesProcedimentales());
            um.put("saberesActitudinales", u.getSaberesActitudinales());
            um.put("criteriosDesempeno", u.getCriteriosDesempeno());
            um.put("horasAcademicas", u.getHorasAcademicas());

            List<Map<String, Object>> temas = new ArrayList<>();
            String rawConceptuales = safe(u.getSaberesConceptuales()).trim();
            if (!rawConceptuales.isEmpty()) {
                String currentTitulo = null;
                Integer currentNum = null;
                List<String> currentBody = new ArrayList<>();
                for (String rawLine : rawConceptuales.split("\\r?\\n")) {
                    String line = rawLine.trim();
                    if (line.isEmpty()) continue;
                    java.util.regex.Matcher tm = temaHeaderPattern.matcher(line);
                    if (tm.matches()) {
                        if (currentTitulo != null) {
                            Map<String, Object> tmMap = new LinkedHashMap<>();
                            tmMap.put("numeroTema", currentNum != null ? currentNum : globalTema);
                            tmMap.put("titulo", currentTitulo);
                            tmMap.put("contenido", String.join("\n", currentBody));
                            temas.add(tmMap);
                            globalTema++;
                        }
                        try {
                            currentNum = Integer.parseInt(tm.group(1));
                        } catch (NumberFormatException ignored) {
                            currentNum = globalTema;
                        }
                        currentTitulo = tm.group(2).trim();
                        currentBody = new ArrayList<>();
                    } else if (currentTitulo != null) {
                        currentBody.add(line);
                    } else {
                        currentBody.add(line);
                    }
                }
                if (currentTitulo != null) {
                    Map<String, Object> tmMap = new LinkedHashMap<>();
                    tmMap.put("numeroTema", currentNum != null ? currentNum : globalTema);
                    tmMap.put("titulo", currentTitulo);
                    tmMap.put("contenido", String.join("\n", currentBody));
                    temas.add(tmMap);
                    globalTema++;
                } else if (!currentBody.isEmpty()) {
                    Map<String, Object> tmMap = new LinkedHashMap<>();
                    tmMap.put("numeroTema", globalTema++);
                    tmMap.put("titulo", safe(u.getTitulo()));
                    tmMap.put("contenido", String.join("\n", currentBody));
                    temas.add(tmMap);
                }
            }
            if (temas.isEmpty()) {
                Map<String, Object> tm1 = new LinkedHashMap<>();
                tm1.put("numeroTema", globalTema++);
                tm1.put("titulo", safe(u.getTitulo()));
                tm1.put("contenido", safe(u.getSaberesConceptuales()));
                temas.add(tm1);
            }
            um.put("temas", temas);
            uList.add(um);
        }
        m.put("unidades", uList);

        List<Map<String, Object>> bibList = new ArrayList<>();
        if (p.getBibliografia() != null) {
            for (Bibliografia b : p.getBibliografia()) {
                Map<String, Object> bm = new LinkedHashMap<>();
                bm.put("id", b.getId());
                bm.put("tipo", b.getTipo());
                bm.put("citaApa", b.getCitaApa());
                bm.put("autor", b.getAutor());
                bm.put("anio", b.getAnio());
                bm.put("titulo", b.getTitulo());
                bm.put("editorialUrl", b.getEditorialUrl());
                bibList.add(bm);
            }
        }
        m.put("bibliografia", bibList);
        return m;
    }

    private Map<String, Object> mapPac(Pac p, boolean isPractico) {
        Map<String, Object> m = new LinkedHashMap<>();
        AsignacionDocente asig = p.getAsignacion();
        Asignatura mat = asig != null ? asig.getAsignatura() : null;
        Map<String, Object> sec = p.getSeccionesIdentificacion() != null
                ? p.getSeccionesIdentificacion()
                : Collections.emptyMap();

        String codigoAsig = resolveCodigo(p);
        String nombreAsig = resolveNombre(p);
        String docCi = resolveDocenteCi(p);
        String docNombre = resolveDocenteNombre(p, docCi);

        m.put("id", p.getId());
        m.put("asignacionId", asig != null ? asig.getId() : null);
        m.put("codigoAsignatura", codigoAsig);
        m.put("nombreAsignatura", nombreAsig);
        m.put("carrera", strOrNull(sec.get("carrera")) != null
                ? strOrNull(sec.get("carrera"))
                : (asig != null && asig.getCarrera() != null ? asig.getCarrera().getNombre() : "Ingeniería de Sistemas"));
        m.put("carreraCodigo", p.getCarreraCodigo());
        m.put("semestre", firstNonBlank(strOrNull(sec.get("semestre")),
                mat != null && mat.getSemestre() != null ? mat.getSemestre() + "º" : null));
        m.put("tipoCurso", strOrNull(sec.get("tipoCurso")));
        m.put("modalidad", strOrNull(sec.get("modalidad")));
        m.put("preRequisito", strOrNull(sec.get("preRequisito")));
        m.put("creditos", strOrNull(sec.get("creditos")));
        m.put("cargaHorariaTotal", strOrNull(sec.get("cargaHorariaTotal")));
        m.put("horasTeoricasPracticas", strOrNull(sec.get("horasTeoricasPracticas")));
        m.put("sesionesSemanales", strOrNull(sec.get("sesionesSemanales")));
        m.put("pacType", p.getPacType());
        m.put("docenteCi", docCi);
        m.put("nombreDocente", docNombre);
        m.put("emailDocente", strOrNull(sec.get("emailDocente")));
        m.put("formacionDocente", strOrNull(sec.get("formacionDocente")));
        m.put("telefonoDocente", strOrNull(sec.get("telefonoDocente")));
        m.put("bibliografiaOficial", strOrNull(sec.get("bibliografiaOficial")));
        m.put("elementosCompetencia", sec.get("elementosCompetencia") instanceof List<?>
                ? sec.get("elementosCompetencia") : Collections.emptyList());
        m.put("estado", p.getEstado() != null ? p.getEstado().name() : "APROBADO");
        m.put("observacionesRevision", p.getObservacionesRevision());
        m.put("seccionesIdentificacion", sec);
        m.put("estrategiasMetodologicas", p.getEstrategiasMetodologicas());
        m.put("recursosDidacticos", p.getRecursosDidacticos());
        m.put("normasCurso", p.getNormasCurso());

        m.put("justificacion", firstNonBlank(strOrNull(sec.get("justificacion")),
                "Asignatura fundamental para el desarrollo de competencias profesionales en " + safe(nombreAsig) + "."));
        m.put("propositoGeneral", firstNonBlank(strOrNull(sec.get("propositoGeneral")),
                "Desarrollar capacidades técnicas, metodológicas y éticas en " + safe(nombreAsig) + "."));
        m.put("competenciaGlobal", firstNonBlank(strOrNull(sec.get("competenciaGlobal")),
                "Resuelve problemas reales integrando fundamentos y práctica de " + safe(nombreAsig) + "."));
        m.put("unidadCompetencia", firstNonBlank(strOrNull(sec.get("unidadCompetencia")),
                "Diseña, implementa y valida soluciones aplicadas en " + safe(nombreAsig) + "."));
        m.put("metodologiaAula", firstNonBlank(strOrNull(sec.get("metodologiaAula")),
                p.getEstrategiasMetodologicas() != null ? String.join("; ", p.getEstrategiasMetodologicas()) : ""));
        m.put("sistemaEvaluacion", firstNonBlank(strOrNull(sec.get("sistemaEvaluacion")),
                "Evaluación diagnóstica, formativa (rúbricas y listas de cotejo) y sumativa por parciales."));
        m.put("normativaCurso", firstNonBlank(strOrNull(sec.get("normativaCurso")),
                p.getNormasCurso() != null ? String.join("; ", p.getNormasCurso()) : ""));

        List<SesionMatriz7> sesiones = p.getSesiones() != null
                ? p.getSesiones().stream()
                    .sorted(Comparator.comparingInt(s -> s.getSemana() != null ? s.getSemana() : 0))
                    .collect(Collectors.toList())
                : Collections.emptyList();

        List<Map<String, Object>> matriz = new ArrayList<>();
        List<Map<String, Object>> practicas = new ArrayList<>();
        for (SesionMatriz7 s : sesiones) {
            Map<String, Object> sm = new LinkedHashMap<>();
            sm.put("id", s.getId());
            sm.put("semana", s.getSemana());
            sm.put("nroSesion", s.getNroSesion());
            sm.put("fechaProgramada", s.getFechaProgramada() != null ? s.getFechaProgramada().toString() : null);
            sm.put("tipoSesion", s.getTipoSesion() != null ? s.getTipoSesion().name() : null);
            sm.put("unidadTematica", s.getUnidadTematica());
            sm.put("contenidoEspecifico", s.getContenidoEspecifico());
            sm.put("saberConceptual", s.getSaberConceptual());
            sm.put("saberProcedimental", s.getSaberProcedimental());
            sm.put("saberActitudinal", s.getSaberActitudinal());
            sm.put("criterioDesempeno", s.getCriterioDesempeno());
            sm.put("resultadoAprendizaje", s.getEvidenciaAprendizaje());
            sm.put("evidenciaAprendizaje", s.getEvidenciaAprendizaje());
            sm.put("instrumentoEvaluacion", s.getInstrumentoEvaluacion() != null ? s.getInstrumentoEvaluacion().name() : null);
            sm.put("hitoEvaluativo", s.getHitoEvaluativo() != null ? s.getHitoEvaluativo().name() : null);
            matriz.add(sm);

            if (isPractico) {
                Map<String, Object> pm = new LinkedHashMap<>();
                pm.put("numero", s.getSemana());
                pm.put("titulo", firstNonBlank(s.getUnidadTematica(), s.getContenidoEspecifico()));
                pm.put("actividad", s.getContenidoEspecifico());
                pm.put("escenario", firstNonBlank(strOrNull(sec.get("pracEscenario")), "Laboratorio / Taller Académico"));
                pm.put("duracion", "2");
                pm.put("desempeno", s.getCriterioDesempeno());
                pm.put("instrumento", firstNonBlank(s.getEvidenciaAprendizaje(), "Rúbrica de Práctica"));
                practicas.add(pm);
            }
        }
        m.put("matriz7", matriz);
        m.put("matriz7Count", matriz.size());

        if (isPractico) {
            if (sec.get("contenidosPractica") instanceof List<?>) {
                m.put("contenidosPractica", sec.get("contenidosPractica"));
            }
            if (sec.get("cronogramaPractico") instanceof List<?> rawCrono && !rawCrono.isEmpty()) {
                List<Map<String, Object>> exactPracticas = new ArrayList<>();
                for (Object item : rawCrono) {
                    if (item instanceof Map<?, ?> cm) {
                        Map<String, Object> pm = new LinkedHashMap<>();
                        pm.put("numero", cm.get("numero"));
                        pm.put("fecha", strOrNull(cm.get("fecha")));
                        pm.put("titulo", strOrNull(cm.get("titulo")));
                        pm.put("actividad", strOrNull(cm.get("actividad")));
                        pm.put("desempeno", strOrNull(cm.get("desempeno")));
                        pm.put("instrumento", strOrNull(cm.get("instrumento")));
                        pm.put("evidencia", strOrNull(cm.get("evidencia")));
                        exactPracticas.add(pm);
                    }
                }
                if (!exactPracticas.isEmpty()) {
                    practicas = exactPracticas;
                }
            }
            m.put("pracEscenario", firstNonBlank(strOrNull(sec.get("pracEscenario")), "Laboratorio / Taller de " + safe(nombreAsig)));
            m.put("pracBioseguridad", firstNonBlank(strOrNull(sec.get("pracBioseguridad")), "Cumplimiento de normas de seguridad e higiene institucional."));
            m.put("pracEquipamiento", firstNonBlank(strOrNull(sec.get("pracEquipamiento")),
                    p.getRecursosDidacticos() != null ? String.join(", ", p.getRecursosDidacticos()) : "Equipamiento de taller"));
            m.put("pracFase1Prep", firstNonBlank(strOrNull(sec.get("pracFase1Prep")), "Verificación de requisitos previos, guías e insumos."));
            m.put("pracFase2Guiada", firstNonBlank(strOrNull(sec.get("pracFase2Guiada")), "Demostración técnica y modelado guiado paso a paso."));
            m.put("pracFase3Autonoma", firstNonBlank(strOrNull(sec.get("pracFase3Autonoma")), "Resolución autónoma de casos y registro de evidencias."));
            m.put("pracFase4Cierre", firstNonBlank(strOrNull(sec.get("pracFase4Cierre")), "Retroalimentación, evaluación con lista de cotejo y entrega de informe."));
            m.put("pracEvalCriterios", firstNonBlank(strOrNull(sec.get("pracEvalCriterios")), "Criterios de desempeño procedimental y análisis de resultados."));
            m.put("pracEvalInstrumentos", firstNonBlank(strOrNull(sec.get("pracEvalInstrumentos")), "Lista de cotejo, guía de observación y rúbrica de práctica."));
            m.put("pacPracticas", practicas);
        }
        return m;
    }

    private List<Map<String, Object>> collectPlanes(
            List<PlanDeClase> allPlanes, Pac targetPac, String targetCod, String targetNom, boolean isPractico) {
        List<PlanDeClase> matched = new ArrayList<>();
        for (PlanDeClase pc : allPlanes) {
            SesionMatriz7 ses = pc.getSesion();
            if (ses == null || ses.getPac() == null) continue;
            Pac parentPac = ses.getPac();
            boolean pcPrac = "PRACTICO".equalsIgnoreCase(pc.getPlanType())
                    || "PRACTICO".equalsIgnoreCase(parentPac.getPacType())
                    || ses.getTipoSesion() == TipoSesion.PRACTICA;
            if (pcPrac != isPractico) continue;

            boolean samePac = targetPac != null && Objects.equals(targetPac.getId(), parentPac.getId());
            boolean sameMat = (!targetCod.isEmpty() && targetCod.equals(norm(resolveCodigo(parentPac))))
                    || (!targetNom.isEmpty() && targetNom.equals(norm(resolveNombre(parentPac))));
            if (samePac || sameMat) {
                matched.add(pc);
            }
        }

        matched.sort(Comparator.comparingInt((PlanDeClase pc) ->
                pc.getSesion() != null && pc.getSesion().getSemana() != null ? pc.getSesion().getSemana() : 0)
                .thenComparingInt(pc ->
                        pc.getSesion() != null && pc.getSesion().getNroSesion() != null ? pc.getSesion().getNroSesion() : 0));

        List<Map<String, Object>> out = new ArrayList<>();
        for (PlanDeClase pc : matched) {
            SesionMatriz7 s = pc.getSesion();
            Pac parentPac = s.getPac();
            Map<String, Object> meta = pc.getMetadata() != null ? pc.getMetadata() : Collections.emptyMap();
            String docCi = resolveDocenteCi(parentPac);
            String docNom = firstNonBlank(strOrNull(meta.get("nombreDocente")), resolveDocenteNombre(parentPac, docCi));
            String nombreAsig = firstNonBlank(strOrNull(meta.get("nombreAsignatura")), resolveNombre(parentPac));
            String carreraNom = firstNonBlank(
                    strOrNull(meta.get("carrera")),
                    parentPac.getSeccionesIdentificacion() != null
                            ? strOrNull(parentPac.getSeccionesIdentificacion().get("carrera")) : null,
                    "Ingeniería de Sistemas");
            String unidadTitulo = firstNonBlank(strOrNull(meta.get("unidadTitulo")), safe(s.getUnidadTematica()));
            String contenidoTema = firstNonBlank(strOrNull(meta.get("contenidoTema")), safe(s.getContenidoEspecifico()));

            Map<String, Object> pm = new LinkedHashMap<>();
            pm.put("id", pc.getId());
            pm.put("sesionId", s.getId());
            pm.put("semana", s.getSemana());
            pm.put("nroSesion", s.getNroSesion());
            pm.put("planType", isPractico ? "PRACTICO" : "TEORICO");
            pm.put("estado", pc.getEstado() != null ? pc.getEstado().name() : "APROBADO");
            pm.put("duracionTotalMin", pc.getDuracionTotalMin());
            pm.put("fecha", firstNonBlank(strOrNull(meta.get("fecha")),
                    s.getFechaProgramada() != null ? s.getFechaProgramada().toString() : ""));
            pm.put("semestre", strOrNull(meta.get("semestre")));
            pm.put("nombreAsignatura", nombreAsig);
            pm.put("carrera", carreraNom);
            pm.put("nombreDocente", docNom);
            pm.put("unidadTitulo", unidadTitulo);
            pm.put("contenidoTema", contenidoTema);
            pm.put("nombreHoja", firstNonBlank(strOrNull(meta.get("nombreHoja")),
                    "Sem " + s.getSemana() + ": " + truncate(contenidoTema, 26)));
            pm.put("elementoCompetencia", firstNonBlank(strOrNull(meta.get("elementoCompetencia")),
                    "Aplica conocimientos de " + unidadTitulo));
            pm.put("objetivoSesion", safe(pc.getObjetivoSesion()));
            pm.put("logrosEsperados", firstNonBlank(strOrNull(meta.get("logrosEsperados")),
                    !isPractico && meta.isEmpty() ? safe(s.getCriterioDesempeno()) : ""));
            pm.put("indicadoresLogro", firstNonBlank(strOrNull(meta.get("indicadoresLogro")),
                    !isPractico && meta.isEmpty() ? safe(s.getEvidenciaAprendizaje()) : ""));
            pm.put("saberConceptual", firstNonBlank(strOrNull(meta.get("saberConceptual")),
                    !isPractico && meta.isEmpty() ? safe(s.getSaberConceptual()) : ""));
            pm.put("saberProcedimental", firstNonBlank(strOrNull(meta.get("saberProcedimental")),
                    !isPractico && meta.isEmpty() ? safe(s.getSaberProcedimental()) : ""));
            pm.put("saberActitudinal", firstNonBlank(strOrNull(meta.get("saberActitudinal")),
                    !isPractico && meta.isEmpty() ? safe(s.getSaberActitudinal()) : ""));
            pm.put("estrategiaEnsenanza", firstNonBlank(strOrNull(meta.get("estrategiaEnsenanza")),
                    meta.isEmpty() ? "Exposición dialogada y análisis de casos" : ""));
            pm.put("estrategiaAprendizaje", firstNonBlank(strOrNull(meta.get("estrategiaAprendizaje")),
                    meta.isEmpty() ? "Resolución colaborativa y producción de evidencia" : ""));
            pm.put("recursosEnsenanza", firstNonBlank(strOrNull(meta.get("recursosEnsenanza")),
                    pc.getRecursosDidacticos() != null ? String.join(", ", pc.getRecursosDidacticos()) : ""));
            pm.put("evaluacionFormativaActividad", firstNonBlank(strOrNull(meta.get("evaluacionFormativaActividad")),
                    "Seguimiento en aula / taller"));
            pm.put("evaluacionFormativaInstrumento", firstNonBlank(strOrNull(meta.get("evaluacionFormativaInstrumento")),
                    s.getInstrumentoEvaluacion() != null ? s.getInstrumentoEvaluacion().name() : "RUBRICA"));
            pm.put("evaluacionFormativaEvidencia", firstNonBlank(strOrNull(meta.get("evaluacionFormativaEvidencia")),
                    safe(s.getEvidenciaAprendizaje())));
            pm.put("evaluacionSumativaActividad", firstNonBlank(strOrNull(meta.get("evaluacionSumativaActividad")),
                    "Valoración de producto de sesión"));
            pm.put("evaluacionSumativaInstrumento", firstNonBlank(strOrNull(meta.get("evaluacionSumativaInstrumento")),
                    "Rúbrica analítica"));
            pm.put("evaluacionSumativaEvidencia", firstNonBlank(strOrNull(meta.get("evaluacionSumativaEvidencia")),
                    safe(s.getEvidenciaAprendizaje())));

            if (isPractico) {
                pm.put("tituloPractica", firstNonBlank(strOrNull(meta.get("tituloPractica")), contenidoTema));
                pm.put("fechaPractica", firstNonBlank(strOrNull(meta.get("fechaPractica")),
                        strOrNull(meta.get("fecha")),
                        s.getFechaProgramada() != null ? s.getFechaProgramada().toString() : ""));
                pm.put("duracionPractica", firstNonBlank(strOrNull(meta.get("duracionPractica")),
                        (pc.getDuracionTotalMin() != null ? pc.getDuracionTotalMin() : 90) + " min"));
                pm.put("ambiente", firstNonBlank(strOrNull(meta.get("ambiente")), "Laboratorio / Taller Académico"));
                pm.put("nroEstudiantes", strOrNull(meta.get("nroEstudiantes")));
                pm.put("docenteResponsable", docNom);
                pm.put("objetivoAprendizaje", firstNonBlank(strOrNull(meta.get("objetivoAprendizaje")), safe(pc.getObjetivoSesion())));
                pm.put("resultadosBloom", firstNonBlank(strOrNull(meta.get("resultadosBloom")), safe(s.getCriterioDesempeno())));
                pm.put("preparacionMateriales", strOrNull(meta.get("preparacionMateriales")));
                pm.put("equipamiento", firstNonBlank(strOrNull(meta.get("equipamiento")),
                        pc.getRecursosDidacticos() != null ? String.join(", ", pc.getRecursosDidacticos()) : ""));
                pm.put("equipo", strOrNull(meta.get("equipo")));
                if (meta.get("fasesMetodologicas") instanceof List<?> fases) {
                    pm.put("fasesMetodologicas", fases);
                }
                if (meta.get("pasosDesarrollo") instanceof List<?> pasos) {
                    pm.put("pasosDesarrollo", pasos);
                }
            }

            List<Map<String, Object>> momentos = new ArrayList<>();
            if (pc.getMomentos() != null) {
                for (MomentoPedagogico mo : pc.getMomentos()) {
                    Map<String, Object> mm = new LinkedHashMap<>();
                    mm.put("id", mo.getId());
                    mm.put("tipoMomento", mo.getTipoMomento() != null ? mo.getTipoMomento().name() : null);
                    mm.put("duracionMin", mo.getDuracionMin());
                    mm.put("actividadesDocente", mo.getActividadesDocente());
                    mm.put("actividadesEstudiante", mo.getActividadesEstudiante());
                    mm.put("indicadorEvaluacion", mo.getIndicadorEvaluacion());
                    momentos.add(mm);
                }
            }
            pm.put("momentos", momentos);
            String secRes = strOrNull(meta.get("secuenciaResultados"));
            int secResDur = (meta.get("secuenciaResultadosDur") instanceof Number n) ? n.intValue() : 0;
            if (secRes != null || secResDur > 0) {
                Map<String, Object> mr = new LinkedHashMap<>();
                mr.put("tipoMomento", "RESULTADOS_LOGROS");
                mr.put("duracionMin", secResDur);
                mr.put("actividadesDocente", secRes != null ? secRes : "");
                momentos.add(mr);
            }
            String secCont = strOrNull(meta.get("secuenciaContenidos"));
            int secContDur = (meta.get("secuenciaContenidosDur") instanceof Number n) ? n.intValue() : 0;
            if (secCont != null || secContDur > 0) {
                Map<String, Object> mc = new LinkedHashMap<>();
                mc.put("tipoMomento", "CONTENIDOS");
                mc.put("duracionMin", secContDur);
                mc.put("actividadesDocente", secCont != null ? secCont : "");
                momentos.add(mc);
            }
            out.add(pm);
        }
        return out;
    }

    private String resolveCodigo(Pac p) {
        if (p == null) return "";
        if (p.getAsignacion() != null && p.getAsignacion().getAsignatura() != null
                && p.getAsignacion().getAsignatura().getCodigo() != null) {
            return p.getAsignacion().getAsignatura().getCodigo();
        }
        if (p.getMateriaCodigo() != null) return p.getMateriaCodigo();
        if (p.getSeccionesIdentificacion() != null) {
            return safe(strOrNull(p.getSeccionesIdentificacion().get("codigo")));
        }
        return "";
    }

    private String resolveNombre(Pac p) {
        if (p == null) return "";
        if (p.getAsignacion() != null && p.getAsignacion().getAsignatura() != null
                && p.getAsignacion().getAsignatura().getNombre() != null) {
            return p.getAsignacion().getAsignatura().getNombre();
        }
        if (p.getSeccionesIdentificacion() != null) {
            return safe(strOrNull(p.getSeccionesIdentificacion().get("asignatura")));
        }
        return "";
    }

    private String resolveDocenteCi(Pac p) {
        if (p == null) return "";
        if (p.getAsignacion() != null && p.getAsignacion().getDocente() != null
                && p.getAsignacion().getDocente().getCi() != null) {
            return p.getAsignacion().getDocente().getCi();
        }
        return safe(p.getDocenteCi());
    }

    private String resolveDocenteNombre(Pac p, String ciFallback) {
        if (p != null && p.getAsignacion() != null && p.getAsignacion().getDocente() != null) {
            return p.getAsignacion().getDocente().getNombreCompleto();
        }
        if (p != null && p.getSeccionesIdentificacion() != null) {
            String fromSec = strOrNull(p.getSeccionesIdentificacion().get("docente"));
            if (fromSec != null && !fromSec.isBlank()) return fromSec;
        }
        if (ciFallback != null && !ciFallback.isBlank()) {
            return this.usuarioRepository.findByCi(ciFallback)
                    .map(Usuario::getNombreCompleto)
                    .orElse("");
        }
        return "";
    }

    private static String norm(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return decomposed.toUpperCase().replaceAll("[^A-Z0-9]", "");
    }

    private static String safe(String s) {
        return s != null ? s : "";
    }

    private static String strOrNull(Object o) {
        return o != null ? String.valueOf(o) : null;
    }

    private static String firstNonBlank(String... candidates) {
        for (String c : candidates) {
            if (c != null && !c.isBlank()) return c;
        }
        return "";
    }

    private static String truncate(String s, int maxLen) {
        if (s == null || s.length() <= maxLen) return s != null ? s : "";
        return s.substring(0, maxLen) + "...";
    }
}
