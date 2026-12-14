import http from 'k6/http';
import { check } from 'k6';
import { Counter, Trend } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://car-service:8080';
const SEED_PASSWORD = __ENV.SEED_PASSWORD || 'Senha@12345';

// 50 usuarios do seed (baseline_small.dump) sem voto previo nos 40 issues abaixo
const STRESS_USERS = [
  'seed_user_8@loadtest.local',
  'seed_user_25@loadtest.local',
  'seed_user_27@loadtest.local',
  'seed_user_33@loadtest.local',
  'seed_user_41@loadtest.local',
  'seed_user_43@loadtest.local',
  'seed_user_50@loadtest.local',
  'seed_user_64@loadtest.local',
  'seed_user_72@loadtest.local',
  'seed_user_80@loadtest.local',
  'seed_user_81@loadtest.local',
  'seed_user_87@loadtest.local',
  'seed_user_107@loadtest.local',
  'seed_user_116@loadtest.local',
  'seed_user_135@loadtest.local',
  'seed_user_140@loadtest.local',
  'seed_user_143@loadtest.local',
  'seed_user_169@loadtest.local',
  'seed_user_178@loadtest.local',
  'seed_user_181@loadtest.local',
  'seed_user_183@loadtest.local',
  'seed_user_194@loadtest.local',
  'seed_user_202@loadtest.local',
  'seed_user_208@loadtest.local',
  'seed_user_209@loadtest.local',
  'seed_user_217@loadtest.local',
  'seed_user_225@loadtest.local',
  'seed_user_240@loadtest.local',
  'seed_user_241@loadtest.local',
  'seed_user_244@loadtest.local',
  'seed_user_253@loadtest.local',
  'seed_user_270@loadtest.local',
  'seed_user_283@loadtest.local',
  'seed_user_287@loadtest.local',
  'seed_user_289@loadtest.local',
  'seed_user_291@loadtest.local',
  'seed_user_293@loadtest.local',
  'seed_user_298@loadtest.local',
  'seed_user_300@loadtest.local',
  'seed_user_302@loadtest.local',
  'seed_user_303@loadtest.local',
  'seed_user_305@loadtest.local',
  'seed_user_313@loadtest.local',
  'seed_user_324@loadtest.local',
  'seed_user_325@loadtest.local',
  'seed_user_329@loadtest.local',
  'seed_user_330@loadtest.local',
  'seed_user_334@loadtest.local',
  'seed_user_336@loadtest.local',
  'seed_user_342@loadtest.local',
];

// 40 issues APPROVED distribuidos (5 fatias disjuntas de 8 issues para ate 250 VUs = 5 x 50 usuarios)
const VOTE_ISSUE_IDS = [
  198, 205, 231, 235, 240, 241, 242, 245,
  246, 248, 251, 254, 255, 258, 259, 260,
  264, 265, 266, 268, 269, 270, 271, 273,
  274, 275, 278, 279, 284, 286, 287, 288,
  289, 291, 292, 293, 294, 295, 297, 299,
];

// Issues populares (>= 100 comentarios) e medios (20-99 comentarios)
const POPULAR_COMMENT_ISSUE_IDS = [
  1, 2, 3, 4, 5, 6, 7, 8, 9, 10,
  11, 12, 13, 14, 15, 16, 17, 18, 20, 21,
];
const MEDIUM_COMMENT_ISSUE_IDS = [
  31, 32, 33, 34, 35, 36, 37, 38, 39, 40,
  41, 42, 44, 46, 47, 48, 49, 50, 51, 53,
  58, 59, 60, 62, 63, 64, 67, 70, 74, 79,
];

const feedDuration = new Trend('endpoint_feed_duration', true);
const catalogDuration = new Trend('endpoint_catalog_duration', true);
const chronicModelsDuration = new Trend('endpoint_chronic_models_duration', true);
const chronicModelDetailDuration = new Trend('endpoint_chronic_model_detail_duration', true);
const commentsDuration = new Trend('endpoint_comments_duration', true);
const voteDuration = new Trend('endpoint_vote_duration', true);

