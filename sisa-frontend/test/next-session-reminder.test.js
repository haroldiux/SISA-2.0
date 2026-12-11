'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const reminder = require('../src/assets/next-session-reminder.js');

test('resolveGlobalNextSessionForTeacher selects earliest upcoming session across subjects', () => {
  const now = new Date(2026, 11, 11, 10, 0, 0); // 2026-12-11 10:00 (local)

  const subjects = {
    'SIS-113': { codigo: 'SIS-113', nombre: 'Programación I' },
    'SIS-213': { codigo: 'SIS-213', nombre: 'Redes de Computadoras' }
  };

  const mockSessions = {
    'SIS-113': [
      {
        number: 37,
        week: 19,
        fecha: '2026-12-11',
        dateFormatted: '11/12/2026',
        dayName: 'Viernes',
        startTime: '08:00',
        endTime: '09:30', // already ended at 10:00
        tipoClase: 'TEORICA',
        comision: 'TA-01',
        classroom: 'Aula 204',
        unidadTematica: 'Unidad 4',
        tema: 'Estructuras dinámicas',
        key: '2026-12-11_TEORICA_TA-01'
      },
      {
        number: 38,
        week: 20,
        fecha: '2026-12-14',
        dateFormatted: '14/12/2026',
        dayName: 'Lunes',
        startTime: '08:00',
        endTime: '10:15',
        tipoClase: 'TEORICA',
        comision: 'TA-01',
        classroom: 'Aula 204',
        unidadTematica: 'Unidad 5',
        tema: 'Recursividad aplicada',
        key: '2026-12-14_TEORICA_TA-01'
      }
    ],
    'SIS-213': [
      {
        number: 38,
        week: 19,
        fecha: '2026-12-11',
        dateFormatted: '11/12/2026',
        dayName: 'Viernes',
        startTime: '14:00',
        endTime: '16:15', // still upcoming today
        tipoClase: 'PRACTICA',
        comision: 'PL-01',
        classroom: 'Lab Redes 2',
        unidadTematica: 'Enrutamiento OSPF',
        tema: 'Configuración de routers OSPF',
        key: '2026-12-11_PRACTICA_PL-01'
      }
    ]
  };

  const result = reminder.resolveGlobalNextSessionForTeacher(subjects, {
    now,
    buildSessionsFn: (_data, mKey) => mockSessions[mKey] || [],
    bundle: { planesTeoricos: [], planesPracticos: [], matriz7: [], pracMatriz: [] }
  });

  assert.ok(result);
  assert.equal(result.primary.materiaKey, 'SIS-213');
  assert.equal(result.primary.session.fecha, '2026-12-11');
  assert.equal(result.primary.session.startTime, '14:00');
  assert.match(result.primary.relativeLabel, /Hoy/);
  assert.equal(result.allUpcoming.length, 2);
});

