(function(root, factory) {
  if (typeof module === 'object' && module.exports) {
    module.exports = factory();
  } else {
    var api = factory();
    if (typeof window !== 'undefined') {
      Object.keys(api).forEach(function(k) {
        window[k] = api[k];
      });
    }
  }
})(typeof self !== 'undefined' ? self : this, function() {
  'use strict';

  var DAY_MAP = {
    LU: { name: 'Lunes', short: 'Lun', jsDay: 1, offset: 0 },
    MA: { name: 'Martes', short: 'Mar', jsDay: 2, offset: 1 },
    MI: { name: 'Miércoles', short: 'Mié', jsDay: 3, offset: 2 },
    JU: { name: 'Jueves', short: 'Jue', jsDay: 4, offset: 3 },
    VI: { name: 'Viernes', short: 'Vie', jsDay: 5, offset: 4 },
    SA: { name: 'Sábado', short: 'Sáb', jsDay: 6, offset: 5 }
  };

  var INSTRUMENT_LABELS = {
    RUBRICA: 'Rúbrica de evaluación',
    LISTA_COTEJO: 'Lista de cotejo',
    GUIA_OBSERVACION: 'Guía de observación',
    CUESTIONARIO: 'Cuestionario / Prueba objetiva',
    EXAMEN_ESCRITO: 'Examen escrito',
    EXAMEN_PRACTICO: 'Examen práctico',
    PORTAFOLIO: 'Portafolio de evidencias',
    INFORME: 'Informe técnico / de práctica',
    PRUEBA_ORAL: 'Evaluación oral / Defensa'
  };

  var PLACEHOLDER_PATTERNS = [
    /^[-—–]+$/,
    /^n\/?a$/i,
    /^ningun[oa]?$/i,
    /^sin\s+(asignar|datos|especificar|definir|registro)/i,
    /^pendiente/i,
    /^—\s*\((no\s+asignado|pendiente|sin\s+)/i
  ];

  function escapeHtml(val) {
    return String(val === null || val === undefined ? '' : val)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  function normalizeText(raw) {
    if (!raw) return '';
    return String(raw)
      .normalize('NFD')
      .replace(/[\u0300-\u036f]/g, '')
      .toLowerCase()
      .replace(/[^a-z0-9\s]/g, ' ')
      .replace(/\s+/g, ' ')
      .trim();
  }

  function getLocalDateIso(dateObj) {
    var d = dateObj instanceof Date ? dateObj : new Date();
    var y = d.getFullYear();
    var m = String(d.getMonth() + 1).padStart(2, '0');
    var day = String(d.getDate()).padStart(2, '0');
    return y + '-' + m + '-' + day;
  }

  function getLocalTimeHHMM(dateObj) {
    var d = dateObj instanceof Date ? dateObj : new Date();
    var hh = String(d.getHours()).padStart(2, '0');
    var mm = String(d.getMinutes()).padStart(2, '0');
    return hh + ':' + mm;
  }

  function parseIsoDateLocal(isoDate) {
    if (!isoDate || typeof isoDate !== 'string') return null;
    var parts = isoDate.split('-');
    if (parts.length !== 3) return null;
    var y = parseInt(parts[0], 10);
    var m = parseInt(parts[1], 10) - 1;
    var d = parseInt(parts[2], 10);
    if (isNaN(y) || isNaN(m) || isNaN(d)) return null;
    return new Date(y, m, d);
  }

  function formatDateShortEs(isoDate) {
    var dt = parseIsoDateLocal(isoDate);
    if (!dt) return isoDate || '--';
    var dd = String(dt.getDate()).padStart(2, '0');
    var mm = String(dt.getMonth() + 1).padStart(2, '0');
    return dd + '/' + mm + '/' + dt.getFullYear();
  }

  function computeRelativeDayLabel(targetIso, startTime, nowDate) {
    var now = nowDate instanceof Date ? nowDate : new Date();
    var todayIso = getLocalDateIso(now);
    var todayDt = parseIsoDateLocal(todayIso);
    var targetDt = parseIsoDateLocal(targetIso);
    var timeTxt = startTime || '';

    if (!todayDt || !targetDt) {
      return timeTxt ? ('Próxima sesión • ' + timeTxt) : 'Próxima sesión';
    }

    var diffDays = Math.round((targetDt.getTime() - todayDt.getTime()) / 86400000);
    if (diffDays === 0) {
      var nowHHMM = getLocalTimeHHMM(now);
      if (timeTxt && timeTxt > nowHHMM) {
        return 'Hoy • ' + timeTxt;
      }
      return timeTxt ? ('Hoy • En horario (' + timeTxt + ')') : 'Hoy';
    }
    if (diffDays === 1) {
      return timeTxt ? ('Mañana • ' + timeTxt) : 'Mañana';
    }
    if (diffDays > 1 && diffDays <= 7) {
      var dayNames = ['Dom', 'Lun', 'Mar', 'Mié', 'Jue', 'Vie', 'Sáb'];
      var dShort = dayNames[targetDt.getDay()] || '';
      return 'En ' + diffDays + ' días (' + dShort + ' ' + formatDateShortEs(targetIso).slice(0, 5) + ')';
    }
    if (diffDays > 7) {
      return formatDateShortEs(targetIso) + (timeTxt ? ' • ' + timeTxt : '');
    }
    return 'Próxima sesión';
  }

  function isMeaningfulText(txt) {
    if (!txt) return false;
    var trimmed = String(txt).trim();
    if (!trimmed) return false;
    for (var i = 0; i < PLACEHOLDER_PATTERNS.length; i++) {
      if (PLACEHOLDER_PATTERNS[i].test(trimmed)) return false;
    }
    return true;
  }

  function formatInstrumentLabel(raw) {
    if (!isMeaningfulText(raw)) return '';
    var trimmed = String(raw).trim();
    var upperKey = trimmed.toUpperCase().replace(/\s+/g, '_');
    if (INSTRUMENT_LABELS[upperKey]) {
      return INSTRUMENT_LABELS[upperKey];
    }
    return trimmed;
  }

  function splitRequirementTokens(raw, transformFn) {
    var out = [];
    var seen = {};

    function pushItem(val) {
      if (val === null || val === undefined) return;
      var s = String(val).replace(/^[\s•*\-]+/, '').trim();
      if (!isMeaningfulText(s)) return;
      if (typeof transformFn === 'function') {
        s = transformFn(s);
        if (!isMeaningfulText(s)) return;
      }
      var norm = normalizeText(s);
      if (!norm || seen[norm]) return;
      seen[norm] = true;
      out.push(s);
    }

    if (Array.isArray(raw)) {
      raw.forEach(function(item) {
        if (typeof item === 'string') {
          splitRequirementTokens(item, transformFn).forEach(pushItem);
        } else if (item && typeof item === 'object') {
          pushItem(item.nombre || item.label || item.texto || item.recursos || '');
        }
      });
      return out;
    }

    if (typeof raw === 'string') {
      raw.split(/[,;\n•|]+/).forEach(pushItem);
    }
    return out;
  }

  function mergeUniqueTokens() {
    var out = [];
    var seen = {};
    for (var a = 0; a < arguments.length; a++) {
      var list = arguments[a] || [];
      for (var i = 0; i < list.length; i++) {
        var val = String(list[i] || '').trim();
        var norm = normalizeText(val);
        if (norm && !seen[norm]) {
          seen[norm] = true;
          out.push(val);
        }
      }
    }
    return out;
  }

  function safeJsonParse(raw) {
    if (!raw) return null;
    try {
      return JSON.parse(raw);
    } catch (e) {
      return null;
    }
  }

  function getCachedCarpeta(mKey) {
    if (typeof window === 'undefined') return null;
    window.__CARPETA_CACHE__ = window.__CARPETA_CACHE__ || {};
    return window.__CARPETA_CACHE__[mKey] || null;
  }

  function getSubjectPlanningBundle(mKey, data) {
    var activeCtx = (typeof window !== 'undefined' && typeof window.__getActivePlanesContext === 'function')
      ? window.__getActivePlanesContext()
      : null;

    var isCurrentActive = Boolean(activeCtx && activeCtx.activeMateriaKey === mKey);
    var storage = (typeof localStorage !== 'undefined') ? localStorage : null;
    var cachedCarpeta = getCachedCarpeta(mKey);

    // 1. Planes Teóricos
    var planesTeoricos = [];
    if (isCurrentActive && Array.isArray(activeCtx.activePlanesTeoricoList) && activeCtx.activePlanesTeoricoList.length > 0) {
      planesTeoricos = activeCtx.activePlanesTeoricoList;
    } else if (isCurrentActive && activeCtx.activePlanType !== 'PRACTICO' && Array.isArray(activeCtx.activePlanesList) && activeCtx.activePlanesList.length > 0) {
      planesTeoricos = activeCtx.activePlanesList;
    } else if (storage) {
      var rawTeo = storage.getItem('sisa_saved_planes_teorico_' + mKey) || storage.getItem('sisa_saved_planes_' + mKey);
      var parsedTeo = safeJsonParse(rawTeo);
      if (Array.isArray(parsedTeo)) planesTeoricos = parsedTeo;
    }
    if (planesTeoricos.length === 0 && cachedCarpeta && Array.isArray(cachedCarpeta.planesTeoricos)) {
      planesTeoricos = cachedCarpeta.planesTeoricos;
    }

    // 2. Planes Prácticos
    var planesPracticos = [];
    if (isCurrentActive && Array.isArray(activeCtx.activePlanesPracticoList) && activeCtx.activePlanesPracticoList.length > 0) {
      planesPracticos = activeCtx.activePlanesPracticoList;
    } else if (isCurrentActive && activeCtx.activePlanType === 'PRACTICO' && Array.isArray(activeCtx.activePlanesList) && activeCtx.activePlanesList.length > 0) {
      planesPracticos = activeCtx.activePlanesList;
    } else if (storage) {
      var rawPra = storage.getItem('sisa_saved_planes_prac_' + mKey);
      var parsedPra = safeJsonParse(rawPra);
      if (Array.isArray(parsedPra)) {
        planesPracticos = parsedPra.map(function(p, idx) {
          var backup = safeJsonParse(storage.getItem('sisa_plan_practico_' + mKey + '_' + idx));
          return (backup && typeof backup === 'object') ? Object.assign({}, p, backup) : p;
        });
      }
    }
    if (planesPracticos.length === 0 && cachedCarpeta && Array.isArray(cachedCarpeta.planesPracticos)) {
      planesPracticos = cachedCarpeta.planesPracticos;
    }

    // 3. PAC / Cronograma Teórico (Matriz 7)
    var matriz7 = [];
    var pacTeorico = null;
    if (storage) {
      pacTeorico = safeJsonParse(storage.getItem('sisa_saved_pac_gral_' + mKey) || storage.getItem('sisa_saved_pac_' + mKey));
    }
    if ((!pacTeorico || !Array.isArray(pacTeorico.matriz7) || pacTeorico.matriz7.length === 0) && cachedCarpeta && cachedCarpeta.pacTeorico) {
      pacTeorico = cachedCarpeta.pacTeorico;
    }
    if (pacTeorico && Array.isArray(pacTeorico.matriz7)) {
      matriz7 = pacTeorico.matriz7;
    } else if (data && Array.isArray(data.matriz7)) {
      matriz7 = data.matriz7;
    }

    // 4. PAC / Cronograma Práctico (Sección 8)
    var pracMatriz = [];
    var pacPractico = null;
    if (storage) {
      pacPractico = safeJsonParse(storage.getItem('sisa_saved_pac_prac_' + mKey));
    }
    if (!pacPractico && cachedCarpeta && cachedCarpeta.pacPractico) {
      pacPractico = cachedCarpeta.pacPractico;
    }
    if (pacPractico) {
      if (Array.isArray(pacPractico.matriz7) && pacPractico.matriz7.length > 0) {
        pracMatriz = pacPractico.matriz7;
      } else if (Array.isArray(pacPractico.pacPracticas)) {
        pracMatriz = pacPractico.pacPracticas;
      }
    }

    return {
      planesTeoricos: planesTeoricos,
      planesPracticos: planesPracticos,
      matriz7: matriz7,
      pracMatriz: pracMatriz,
      pacTeorico: pacTeorico,
      pacPractico: pacPractico
    };
  }

  function matchCronogramaRowForSession(session, bundle) {
    if (!session || !bundle) return null;
    var isPrac = session.tipoClase === 'PRACTICA';
    var rows = isPrac ? (bundle.pracMatriz || []) : (bundle.matriz7 || []);
    if (!Array.isArray(rows) || rows.length === 0) return null;

    var found = rows.find(function(r) {
      if (isPrac) {
        var rSem = r.semana || r.sem || r.numero || r.nroPractica;
        return rSem && Number(rSem) === Number(session.week);
      }
      var rSes = r.nroSesion || r.sesion;
      var rWeek = r.semana || r.sem;
      if (rSes && Number(rSes) === Number(session.number)) return true;
      if (!rSes && rWeek && Number(rWeek) === Number(session.week)) return true;
      return false;
    });
    if (found) return found;

    var idx = isPrac ? (Number(session.week || 1) - 1) : (Number(session.number || 1) - 1);
    return rows[Math.max(0, idx) % rows.length] || null;
  }

  function matchPlanForSession(session, allSessions, bundle, cronRow) {
    var isPrac = session && session.tipoClase === 'PRACTICA';
    var pool = isPrac ? (bundle.planesPracticos || []) : (bundle.planesTeoricos || []);
    var planType = isPrac ? 'PRACTICO' : 'TEORICO';

    if (pool.length === 0) {
      var altPool = isPrac ? (bundle.planesTeoricos || []) : (bundle.planesPracticos || []);
      if (altPool.length > 0 && !(bundle.pacPractico && isPrac)) {
        pool = altPool;
        planType = isPrac ? 'TEORICO' : 'PRACTICO';
      }
    }

    if (pool.length === 0) {
      return { plan: null, index: -1, matchedBy: 'none', planType: planType };
    }

    var queryTopicRaw = [
      cronRow && (cronRow.actividad || cronRow.contenidoEspecifico || cronRow.tema),
      session.tema
    ].filter(Boolean).join(' ');
    var queryUnitRaw = [
      cronRow && (cronRow.unidadTematica || cronRow.titulo),
      session.unidadTematica
    ].filter(Boolean).join(' ');
    var combinedNorm = normalizeText(queryTopicRaw + ' ' + queryUnitRaw);

    if (/\b(induccion|evaluacion\s+diagnostica|examen\s+(practico|parcial|final|global)|feriado)\b/.test(combinedNorm)) {
      return { plan: null, index: -1, matchedBy: 'milestone', planType: planType };
    }

    var extractGaNum = function(txt) {
      var m = normalizeText(txt).match(/\bga\s+0*(\d+)\b/);
      return m ? String(Number(m[1])) : '';
    };
    var extractNum = function(txt, pracMode) {
      var n = normalizeText(txt);
      var re = pracMode
        ? /(?:^|\s)(?:practica|guia|p)\s*(?:n\s*)?0*(\d+)\b/
        : /\btema\s*(?:n\s*)?0*(\d+)\b/;
      var m = n.match(re);
      return m ? String(Number(m[1])) : '';
    };

    var qGa = isPrac ? extractGaNum(combinedNorm) : '';
    var qNum = extractNum(combinedNorm, isPrac);

    if (qGa) {
      for (var gIdx = 0; gIdx < pool.length; gIdx++) {
        var gp = pool[gIdx];
        var pGa = extractGaNum((gp.preparacionMateriales || '') + ' ' + (gp.tituloPractica || '') + ' ' + (gp.contenidoTema || '') + ' ' + (gp.nombreHoja || ''));
        var pP = extractNum((gp.nombreHoja || '') + ' ' + (gp.tituloPractica || ''), true);
        if (pGa === qGa || pP === qGa) {
          return { plan: gp, index: gIdx, matchedBy: 'ga', planType: planType };
        }
      }
    }

    if (qNum) {
      for (var nIdx = 0; nIdx < pool.length; nIdx++) {
        var np = pool[nIdx];
        var candNum = extractNum((np.tituloPractica || np.contenidoTema || '') + ' ' + (np.nombreHoja || ''), isPrac);
        if (candNum === qNum) {
          return { plan: np, index: nIdx, matchedBy: 'numero', planType: planType };
        }
      }
    }

    // 1. Exact date match
    for (var i = 0; i < pool.length; i++) {
      var pDate = pool[i].fechaPractica || pool[i].fecha || (pool[i].personalData && pool[i].personalData.fecha);
      if (pDate && session.fecha && String(pDate).slice(0, 10) === session.fecha) {
        return { plan: pool[i], index: i, matchedBy: 'fecha', planType: planType };
      }
    }

    // 2. Exact session number match
    for (var j = 0; j < pool.length; j++) {
      var pSes = pool[j].nroSesion || pool[j].sesionNro;
      if (pSes && session.number && Number(pSes) === Number(session.number)) {
        return { plan: pool[j], index: j, matchedBy: 'sesion', planType: planType };
      }
    }

    // 3. Week match
    for (var k = 0; k < pool.length; k++) {
      var pSem = pool[k].semana;
      if (pSem && session.week && Number(pSem) === Number(session.week)) {
        return { plan: pool[k], index: k, matchedBy: 'semana', planType: planType };
      }
    }

    // 4. Topic / Title similarity (using cronRow + session metadata)
    var sesTemaNorm = normalizeText(queryTopicRaw);
    var sesUnitNorm = normalizeText(queryUnitRaw);
    if (sesTemaNorm || sesUnitNorm) {
      for (var t = 0; t < pool.length; t++) {
        var pTopic = normalizeText(pool[t].tituloPractica || pool[t].contenidoTema || '');
        var pUnit = normalizeText(pool[t].unidadTitulo || '');
        if (pTopic && sesTemaNorm && (sesTemaNorm.indexOf(pTopic) !== -1 || pTopic.indexOf(sesTemaNorm) !== -1)) {
          return { plan: pool[t], index: t, matchedBy: 'tema', planType: planType };
        }
        if (pUnit && sesUnitNorm && (sesUnitNorm.indexOf(pUnit) !== -1 || pUnit.indexOf(sesUnitNorm) !== -1)) {
          return { plan: pool[t], index: t, matchedBy: 'tema', planType: planType };
        }
      }
    }

    if (qGa || qNum) {
      return { plan: null, index: -1, matchedBy: 'none', planType: planType };
    }

    // 5. Modality sequence index match (only within available sheet count)
    var modalitySessions = Array.isArray(allSessions)
      ? allSessions.filter(function(s) { return s.tipoClase === session.tipoClase; })
      : [];
    var modIdx = modalitySessions.findIndex(function(s) { return s.key === session.key; });
    if (modIdx < 0) modIdx = Math.max(0, Number(session.week || 1) - 1);
    if (modIdx >= 0 && modIdx < pool.length) {
      return { plan: pool[modIdx], index: modIdx, matchedBy: 'secuencia', planType: planType };
    }

    return { plan: null, index: -1, matchedBy: 'none', planType: planType };
  }

  function extractSessionRequirements(params) {
    var session = (params && params.session) || {};
    var plan = (params && params.plan) || null;
    var cronRow = (params && params.cronogramaRow) || null;
    var pacPractico = (params && params.pacPractico) || null;
    var planType = (params && params.planType) || (session.tipoClase === 'PRACTICA' ? 'PRACTICO' : 'TEORICO');

    if (!plan) {
      var cronInstrumentos = cronRow
        ? splitRequirementTokens(cronRow.instrumentoEvaluacion || cronRow.instrumento, formatInstrumentLabel)
        : [];
      var cronEvidencias = cronRow
        ? splitRequirementTokens(cronRow.evidenciaAprendizaje || cronRow.evidencias)
        : [];
      var fallbackEquipos = (session.tipoClase === 'PRACTICA' && pacPractico && pacPractico.pracEquipamiento)
        ? splitRequirementTokens(pacPractico.pracEquipamiento)
        : [];

      return {
        hasPlan: false,
        isIncomplete: true,
        planMatchedBy: 'none',
        planSheetIndex: -1,
        planType: planType,
        materiales: [],
        equipos: fallbackEquipos,
        recursos: [],
        instrumentos: mergeUniqueTokens(cronInstrumentos, cronEvidencias),
        bibliografia: [],
        actividadesResumen: '',
        ambiente: session.classroom || ''
      };
    }

    var shared = plan.sharedData || {};
    var personal = plan.personalData || {};

    // 1. Materiales previos
    var materiales = mergeUniqueTokens(
      splitRequirementTokens(plan.materialesPrevios),
      splitRequirementTokens(plan.preparacionMateriales),
      splitRequirementTokens(shared.preparacionMateriales),
      splitRequirementTokens(plan.materiales)
    );

    // 2. Equipos, herramientas o software
    var equipos = mergeUniqueTokens(
      splitRequirementTokens(plan.equipamiento),
      splitRequirementTokens(shared.equipamiento),
      splitRequirementTokens(plan.equipoEspecifico),
      splitRequirementTokens(plan.equipo),
      splitRequirementTokens(shared.equipo),
      splitRequirementTokens(plan.herramientas)
    );
    if (equipos.length === 0 && session.tipoClase === 'PRACTICA' && pacPractico && pacPractico.pracEquipamiento) {
      equipos = splitRequirementTokens(pacPractico.pracEquipamiento);
    }

    // 3. Recursos didácticos (Plan Teórico + Pasos de Desarrollo en Práctico + backend recursosDidacticos)
    var pasosList = Array.isArray(plan.pasosDesarrollo) && plan.pasosDesarrollo.length > 0
      ? plan.pasosDesarrollo
      : (Array.isArray(personal.pasosDesarrollo) ? personal.pasosDesarrollo : []);
    var pasosRecursos = [];
    pasosList.forEach(function(step) {
      if (step && step.recursos) {
        pasosRecursos = pasosRecursos.concat(splitRequirementTokens(step.recursos));
      }
    });

    var recursos = mergeUniqueTokens(
      splitRequirementTokens(plan.recursosEnsenanza),
      splitRequirementTokens(plan.recursos),
      splitRequirementTokens(plan.recursosDidacticos),
      pasosRecursos
    );

    // 4. Instrumentos de evaluación y evidencias
    var planInstForm = splitRequirementTokens(
      plan.evaluacionFormativaInstrumento || personal.evaluacionFormativaInstrumento,
      formatInstrumentLabel
    );
    var planInstSum = splitRequirementTokens(
      plan.evaluacionSumativaInstrumento || personal.evaluacionSumativaInstrumento,
      formatInstrumentLabel
    );
    var cronInst = cronRow
      ? splitRequirementTokens(cronRow.instrumentoEvaluacion || cronRow.instrumento, formatInstrumentLabel)
      : [];
    var planEvid = mergeUniqueTokens(
      splitRequirementTokens(plan.evaluacionFormativaEvidencia || personal.evaluacionFormativaEvidencia),
      splitRequirementTokens(plan.evaluacionSumativaEvidencia || personal.evaluacionSumativaEvidencia),
      cronRow ? splitRequirementTokens(cronRow.evidenciaAprendizaje || cronRow.evidencias) : []
    );
    var instrumentos = mergeUniqueTokens(planInstForm, planInstSum, cronInst);
    if (planEvid.length > 0) {
      instrumentos = mergeUniqueTokens(instrumentos, planEvid.map(function(ev) {
        return 'Evidencia: ' + ev;
      }));
    }

    // 5. Bibliografía
    var bibliografia = [];
    if (Array.isArray(plan.referenciasBibliograficas)) {
      plan.referenciasBibliograficas.forEach(function(ref) {
        if (!ref || !isMeaningfulText(ref.texto)) return;
        var pages = '';
        if (ref.pagDesde && ref.pagHasta) {
          pages = ' (págs. ' + ref.pagDesde + '-' + ref.pagHasta + ')';
        } else if (ref.pagDesde) {
          pages = ' (pág. ' + ref.pagDesde + ')';
        }
        bibliografia.push(String(ref.texto).trim() + pages);
      });
    }

    // 6. Actividades / secuencia clave
    var actCandidates = [];
    if (isMeaningfulText(plan.tituloPractica)) actCandidates.push(plan.tituloPractica.trim());
    if (isMeaningfulText(plan.estrategiaEnsenanza)) actCandidates.push(plan.estrategiaEnsenanza.trim());
    if (Array.isArray(plan.momentos) && plan.momentos.length > 0 && actCandidates.length === 0) {
      var cuerpo = plan.momentos.find(function(m) {
        return m.tipoMomento === 'CUERPO' || m.tipoMomento === 'DESARROLLO';
      }) || plan.momentos[0];
      if (cuerpo && isMeaningfulText(cuerpo.actividadesDocente)) {
        actCandidates.push(cuerpo.actividadesDocente.trim());
      }
    }
    var actividadesResumen = actCandidates.length > 0 ? actCandidates[0] : '';
    if (actividadesResumen.length > 150) {
      actividadesResumen = actividadesResumen.slice(0, 147).trim() + '...';
    }

    var totalBringCount = materiales.length + equipos.length + recursos.length;
    var hasAnyDetails = totalBringCount > 0 || instrumentos.length > 0 || bibliografia.length > 0;

    return {
      hasPlan: true,
      isIncomplete: totalBringCount === 0,
      hasAnyDetails: hasAnyDetails,
      planMatchedBy: (params && params.matchedBy) || 'secuencia',
      planSheetIndex: (params && typeof params.sheetIndex === 'number') ? params.sheetIndex : 0,
      planType: planType,
      materiales: materiales,
      equipos: equipos,
      recursos: recursos,
      instrumentos: instrumentos,
      bibliografia: bibliografia,
      actividadesResumen: actividadesResumen,
      ambiente: (isMeaningfulText(plan.ambiente) ? plan.ambiente : (isMeaningfulText(personal.ambiente) ? personal.ambiente : session.classroom)) || ''
    };
  }

  function computeNextWeeklySlotFallback(data, existingSessions, nowDate) {
    var now = nowDate instanceof Date ? nowDate : new Date();
    var nowHHMM = getLocalTimeHHMM(now);
    var slots = [];

    var groups = (data && Array.isArray(data.groups)) ? data.groups : [];
    groups.forEach(function(g) {
      var cTypeRaw = String(g.classType || 'TA').toUpperCase();
      var isTeo = cTypeRaw.indexOf('T') === 0 || cTypeRaw.indexOf('TEO') !== -1;
      var tipoClase = isTeo ? 'TEORICA' : 'PRACTICA';
      var comision = g.name || (isTeo ? 'TA-01' : 'PL-01');
      var sList = Array.isArray(g.schedules) ? g.schedules : [];
      sList.forEach(function(s) {
        var d = String(s.day || 'LU').toUpperCase();
        var info = DAY_MAP[d] || DAY_MAP.LU;
        slots.push({
          dayCode: d,
          dayInfo: info,
          startTime: s.startTime || '08:00',
          endTime: s.endTime || '10:15',
          classroom: s.classroom || g.classroom || (isTeo ? 'Aula asignada' : 'Laboratorio'),
          tipoClase: tipoClase,
          comision: comision
        });
      });
    });

    if (slots.length === 0 && data && Array.isArray(data.groupedSchedules)) {
      data.groupedSchedules.forEach(function(s) {
        var d = String(s.day || 'LU').toUpperCase();
        var info = DAY_MAP[d] || DAY_MAP.LU;
        var grpName = (s.groups && s.groups[0]) || 'TA-01';
        var isTeo = grpName.indexOf('T') === 0 || grpName.indexOf('TA') !== -1;
        slots.push({
          dayCode: d,
          dayInfo: info,
          startTime: s.start || '08:00',
          endTime: s.end || '10:15',
          classroom: s.classroom || (isTeo ? 'Aula asignada' : 'Laboratorio'),
          tipoClase: isTeo ? 'TEORICA' : 'PRACTICA',
          comision: grpName
        });
      });
    }

    if (slots.length === 0) return null;

    var bestSlot = null;
    var bestIso = null;
    var currentJsDay = now.getDay();

    slots.forEach(function(slot) {
      var delta = (slot.dayInfo.jsDay - currentJsDay + 7) % 7;
      if (delta === 0 && (slot.endTime || '23:59') <= nowHHMM) {
        delta = 7;
      }
      var candDate = new Date(now.getFullYear(), now.getMonth(), now.getDate() + delta);
      var iso = getLocalDateIso(candDate);
      if (!bestIso || iso < bestIso || (iso === bestIso && slot.startTime < bestSlot.startTime)) {
        bestIso = iso;
        bestSlot = slot;
      }
    });

    if (!bestSlot || !bestIso) return null;

    var refTemplate = (existingSessions && existingSessions.length > 0)
      ? existingSessions.find(function(s) { return s.tipoClase === bestSlot.tipoClase; }) || existingSessions[0]
      : null;

    return {
      number: refTemplate ? refTemplate.number : 1,
      week: refTemplate ? refTemplate.week : 1,
      fecha: bestIso,
      dateFormatted: formatDateShortEs(bestIso),
      dayName: bestSlot.dayInfo.name,
      startTime: bestSlot.startTime,
      endTime: bestSlot.endTime,
      tipoClase: bestSlot.tipoClase,
      comision: bestSlot.comision,
      classroom: bestSlot.classroom,
      unidadTematica: refTemplate ? refTemplate.unidadTematica : 'Unidad Temática Curricular',
      tema: refTemplate ? refTemplate.tema : 'Sesión programada según horario SEA',
      key: bestIso + '_' + bestSlot.tipoClase + '_' + bestSlot.comision
    };
  }

  function resolveNextSessionForSubject(mKey, data, options) {
    var opts = options || {};
    var now = opts.now instanceof Date ? opts.now : new Date();
    var todayIso = getLocalDateIso(now);
    var nowHHMM = getLocalTimeHHMM(now);

    var buildSessions = opts.buildSessionsFn ||
      (typeof window !== 'undefined' && typeof window.buildCourseSessionsFromSea === 'function'
        ? window.buildCourseSessionsFromSea
        : null);

    var sessions = Array.isArray(opts.sessions)
      ? opts.sessions
      : (buildSessions ? buildSessions(data, mKey) : []);

    var bundle = opts.bundle || getSubjectPlanningBundle(mKey, data);
    var nextSes = null;
    var followingMode = 'upcoming';

    if (opts.afterSession && opts.afterSession.key) {
      var curIdx = sessions.findIndex(function(s) { return s.key === opts.afterSession.key; });
      if (curIdx >= 0 && opts.afterSession.fecha >= todayIso && curIdx + 1 < sessions.length) {
        nextSes = sessions[curIdx + 1];
        followingMode = 'after_selected';
      }
    }

    if (!nextSes && sessions.length > 0) {
      nextSes = sessions.find(function(s) {
        if (!s.fecha) return false;
        if (s.fecha > todayIso) return true;
        if (s.fecha === todayIso) {
          return (s.endTime || '23:59') > nowHHMM;
        }
        return false;
      }) || null;
    }

    if (!nextSes) {
      nextSes = computeNextWeeklySlotFallback(data, sessions, now);
    }

    if (!nextSes) return null;

    var cronRow = matchCronogramaRowForSession(nextSes, bundle);
    var planMatch = matchPlanForSession(nextSes, sessions, bundle, cronRow);
    var reqs = extractSessionRequirements({
      session: nextSes,
      plan: planMatch.plan,
      matchedBy: planMatch.matchedBy,
      sheetIndex: planMatch.index,
      planType: planMatch.planType,
      cronogramaRow: cronRow,
      pacPractico: bundle.pacPractico
    });

    // Enrich topic/unit from cronogramaRow if session had generic label
    var resolvedUnidad = nextSes.unidadTematica || '';
    var resolvedTema = nextSes.tema || '';
    if (cronRow) {
      if (isMeaningfulText(cronRow.unidadTematica || cronRow.titulo)) {
        resolvedUnidad = (cronRow.unidadTematica || cronRow.titulo).trim();
      }
      var cronTema = (cronRow.contenidoEspecifico || cronRow.actividad || cronRow.tema || '').trim();
      if (isMeaningfulText(cronTema)) {
        resolvedTema = cronTema;
      }
    }
    if (planMatch.plan) {
      var planTema = (planMatch.plan.tituloPractica || planMatch.plan.contenidoTema || '').trim();
      if (isMeaningfulText(planTema) && (!resolvedTema || resolvedTema.indexOf('Sesión') === 0)) {
        resolvedTema = planTema;
      }
      if (isMeaningfulText(planMatch.plan.unidadTitulo) && (!resolvedUnidad || resolvedUnidad === 'Unidad Temática Curricular')) {
        resolvedUnidad = planMatch.plan.unidadTitulo.trim();
      }
    }

    return {
      materiaKey: mKey,
      codigo: (data && data.codigo) || mKey,
      nombre: (data && data.nombre) || 'Asignatura',
      carrera: (data && data.carrera) || '',
      session: Object.assign({}, nextSes, {
        unidadTematica: resolvedUnidad,
        tema: resolvedTema
      }),
      relativeLabel: computeRelativeDayLabel(nextSes.fecha, nextSes.startTime, now),
      followingMode: followingMode,
      requirements: reqs,
      cronogramaRow: cronRow
    };
  }

  function resolveGlobalNextSessionForTeacher(materiasMap, options) {
    if (!materiasMap || typeof materiasMap !== 'object') return null;
    var keys = Object.keys(materiasMap);
    if (keys.length === 0) return null;

    var candidates = [];
    keys.forEach(function(mKey) {
      var res = resolveNextSessionForSubject(mKey, materiasMap[mKey], options);
      if (res && res.session) {
        candidates.push(res);
      }
    });

    if (candidates.length === 0) return null;

    candidates.sort(function(a, b) {
      var fa = a.session.fecha || '9999-99-99';
      var fb = b.session.fecha || '9999-99-99';
      if (fa !== fb) return fa < fb ? -1 : 1;
      var ta = a.session.startTime || '23:59';
      var tb = b.session.startTime || '23:59';
      return ta < tb ? -1 : (ta > tb ? 1 : 0);
    });

    return {
      primary: candidates[0],
      allUpcoming: candidates
    };
  }

  function getChecklistStateMap(sessionKey) {
    if (typeof localStorage === 'undefined' || !sessionKey) return {};
    var parsed = safeJsonParse(localStorage.getItem('sisa_prep_checklist_' + sessionKey));
    return (parsed && typeof parsed === 'object') ? parsed : {};
  }

  function toggleNextSessionChecklistItem(sessionKey, itemKey, checked, checkboxEl) {
    if (typeof localStorage !== 'undefined' && sessionKey && itemKey) {
      var map = getChecklistStateMap(sessionKey);
      if (checked) {
        map[itemKey] = true;
      } else {
        delete map[itemKey];
      }
      try {
        localStorage.setItem('sisa_prep_checklist_' + sessionKey, JSON.stringify(map));
      } catch (e) {}
    }
    if (checkboxEl && checkboxEl.nextElementSibling) {
      if (checked) {
        checkboxEl.nextElementSibling.classList.add('line-through', 'opacity-60');
      } else {
        checkboxEl.nextElementSibling.classList.remove('line-through', 'opacity-60');
      }
    }
  }

  function toggleNextSessionPrep(btnEl) {
    if (!btnEl || typeof btnEl.closest !== 'function') return;
    var card = btnEl.closest('[data-next-session-card]');
    if (!card) return;
    var panel = card.querySelector('[data-prep-panel]');
    if (!panel) return;
    var isHidden = panel.classList.contains('hidden');
    if (isHidden) {
      panel.classList.remove('hidden');
      btnEl.setAttribute('aria-expanded', 'true');
    } else {
      panel.classList.add('hidden');
      btnEl.setAttribute('aria-expanded', 'false');
    }
    var chevron = btnEl.querySelector('[data-prep-chevron]');
    if (chevron) {
      chevron.textContent = isHidden ? '▴' : '▾';
    }
  }

  function renderCategoryBlock(title, iconName, iconColorClass, items, sessionKey, catPrefix) {
    if (!items || items.length === 0) return '';
    var checkedMap = getChecklistStateMap(sessionKey);

    var itemsHtml = items.map(function(txt, idx) {
      var itemKey = catPrefix + '_' + idx;
      var isChecked = Boolean(checkedMap[itemKey]);
      return (
        '<label class="flex items-start gap-2 px-2.5 py-1.5 rounded-md bg-[var(--sp-bg)] border border-[var(--sp-border)] text-xs cursor-pointer hover:border-[var(--sp-purple)] transition-colors select-none">' +
          '<input type="checkbox" ' + (isChecked ? 'checked ' : '') +
            'onchange="window.toggleNextSessionChecklistItem(\'' + escapeHtml(sessionKey) + '\', \'' + escapeHtml(itemKey) + '\', this.checked, this)" ' +
            'class="mt-0.5 w-3.5 h-3.5 rounded accent-[var(--sp-purple)] border-[var(--sp-border-strong)] cursor-pointer flex-shrink-0">' +
          '<span class="leading-snug text-[var(--sp-ink-2)] ' + (isChecked ? 'line-through opacity-60' : '') + '">' + escapeHtml(txt) + '</span>' +
        '</label>'
      );
    }).join('');

    return (
      '<div class="p-3 rounded-lg bg-[var(--sp-surface)] border border-[var(--sp-border)] space-y-2">' +
        '<div class="flex items-center justify-between gap-2">' +
          '<span class="text-[11px] font-semibold uppercase tracking-wider flex items-center gap-1.5 text-[var(--sp-ink-2)]">' +
            '<i data-lucide="' + iconName + '" class="w-3.5 h-3.5 flex-shrink-0 ' + (iconColorClass || 'text-[var(--sp-purple)]') + '"></i>' +
            '<span>' + escapeHtml(title) + '</span>' +
          '</span>' +
          '<span class="sp-pill sp-pill--ghost font-mono">' + items.length + '</span>' +
        '</div>' +
        '<div class="space-y-1.5">' + itemsHtml + '</div>' +
      '</div>'
    );
  }

  function buildNextSessionCardHtml(resolved, options) {
    if (!resolved || !resolved.session) return '';
    var opts = options || {};
    var variant = opts.variant || 'dashboard';
    var allUpcoming = Array.isArray(opts.allUpcoming) ? opts.allUpcoming : [];
    var s = resolved.session;
    var req = resolved.requirements || {};
    var isPrac = s.tipoClase === 'PRACTICA';
    var sessionKey = s.key || (resolved.materiaKey + '_' + s.fecha);
    var planTypeArg = escapeHtml(req.planType || 'TEORICO');
    var planIdxArg = (typeof req.planSheetIndex === 'number' ? req.planSheetIndex : 0);

    var typeBadge = isPrac
      ? '<span class="sp-pill sp-pill--teal">Práctica / Lab (' + escapeHtml(s.comision || 'PL-01') + ')</span>'
      : '<span class="sp-pill sp-pill--ghost">Teórica (' + escapeHtml(s.comision || 'TA-01') + ')</span>';

    var matCount = Array.isArray(req.materiales) ? req.materiales.length : 0;
    var eqCount = Array.isArray(req.equipos) ? req.equipos.length : 0;
    var recCount = Array.isArray(req.recursos) ? req.recursos.length : 0;
    var instCount = Array.isArray(req.instrumentos) ? req.instrumentos.length : 0;
    var totalElementsCount = matCount + eqCount + recCount + instCount;
    var countLabel = totalElementsCount + (totalElementsCount === 1 ? ' elemento por llevar' : ' elementos por llevar');

    var catBlocks = [];
    catBlocks.push(renderCategoryBlock('Materiales y preparación', 'package-check', 'text-[var(--sp-warning)]', req.materiales, sessionKey, 'mat'));
    catBlocks.push(renderCategoryBlock('Equipos y software', 'cpu', 'text-[var(--sp-purple)]', req.equipos, sessionKey, 'eq'));
    catBlocks.push(renderCategoryBlock('Recursos didácticos', 'presentation', 'text-[var(--sp-teal)]', req.recursos, sessionKey, 'rec'));
    catBlocks.push(renderCategoryBlock('Instrumentos y evidencias', 'clipboard-check', 'text-[var(--sp-success)]', req.instrumentos, sessionKey, 'inst'));

    var activeBlocks = catBlocks.filter(Boolean);
    var gridColsClass = activeBlocks.length >= 4
      ? 'lg:grid-cols-4'
      : (activeBlocks.length === 3 ? 'lg:grid-cols-3' : (activeBlocks.length === 2 ? 'lg:grid-cols-2' : 'lg:grid-cols-1'));

    var metaFooterParts = [];
    if (req.bibliografia && req.bibliografia.length > 0) {
      metaFooterParts.push(
        '<span class="inline-flex items-center gap-1.5 text-[11px] text-[var(--sp-ink-3)]">' +
          '<i data-lucide="book-open" class="w-3.5 h-3.5 text-[var(--sp-teal)] flex-shrink-0"></i>' +
          '<span><strong class="text-[var(--sp-ink-2)]">Bibliografía:</strong> ' + escapeHtml(req.bibliografia.join(' • ')) + '</span>' +
        '</span>'
      );
    }
    if (req.actividadesResumen) {
      metaFooterParts.push(
        '<span class="inline-flex items-center gap-1.5 text-[11px] text-[var(--sp-ink-3)]">' +
          '<i data-lucide="list-checks" class="w-3.5 h-3.5 text-[var(--sp-purple)] flex-shrink-0"></i>' +
          '<span><strong class="text-[var(--sp-ink-2)]">Actividad prevista:</strong> ' + escapeHtml(req.actividadesResumen) + '</span>' +
        '</span>'
      );
    }

    var hasPrepContent = activeBlocks.length > 0 || metaFooterParts.length > 0;
    var prepPanelHtml = '';
    if (hasPrepContent) {
      prepPanelHtml = (
        '<div data-prep-panel class="hidden border-t border-[var(--sp-border)] bg-[var(--sp-bg)] p-4 space-y-3">' +
          (activeBlocks.length > 0
            ? '<div class="grid grid-cols-1 md:grid-cols-2 ' + gridColsClass + ' gap-3">' + activeBlocks.join('') + '</div>'
            : '') +
          (metaFooterParts.length > 0
            ? '<div class="flex flex-col sm:flex-row sm:items-center justify-between gap-2 pt-2 border-t border-[var(--sp-border)]">' + metaFooterParts.join('') + '</div>'
            : '') +
        '</div>'
      );
    }

    var incompletePromptHtml = '';
    if (req.isIncomplete) {
      var fallbackMsg = !req.hasPlan
        ? 'El Plan de Clase (Doc. 4) para esta sesión aún no ha sido registrado o completado.'
        : 'El Plan de Clase de esta sesión aún no especifica materiales, recursos ni equipamiento por llevar.';
      incompletePromptHtml = (
        '<div class="px-4 py-2.5 bg-[var(--sp-warning-soft)] border-t border-[var(--sp-border)] flex flex-col sm:flex-row sm:items-center justify-between gap-2 text-xs">' +
          '<div class="flex items-center gap-2 min-w-0 text-[var(--sp-ink)]">' +
            '<i data-lucide="alert-circle" class="w-4 h-4 text-[var(--sp-warning)] flex-shrink-0"></i>' +
            '<span class="truncate sm:whitespace-normal font-medium">' + escapeHtml(fallbackMsg) + '</span>' +
          '</div>' +
          '<button type="button" onclick="window.openNextSessionPlan(\'' + escapeHtml(resolved.materiaKey) + '\', \'' + planTypeArg + '\', ' + planIdxArg + ')" ' +
            'class="sp-btn sp-btn--secondary sp-btn--sm flex-shrink-0 self-start sm:self-center">' +
            '<i data-lucide="file-edit" class="w-3.5 h-3.5"></i>' +
            '<span>Completar Plan de Clase</span>' +
          '</button>' +
        '</div>'
      );
    }

    var togglePrepBtnHtml = hasPrepContent
      ? (
        '<button type="button" onclick="window.toggleNextSessionPrep(this)" aria-expanded="false" ' +
          'class="sp-btn sp-btn--ghost sp-btn--sm">' +
          '<span>Ver lista de preparación</span>' +
          '<span data-prep-chevron aria-hidden="true">▾</span>' +
        '</button>'
      )
      : '';

    var timeAndRoom = escapeHtml(s.dayName || '') + ' ' +
      escapeHtml(s.dateFormatted || formatDateShortEs(s.fecha)) + ' · ' +
      escapeHtml(s.startTime || '--:--') + '–' + escapeHtml(s.endTime || '--:--') + ' · ' +
      escapeHtml(req.ambiente || s.classroom || 'Por confirmar');

    if (variant === 'carpeta') {
      return (
        '<div data-next-session-card="1" class="rounded-xl bg-[var(--sp-surface)] border border-[var(--sp-border)] border-l-[3px] border-l-[var(--sp-purple)] overflow-hidden">' +
          '<div class="px-4 py-2.5 flex flex-col md:flex-row md:items-center justify-between gap-2.5">' +
            '<div class="flex items-center gap-2 flex-wrap min-w-0">' +
              '<i data-lucide="calendar-clock" class="w-4 h-4 text-[var(--sp-purple)] flex-shrink-0"></i>' +
              '<span class="text-xs font-semibold text-[var(--sp-ink)]">Próxima sesión:</span>' +
              '<span class="sp-pill sp-pill--purple">' + escapeHtml(resolved.relativeLabel) + '</span>' +
              '<span class="text-xs text-[var(--sp-ink-2)]">' + timeAndRoom + '</span>' +
              '<span class="sp-pill sp-pill--ghost">' + escapeHtml(countLabel) + '</span>' +
            '</div>' +
            '<div class="flex items-center gap-2 flex-wrap flex-shrink-0">' +
              togglePrepBtnHtml +
              '<button type="button" onclick="window.openNextSessionPlan(\'' + escapeHtml(resolved.materiaKey) + '\', \'' + planTypeArg + '\', ' + planIdxArg + ')" ' +
                'class="text-xs font-medium text-[var(--sp-purple-dark)] hover:underline px-2 py-1 cursor-pointer bg-transparent border-0">' +
                'Editar plan' +
              '</button>' +
            '</div>' +
          '</div>' +
          incompletePromptHtml +
          prepPanelHtml +
        '</div>'
      );
    }

    var switcherHtml = '';
    if (allUpcoming.length > 1) {
      var optionsHtml = allUpcoming.map(function(cand) {
        var isCurrent = cand.materiaKey === resolved.materiaKey;
        return (
          '<option value="' + escapeHtml(cand.materiaKey) + '"' + (isCurrent ? ' selected' : '') + '>' +
            escapeHtml(cand.codigo + ' · ' + cand.nombre + ' (' + cand.relativeLabel + ')') +
          '</option>'
        );
      }).join('');
      switcherHtml = (
        '<select aria-label="Seleccionar asignatura para próxima sesión" ' +
          'onchange="window.selectDashboardReminderMateria(this.value)" ' +
          'class="rounded-md border border-[var(--sp-border)] bg-[var(--sp-surface-2)] text-[var(--sp-ink-2)] text-xs font-medium px-2 py-1 max-w-[230px] cursor-pointer">' +
          optionsHtml +
        '</select>'
      );
    }

    return (
      '<div data-next-session-card="1" class="rounded-xl bg-[var(--sp-surface)] border border-[var(--sp-border)] border-l-[3px] border-l-[var(--sp-purple)] overflow-hidden">' +
        '<div class="px-4 py-3.5 flex flex-col lg:flex-row lg:items-center justify-between gap-3">' +
          '<div class="space-y-1 min-w-0">' +
            '<div class="flex items-center gap-2 flex-wrap">' +
              '<span class="text-[11px] font-semibold uppercase tracking-wider text-[var(--sp-ink-3)]">Recordatorio para tu próxima sesión</span>' +
              '<span class="sp-pill sp-pill--purple">' + escapeHtml(resolved.relativeLabel) + '</span>' +
              typeBadge +
              '<span class="sp-pill sp-pill--ghost">' + escapeHtml(countLabel) + '</span>' +
            '</div>' +
            '<div class="flex items-center gap-2 flex-wrap text-sm">' +
              '<span class="font-mono text-xs font-semibold px-1.5 py-0.5 rounded bg-[var(--sp-surface-2)] border border-[var(--sp-border)] text-[var(--sp-purple-dark)]">' + escapeHtml(resolved.codigo) + '</span>' +
              '<span class="font-semibold text-[var(--sp-ink)]">' + escapeHtml(resolved.nombre) + '</span>' +
              '<span class="text-xs text-[var(--sp-ink-3)]">· ' + timeAndRoom + '</span>' +
              switcherHtml +
            '</div>' +
          '</div>' +
          '<div class="flex items-center gap-2 flex-wrap flex-shrink-0">' +
            togglePrepBtnHtml +
            '<button type="button" onclick="window.openNextSessionPlan(\'' + escapeHtml(resolved.materiaKey) + '\', \'' + planTypeArg + '\', ' + planIdxArg + ')" ' +
              'class="text-xs font-medium text-[var(--sp-purple-dark)] hover:underline px-2 py-1 cursor-pointer bg-transparent border-0">' +
              'Ver plan' +
            '</button>' +
            '<button type="button" onclick="window.openNextSessionAttendance(\'' + escapeHtml(resolved.materiaKey) + '\')" ' +
              'class="sp-btn sp-btn--primary sp-btn--sm">' +
              '<span>Ir a lista y control</span>' +
              '<i data-lucide="arrow-right" class="w-3.5 h-3.5"></i>' +
            '</button>' +
          '</div>' +
        '</div>' +
        incompletePromptHtml +
        prepPanelHtml +
      '</div>'
    );
  }

  function hasAnyLocalPlanningForMateria(mKey) {
    if (typeof localStorage === 'undefined' || !mKey) return false;
    return Boolean(
      localStorage.getItem('sisa_saved_planes_teorico_' + mKey) ||
      localStorage.getItem('sisa_saved_planes_' + mKey) ||
      localStorage.getItem('sisa_saved_planes_prac_' + mKey)
    );
  }

  function ensureSubjectCarpetaHydrated(mKey, data, onDone) {
    if (typeof window === 'undefined' || typeof fetch !== 'function' || !mKey || !data) return;
    window.__CARPETA_CACHE__ = window.__CARPETA_CACHE__ || {};
    window.__CARPETA_INFLIGHT__ = window.__CARPETA_INFLIGHT__ || {};

    if (window.__CARPETA_CACHE__[mKey] || hasAnyLocalPlanningForMateria(mKey)) {
      return;
    }
    if (window.__CARPETA_INFLIGHT__[mKey]) return;

    var codigo = data.codigo || '';
    var nombre = data.nombre || '';
    if (!codigo && !nombre) return;

    var headers = (typeof window.getAuthHeaders === 'function') ? window.getAuthHeaders() : {};
    var token = (typeof window.getAuthToken === 'function') ? window.getAuthToken() : (typeof localStorage !== 'undefined' ? localStorage.getItem('scu_access_token') : '');
    if (!token || token === 'demo_token') return;
    if (!headers.Authorization) headers.Authorization = 'Bearer ' + token;

    var curDoc = (typeof window.resolveCurrentDocente === 'function') ? window.resolveCurrentDocente() : null;
    var params = new URLSearchParams();
    if (codigo) params.set('codigo', codigo);
    if (nombre) params.set('nombre', nombre);
    if (curDoc && curDoc.ci) params.set('docenteCi', curDoc.ci);

    window.__CARPETA_INFLIGHT__[mKey] = true;
    fetch('/api/v1/planificaciones/carpeta?' + params.toString(), { headers: headers })
      .then(function(res) { return res.ok ? res.json() : null; })
      .then(function(payload) {
        var bundle = payload && (payload.data || payload);
        if (bundle && bundle.found) {
          window.__CARPETA_CACHE__[mKey] = bundle;
          if (typeof localStorage !== 'undefined') {
            if (Array.isArray(bundle.planesTeoricos) && bundle.planesTeoricos.length > 0 && !localStorage.getItem('sisa_saved_planes_teorico_' + mKey)) {
              localStorage.setItem('sisa_saved_planes_teorico_' + mKey, JSON.stringify(bundle.planesTeoricos));
            }
            if (Array.isArray(bundle.planesPracticos) && bundle.planesPracticos.length > 0 && !localStorage.getItem('sisa_saved_planes_prac_' + mKey)) {
              localStorage.setItem('sisa_saved_planes_prac_' + mKey, JSON.stringify(bundle.planesPracticos));
            }
            if (bundle.pacTeorico && Array.isArray(bundle.pacTeorico.matriz7) && bundle.pacTeorico.matriz7.length > 0 && !localStorage.getItem('sisa_saved_pac_gral_' + mKey)) {
              localStorage.setItem('sisa_saved_pac_gral_' + mKey, JSON.stringify(bundle.pacTeorico));
            }
            if (bundle.pacPractico && !localStorage.getItem('sisa_saved_pac_prac_' + mKey)) {
              localStorage.setItem('sisa_saved_pac_prac_' + mKey, JSON.stringify(bundle.pacPractico));
            }
          }
          if (typeof onDone === 'function') onDone();
        }
      })
      .catch(function() {})
      .finally(function() {
        delete window.__CARPETA_INFLIGHT__[mKey];
      });
  }

  function selectDashboardReminderMateria(mKey) {
    if (typeof window !== 'undefined') {
      window.__SELECTED_DASH_REMINDER_MKEY__ = mKey;
      refreshDocenteNextSessionAlerts();
    }
  }

  function refreshDocenteNextSessionAlerts() {
    if (typeof document === 'undefined' || typeof window === 'undefined') return;
    var container = document.getElementById('docente-dash-next-session-container');
    if (!container) return;

    var materiasMap = (typeof window.__getMateriasDataMap === 'function') ? window.__getMateriasDataMap() : null;
    if (!materiasMap || Object.keys(materiasMap).length === 0) {
      container.classList.add('hidden');
      container.innerHTML = '';
      return;
    }

    var globalRes = resolveGlobalNextSessionForTeacher(materiasMap);
    if (!globalRes || !globalRes.primary) {
      container.classList.add('hidden');
      container.innerHTML = '';
      return;
    }

    var selectedKey = window.__SELECTED_DASH_REMINDER_MKEY__;
    var chosen = (selectedKey && globalRes.allUpcoming.find(function(c) { return c.materiaKey === selectedKey; })) || globalRes.primary;

    // Trigger background hydration from backend if needed for upcoming subjects
    globalRes.allUpcoming.slice(0, 3).forEach(function(cand) {
      ensureSubjectCarpetaHydrated(cand.materiaKey, materiasMap[cand.materiaKey], function() {
        refreshDocenteNextSessionAlerts();
      });
    });

    container.innerHTML = buildNextSessionCardHtml(chosen, {
      variant: 'dashboard',
      allUpcoming: globalRes.allUpcoming
    });
    container.classList.remove('hidden');
    if (window.lucide && typeof window.lucide.createIcons === 'function') {
      window.lucide.createIcons();
    }
  }

  function refreshCarpetaNextSessionAlert(activeSes) {
    if (typeof document === 'undefined' || typeof window === 'undefined') return;
    var container = document.getElementById('view1-next-session-container');
    if (!container) return;

    var materiasMap = (typeof window.__getMateriasDataMap === 'function') ? window.__getMateriasDataMap() : null;
    var activeCtx = (typeof window.__getActivePlanesContext === 'function') ? window.__getActivePlanesContext() : null;
    var mKey = (activeCtx && activeCtx.activeMateriaKey) || (typeof localStorage !== 'undefined' ? localStorage.getItem('sisa_active_materia_key') : '');
    if (!materiasMap || !mKey || !materiasMap[mKey]) {
      container.classList.add('hidden');
      container.innerHTML = '';
      return;
    }

    var sessions = (activeCtx && Array.isArray(activeCtx.courseOfficialSessions) && activeCtx.courseOfficialSessions.length > 0)
      ? activeCtx.courseOfficialSessions
      : undefined;

    var resolved = resolveNextSessionForSubject(mKey, materiasMap[mKey], {
      afterSession: activeSes || null,
      sessions: sessions
    });

    if (!resolved) {
      container.classList.add('hidden');
      container.innerHTML = '';
      return;
    }

    ensureSubjectCarpetaHydrated(mKey, materiasMap[mKey], function() {
      refreshCarpetaNextSessionAlert(activeSes);
    });

    container.innerHTML = buildNextSessionCardHtml(resolved, { variant: 'carpeta' });
    container.classList.remove('hidden');
    if (window.lucide && typeof window.lucide.createIcons === 'function') {
      window.lucide.createIcons();
    }
  }

  function refreshNextSessionReminders(activeSes) {
    refreshDocenteNextSessionAlerts();
    refreshCarpetaNextSessionAlert(activeSes);
  }

  function openNextSessionPlan(mKey, planType, sheetIndex) {
    if (typeof window === 'undefined') return;
    var activeCtx = (typeof window.__getActivePlanesContext === 'function') ? window.__getActivePlanesContext() : null;
    var currentKey = activeCtx ? activeCtx.activeMateriaKey : '';

    if (mKey && mKey !== currentKey && typeof window.selectDocenteMateria === 'function') {
      window.selectDocenteMateria(mKey);
    }
    if (typeof window.switchView === 'function') {
      window.switchView('view1');
    }
    if (typeof window.switchDocMainTab === 'function') {
      window.switchDocMainTab('tab-cronograma-planes');
    }

    setTimeout(function() {
      var targetType = (planType === 'PRACTICO') ? 'PRACTICO' : 'TEORICO';
      if (typeof window.switchPlanModalityView === 'function') {
        window.switchPlanModalityView(targetType);
      }
      if (typeof sheetIndex === 'number' && sheetIndex >= 0 && typeof window.selectPlanSheet === 'function') {
        window.selectPlanSheet(sheetIndex);
      }
      setTimeout(function() {
        var focusId = (targetType === 'PRACTICO') ? 'plan-prac-materiales-previos' : 'plan-est-recursos';
        var el = document.getElementById(focusId);
        if (el && typeof el.scrollIntoView === 'function') {
          el.scrollIntoView({ behavior: 'smooth', block: 'center' });
          if (typeof el.focus === 'function') el.focus();
        }
      }, 120);
    }, 80);
  }

  function openNextSessionAttendance(mKey) {
    if (typeof window === 'undefined') return;
    var activeCtx = (typeof window.__getActivePlanesContext === 'function') ? window.__getActivePlanesContext() : null;
    var currentKey = activeCtx ? activeCtx.activeMateriaKey : '';

    if (mKey && mKey !== currentKey && typeof window.selectDocenteMateria === 'function') {
      window.selectDocenteMateria(mKey);
    }
    if (typeof window.switchView === 'function') {
      window.switchView('view1');
    }
    if (typeof window.switchDocMainTab === 'function') {
      window.switchDocMainTab('tab-asistencia');
    }
  }

  function collectPlanRecursosDidacticos(plan) {
    if (!plan || typeof plan !== 'object') return [];
    var shared = plan.sharedData || {};
    var personal = plan.personalData || {};
    var pasosList = Array.isArray(plan.pasosDesarrollo) && plan.pasosDesarrollo.length > 0
      ? plan.pasosDesarrollo
      : (Array.isArray(personal.pasosDesarrollo) ? personal.pasosDesarrollo : []);
    var pasosRecursos = [];
    pasosList.forEach(function(step) {
      if (step && step.recursos) {
        pasosRecursos = pasosRecursos.concat(splitRequirementTokens(step.recursos));
      }
    });

    return mergeUniqueTokens(
      splitRequirementTokens(plan.recursosEnsenanza),
      splitRequirementTokens(plan.materialesPrevios || plan.preparacionMateriales || shared.preparacionMateriales),
      splitRequirementTokens(plan.equipamiento || shared.equipamiento),
      splitRequirementTokens(plan.equipoEspecifico || plan.equipo || shared.equipo),
      splitRequirementTokens(plan.recursosDidacticos),
      pasosRecursos
    );
  }

  return {
    getLocalDateIso: getLocalDateIso,
    getLocalTimeHHMM: getLocalTimeHHMM,
    formatDateShortEs: formatDateShortEs,
    computeRelativeDayLabel: computeRelativeDayLabel,
    splitRequirementTokens: splitRequirementTokens,
    formatInstrumentLabel: formatInstrumentLabel,
    extractSessionRequirements: extractSessionRequirements,
    matchCronogramaRowForSession: matchCronogramaRowForSession,
    matchPlanForSession: matchPlanForSession,
    computeNextWeeklySlotFallback: computeNextWeeklySlotFallback,
    resolveNextSessionForSubject: resolveNextSessionForSubject,
    resolveGlobalNextSessionForTeacher: resolveGlobalNextSessionForTeacher,
    buildNextSessionCardHtml: buildNextSessionCardHtml,
    toggleNextSessionPrep: toggleNextSessionPrep,
    toggleNextSessionChecklistItem: toggleNextSessionChecklistItem,
    selectDashboardReminderMateria: selectDashboardReminderMateria,
    refreshDocenteNextSessionAlerts: refreshDocenteNextSessionAlerts,
    refreshCarpetaNextSessionAlert: refreshCarpetaNextSessionAlert,
    refreshNextSessionReminders: refreshNextSessionReminders,
    openNextSessionPlan: openNextSessionPlan,
    openNextSessionAttendance: openNextSessionAttendance,
    collectPlanRecursosDidacticos: collectPlanRecursosDidacticos
  };
});
