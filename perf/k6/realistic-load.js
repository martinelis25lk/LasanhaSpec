import http from 'k6/http';
import { check } from 'k6';
import { Trend } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://car-service:8080';
const SEED_PASSWORD = __ENV.SEED_PASSWORD || 'Senha@12345';
const SEED_USER_COUNT = Number(__ENV.SEED_USER_COUNT || 20);

const feedDuration = new Trend('endpoint_feed_duration', true);
const catalogDuration = new Trend('endpoint_catalog_duration', true);
const chronicModelsDuration = new Trend('endpoint_chronic_models_duration', true);
const chronicModelDetailDuration = new Trend('endpoint_chronic_model_detail_duration', true);
const commentsDuration = new Trend('endpoint_comments_duration', true);

export const options = {
  setupTimeout: '120s',
  scenarios: {
    realistic_load: {
      executor: 'ramping-arrival-rate',
      startRate: 2,
      timeUnit: '1s',
      preAllocatedVUs: 20,
      maxVUs: 50,
      gracefulStop: '30s',
      stages: [
        { duration: '30s', target: 2 },
        { duration: '45s', target: 6 },
        { duration: '45s', target: 12 },
      ],
    },
  },
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
};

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

export function setup() {
  const tokens = [];

  for (let i = 1; i <= SEED_USER_COUNT; i++) {
    const res = http.post(
      `${BASE_URL}/auth/login`,
      JSON.stringify({
        email: `seed_user_${i}@loadtest.local`,
        password: SEED_PASSWORD,
      }),
      {
        headers: { 'Content-Type': 'application/json' },
        tags: { name: 'POST /auth/login' },
      }
    );

    const token = res.body ? res.body.trim() : '';
    if (res.status === 200 && token.split('.').length === 3) {
      tokens.push(token);
    }
  }

  if (tokens.length === 0) {
    throw new Error(`Falha ao autenticar usuarios do seed em ${BASE_URL}/auth/login`);
  }

  // Coleta pool de IDs de cronicos aprovados para o fluxo de comentarios (20%)
  const issuesRes = http.get(`${BASE_URL}/chronic-issues`, {
    headers: {
      Authorization: `Bearer ${tokens[0]}`,
      Accept: 'application/json',
    },
    tags: { name: 'SETUP GET /chronic-issues' },
  });
  const issuesBody = safeJson(issuesRes);
  const issueIds = Array.isArray(issuesBody)
    ? issuesBody.map((i) => i.id).filter((id) => id != null)
    : [];

  if (issueIds.length === 0) {
    throw new Error(`Setup nao encontrou chronic issues aprovados (HTTP ${issuesRes.status})`);
  }

  return { tokens, issueIds };
}

export default function (data) {
  const token = data.tokens[(__VU + __ITER) % data.tokens.length];
  const params = {
    headers: {
      Authorization: `Bearer ${token}`,
      Accept: 'application/json',
    },
  };

  const r = Math.random();

  if (r < 0.35) {
    // 35% - Feed de veiculos (paginado, default page=0&size=20)
    const res = http.get(`${BASE_URL}/user-vehicles/feed`, {
      ...params,
      tags: { name: 'GET /user-vehicles/feed' },
    });
    feedDuration.add(res.timings.duration);
    const body = safeJson(res);
    const feedItems = body && Array.isArray(body.content) ? body.content : null;
    check(res, {
      'feed status 200': (resp) => resp.status === 200,
      'feed returns paginated content': () => Array.isArray(feedItems) && feedItems.length > 0,
    });
  } else if (r < 0.60) {
    // 25% - Catalogo de veiculos
    const res = http.get(`${BASE_URL}/catalog/vehicles`, {
      ...params,
      tags: { name: 'GET /catalog/vehicles' },
    });
    catalogDuration.add(res.timings.duration);
    const body = safeJson(res);
    check(res, {
      'catalog status 200': (resp) => resp.status === 200,
      'catalog returns array': () => Array.isArray(body),
    });
  } else if (r < 0.80) {
    // 20% - Modelos com cronicos + detalhe do modelo
    const modelsRes = http.get(`${BASE_URL}/chronic-issues/models`, {
      ...params,
      tags: { name: 'GET /chronic-issues/models' },
    });
    chronicModelsDuration.add(modelsRes.timings.duration);
    const modelsBody = safeJson(modelsRes);
    check(modelsRes, {
      'chronic models status 200': (resp) => resp.status === 200,
      'chronic models non-empty': () => Array.isArray(modelsBody) && modelsBody.length > 0,
    });

    if (Array.isArray(modelsBody) && modelsBody.length > 0) {
      const modelsWithIssues = modelsBody.filter(
        (m) => Array.isArray(m.topIssueNames) && m.topIssueNames.length > 0
      );
      const chosen = pickRandom(modelsWithIssues.length > 0 ? modelsWithIssues : modelsBody);

      const detailRes = http.get(`${BASE_URL}/chronic-issues/models/${chosen.id}`, {
        ...params,
        tags: { name: 'GET /chronic-issues/models/{id}' },
      });
      chronicModelDetailDuration.add(detailRes.timings.duration);
      const detailBody = safeJson(detailRes);
      check(detailRes, {
        'chronic model detail status 200': (resp) => resp.status === 200,
        'chronic model detail has issues array': () =>
          detailBody != null && Array.isArray(detailBody.issues),
      });
    }
  } else {
    // 20% - Comentarios de um cronico
    const issueId = pickRandom(data.issueIds);
    const res = http.get(`${BASE_URL}/chronic-issues/${issueId}/comments`, {
      ...params,
      tags: { name: 'GET /chronic-issues/{issueId}/comments' },
    });
    commentsDuration.add(res.timings.duration);
    const body = safeJson(res);
    check(res, {
      'comments status 200': (resp) => resp.status === 200,
      'comments returns array': () => Array.isArray(body),
    });
  }
}