test('resolveNextSessionForSubject resolves the session immediately after afterSession when viewing today', () => {
  const now = new Date(2026, 11, 11, 8, 30, 0);
  const sessions = [
    {
      number: 37,
      week: 19,
      fecha: '2026-12-11',
      dateFormatted: '11/12/2026',
      dayName: 'Viernes',
      startTime: '08:00',
      endTime: '10:15',
      tipoClase: 'TEORICA',
      comision: 'TA-01',
      classroom: 'Aula 204',
      unidadTematica: 'Unidad 4',
      tema: 'Tema actual',
      key: '2026-12-11_TEORICA_TA-01'
    },
    {
      number: 38,
      week: 20,
      fecha: '2026-12-14',
      dateFormatted: '14/12/2026',
      dayName: 'Lunes',
      startTime: '08:00',
      endTime: '10:15',
      tipoClase: 'PRACTICA',
      comision: 'PL-01',
      classroom: 'Lab 1',
      unidadTematica: 'Práctica Final',
      tema: 'Despliegue de API REST',
      key: '2026-12-14_PRACTICA_PL-01'
    }
  ];

  const bundle = {
    planesTeoricos: [],
    planesPracticos: [
      {
        semana: 20,
        nroSesion: 38,
        fechaPractica: '2026-12-14',
        tituloPractica: 'Despliegue de API REST',
        materialesPrevios: 'Guía de laboratorio N° 10; Credenciales de prueba',
        equipamiento: 'Mesas con red cableada, Proyector multimedia',
        equipoEspecifico: 'Laptop con Docker, Postman',
        evaluacionFormativaInstrumento: 'LISTA_COTEJO',
        evaluacionSumativaInstrumento: 'Rúbrica de laboratorio',
        pasosDesarrollo: [
          { pasoNro: 1, recursos: 'Repositorio base Git, Archivo .env de ejemplo' }
        ]
      }
    ],
    matriz7: [],
    pracMatriz: [
      { semana: 20, titulo: 'Práctica Final', instrumento: 'LISTA_COTEJO', evidencias: 'Informe técnico' }
    ]
  };

  const res = reminder.resolveNextSessionForSubject('SIS-311', { codigo: 'SIS-311', nombre: 'Ingeniería Web' }, {
    now,
    afterSession: sessions[0],
    sessions,
    bundle
  });

  assert.ok(res);
  assert.equal(res.followingMode, 'after_selected');
  assert.equal(res.session.number, 38);
  assert.equal(res.requirements.hasPlan, true);
  assert.equal(res.requirements.isIncomplete, false);
  assert.deepEqual(res.requirements.materiales, ['Guía de laboratorio N° 10', 'Credenciales de prueba']);
  assert.deepEqual(res.requirements.equipos, ['Mesas con red cableada', 'Proyector multimedia', 'Laptop con Docker', 'Postman']);
  assert.deepEqual(res.requirements.recursos, ['Repositorio base Git', 'Archivo .env de ejemplo']);
  assert.ok(res.requirements.instrumentos.includes('Lista de cotejo'));
  assert.ok(res.requirements.instrumentos.includes('Rúbrica de laboratorio'));
  assert.ok(res.requirements.instrumentos.includes('Evidencia: Informe técnico'));
});

test('extractSessionRequirements handles missing Plan de Clase with helpful fallback and Cronograma instrument', () => {
  const reqs = reminder.extractSessionRequirements({
    session: { number: 12, week: 6, tipoClase: 'TEORICA', classroom: 'Aula 301' },
    plan: null,
    cronogramaRow: { instrumentoEvaluacion: 'RUBRICA', evidenciaAprendizaje: 'Mapa conceptual' }
  });

  assert.equal(reqs.hasPlan, false);
  assert.equal(reqs.isIncomplete, true);
  assert.deepEqual(reqs.instrumentos, ['Rúbrica de evaluación', 'Mapa conceptual']);

  const html = reminder.buildNextSessionCardHtml({
    materiaKey: 'MAT-101',
    codigo: 'MAT-101',
    nombre: 'Cálculo I <script>',
    relativeLabel: 'Mañana • 08:00',
    session: {
      number: 12,
      week: 6,
      fecha: '2026-12-12',
      dateFormatted: '12/12/2026',
      dayName: 'Sábado',
      startTime: '08:00',
      endTime: '10:15',
      tipoClase: 'TEORICA',
      comision: 'TA-01',
      classroom: 'Aula 301',
      tema: 'Derivadas implícitas'
    },
    requirements: reqs
  }, { variant: 'dashboard' });

  assert.match(html, /Recordatorio para tu próxima sesión/);
  assert.match(html, /Completar Plan de Clase/);
  assert.match(html, /aún no ha sido registrado o completado/);
  assert.doesNotMatch(html, /<script>/);
  assert.match(html, /&lt;script&gt;/);
});