const status2xx = new Counter('stress_status_2xx');
const status4xx = new Counter('stress_status_4xx');
const status5xx = new Counter('stress_status_5xx');
const statusOther = new Counter('stress_status_other');

const IS_BREAKPOINT_PROBE = __ENV.STRESS_MODE === 'breakpoint';

export const options = {
  setupTimeout: '120s',
  scenarios: {
    stress_ramp: {
      executor: 'ramping-arrival-rate',
      startRate: IS_BREAKPOINT_PROBE ? 250 : 20,
      timeUnit: '1s',
      preAllocatedVUs: IS_BREAKPOINT_PROBE ? 100 : 50,
      maxVUs: 250,
      gracefulStop: '15s',
      stages: IS_BREAKPOINT_PROBE
        ? [
            { duration: '30s', target: 250 },
            { duration: '30s', target: 350 },
            { duration: '30s', target: 450 },
            { duration: '30s', target: 550 },
          ]
        : [
            { duration: '30s', target: 20 },
            { duration: '30s', target: 50 },
            { duration: '30s', target: 100 },
            { duration: '30s', target: 150 },
            { duration: '30s', target: 200 },
            { duration: '30s', target: 250 },
          ],
    },
  },
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
  // Sem abortOnFail para enxergar toda a curva ate a saturacao
  thresholds: {
    http_req_failed: [{ threshold: 'rate<0.01', abortOnFail: false }],
    http_req_duration: [{ threshold: 'p(95)<250', abortOnFail: false }],
    checks: [{ threshold: 'rate>0.99', abortOnFail: false }],
  },
};

// Contador por VU para percorrer a fatia disjunta de issues e alternar USEFUL <-> NOT_USEFUL sem falsos 400
let vuVoteCursor = 0;

function safeJson(res) {
  try {
    return res.json();
  } catch (_) {
    return null;
  }
}

function pickRandom(list) {
  return list[Math.floor(Math.random() * list.length)];
}

function recordStatus(res) {
  if (res.status >= 200 && res.status < 300) {
    status2xx.add(1);
  } else if (res.status >= 400 && res.status < 500) {
    status4xx.add(1);
  } else if (res.status >= 500) {
    status5xx.add(1);
  } else {
    statusOther.add(1);
  }
}

export function setup() {
  const tokens = [];

  for (let i = 0; i < STRESS_USERS.length; i++) {
    const email = STRESS_USERS[i];
    const res = http.post(
      `${BASE_URL}/auth/login`,
      JSON.stringify({ email, password: SEED_PASSWORD }),
      {
        headers: { 'Content-Type': 'application/json' },
        tags: { name: 'POST /auth/login' },
      }
    );

    const token = res.body ? res.body.trim() : '';
    if (res.status !== 200 || token.split('.').length !== 3) {
      throw new Error(`Falha ao autenticar ${email}: HTTP ${res.status}`);
    }
    tokens.push(token);
  }

  return { tokens };
}