test('computeNextWeeklySlotFallback finds next scheduled weekday when semester window elapsed', () => {
  const now = new Date(2027, 1, 1, 12, 0, 0); // Mon Feb 1, 2027 12:00
  const data = {
    codigo: 'SIS-401',
    nombre: 'Arquitectura de Software',
    groups: [
      {
        classType: 'TA',
        name: 'TA-01',
        schedules: [
          { day: 'LU', startTime: '08:00', endTime: '10:15', classroom: 'Aula 105' },
          { day: 'MI', startTime: '08:00', endTime: '10:15', classroom: 'Aula 105' }
        ]
      }
    ]
  };

  const next = reminder.computeNextWeeklySlotFallback(data, [], now);
  assert.ok(next);
  assert.equal(next.fecha, '2027-02-03'); // Wednesday
  assert.equal(next.dayName, 'Miércoles');
  assert.equal(next.classroom, 'Aula 105');
});

test('collectPlanRecursosDidacticos deduplicates across plan fields', () => {
  const list = reminder.collectPlanRecursosDidacticos({
    recursosEnsenanza: 'Pizarra acrílica, Proyector multimedia',
    materialesPrevios: 'Guía impresa; Pizarra acrílica',
    equipamiento: 'Router Cisco',
    pasosDesarrollo: [{ recursos: 'Cables UTP, Router Cisco' }]
  });
  assert.deepEqual(list, ['Pizarra acrílica', 'Proyector multimedia', 'Guía impresa', 'Router Cisco', 'Cables UTP']);
});

test('buildNextSessionCardHtml renders quiet unitepc-pro collapsible cards for dashboard and carpeta', () => {
  const resolved = {
    materiaKey: 'SIS-213',
    codigo: 'SIS-213',
    nombre: 'Redes de Computadoras',
    relativeLabel: 'Hoy • 14:00',
    session: {
      number: 10,
      week: 5,
      fecha: '2026-12-11',
      dateFormatted: '11/12/2026',
      dayName: 'Viernes',
      startTime: '14:00',
      endTime: '16:15',
      tipoClase: 'PRACTICA',
      comision: 'PL-01',
      classroom: 'Lab Redes 2',
      tema: 'Configuración OSPF'
    },
    requirements: {
      hasPlan: true,
      isIncomplete: false,
      planType: 'PRACTICO',
      planSheetIndex: 2,
      materiales: ['Guía N° 5'],
      equipos: ['Router Cisco', 'Switch'],
      recursos: [],
      instrumentos: ['Lista de cotejo'],
      bibliografia: [],
      actividadesResumen: '',
      ambiente: 'Lab Redes 2'
    }
  };

  const dashHtml = reminder.buildNextSessionCardHtml(resolved, {
    variant: 'dashboard',
    allUpcoming: [
      resolved,
      { materiaKey: 'SIS-113', codigo: 'SIS-113', nombre: 'Programación I', relativeLabel: 'Mañana • 08:00' }
    ]
  });

  assert.match(dashHtml, /border-l-\[3px\] border-l-\[var\(--sp-purple\)\]/);
  assert.match(dashHtml, /4 elementos por llevar/);
  assert.match(dashHtml, /Ver lista de preparación/);
  assert.match(dashHtml, /data-prep-panel class="hidden/);
  assert.match(dashHtml, /Ir a lista y control/);
  assert.match(dashHtml, /selectDashboardReminderMateria/);
  assert.match(dashHtml, /toggleNextSessionChecklistItem/);

  const carpetaHtml = reminder.buildNextSessionCardHtml(resolved, { variant: 'carpeta' });
  assert.match(carpetaHtml, /Próxima sesión:/);
  assert.match(carpetaHtml, /4 elementos por llevar/);
  assert.match(carpetaHtml, /Ver lista de preparación/);
  assert.match(carpetaHtml, /data-prep-panel class="hidden/);
  assert.match(carpetaHtml, /Editar plan/);
});