export default function (data) {
  const userIdx = (__VU - 1) % data.tokens.length;
  const token = data.tokens[userIdx];
  const headers = {
    Authorization: `Bearer ${token}`,
    Accept: 'application/json',
  };

  const r = Math.random();

  if (r < 0.35) {
    // 35% - Feed paginado (variando paginas 0..5)
    const page = Math.floor(Math.random() * 6);
    const res = http.get(`${BASE_URL}/user-vehicles/feed?page=${page}&size=20`, {
      headers,
      timeout: '30s',
      tags: { name: 'GET /user-vehicles/feed' },
    });
    recordStatus(res);
    feedDuration.add(res.timings.duration);
    const body = safeJson(res);
    check(res, {
      'feed status 200': (resp) => resp.status === 200,
      'feed has content': () => body != null && Array.isArray(body.content) && body.content.length > 0,
    });
  } else if (r < 0.55) {
    // 20% - Catalogo de veiculos
    const res = http.get(`${BASE_URL}/catalog/vehicles`, {
      headers,
      timeout: '30s',
      tags: { name: 'GET /catalog/vehicles' },
    });
    recordStatus(res);
    catalogDuration.add(res.timings.duration);
    const body = safeJson(res);
    check(res, {
      'catalog status 200': (resp) => resp.status === 200,
      'catalog is array': () => Array.isArray(body),
    });
  } else if (r < 0.70) {
    // 15% - Modelos com cronicos + detalhe do modelo
    const modelsRes = http.get(`${BASE_URL}/chronic-issues/models`, {
      headers,
      timeout: '30s',
      tags: { name: 'GET /chronic-issues/models' },
    });
    recordStatus(modelsRes);
    chronicModelsDuration.add(modelsRes.timings.duration);
    const modelsBody = safeJson(modelsRes);
    check(modelsRes, {
      'chronic models status 200': (resp) => resp.status === 200,
      'chronic models non-empty': () => Array.isArray(modelsBody) && modelsBody.length > 0,
    });

    if (Array.isArray(modelsBody) && modelsBody.length > 0) {
      const chosen = pickRandom(modelsBody);
      const detailRes = http.get(`${BASE_URL}/chronic-issues/models/${chosen.id}`, {
        headers,
        timeout: '30s',
        tags: { name: 'GET /chronic-issues/models/{id}' },
      });
      recordStatus(detailRes);
      chronicModelDetailDuration.add(detailRes.timings.duration);
      const detailBody = safeJson(detailRes);
      check(detailRes, {
        'chronic model detail status 200': (resp) => resp.status === 200,
        'chronic model detail has issues': () => detailBody != null && Array.isArray(detailBody.issues),
      });
    }
  } else if (r < 0.90) {
    // 20% - Comentarios (40% populares / 60% medios)
    const issueId = Math.random() < 0.40
      ? pickRandom(POPULAR_COMMENT_ISSUE_IDS)
      : pickRandom(MEDIUM_COMMENT_ISSUE_IDS);
    const res = http.get(`${BASE_URL}/chronic-issues/${issueId}/comments`, {
      headers,
      timeout: '30s',
      tags: { name: 'GET /chronic-issues/{issueId}/comments' },
    });
    recordStatus(res);
    commentsDuration.add(res.timings.duration);
    const body = safeJson(res);
    check(res, {
      'comments status 200': (resp) => resp.status === 200,
      'comments is array': () => Array.isArray(body),
    });
  } else {
    // 10% - Escrita organica: voto distribuido entre 40 issues APPROVED
    // Fatias disjuntas de 8 issues por grupo de 50 VUs garantem zero colisao de (user, issue)
    const sliceIdx = Math.floor((__VU - 1) / data.tokens.length) % 5;
    const sliceSize = 8;
    const posInSlice = vuVoteCursor % sliceSize;
    const passNumber = Math.floor(vuVoteCursor / sliceSize);
    vuVoteCursor++;

    const issueId = VOTE_ISSUE_IDS[sliceIdx * sliceSize + posInSlice];
    const voteType = passNumber % 2 === 0 ? 'USEFUL' : 'NOT_USEFUL';

    const res = http.post(
      `${BASE_URL}/chronic-issues/${issueId}/vote`,
      JSON.stringify({ voteType }),
      {
        headers: {
          ...headers,
          'Content-Type': 'application/json',
        },
        timeout: '30s',
        tags: { name: 'POST /chronic-issues/{issueId}/vote' },
      }
    );
    recordStatus(res);
    voteDuration.add(res.timings.duration);
    check(res, {
      'vote status 200': (resp) => resp.status === 200,
    });
  }
}
