import http from 'k6/http';
import { check, sleep } from 'k6';

const BASE_URL = __ENV.BASE_URL || 'http://car-service:8080';
const SEED_PASSWORD = __ENV.SEED_PASSWORD || 'Senha@12345';
const SEED_USER_COUNT = Number(__ENV.SEED_USER_COUNT || 10);

export const options = {
  vus: 3,
  duration: '45s',
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
  thresholds: {
    http_req_failed: ['rate<0.01'],
    http_req_duration: ['p(95)<200'],
    checks: ['rate==1.0'],
  },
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
    const payload = JSON.stringify({
      email: `seed_user_${i}@loadtest.local`,
      password: SEED_PASSWORD,
    });

    const res = http.post(`${BASE_URL}/auth/login`, payload, {
      headers: { 'Content-Type': 'application/json' },
      tags: { name: 'POST /auth/login' },
    });

    const token = res.body ? res.body.trim() : '';
    const ok = check(res, {
      'login status 200': (r) => r.status === 200,
      'login returned jwt': () => token.split('.').length === 3,
    });

    if (ok) {
      tokens.push(token);
    }
  }

  if (tokens.length === 0) {
    throw new Error(`Falha ao autenticar usuarios do seed em ${BASE_URL}/auth/login`);
  }

  return { tokens };
}

export default function (data) {
  const token = data.tokens[(__VU - 1 + __ITER) % data.tokens.length];
  const params = {
    headers: {
      Authorization: `Bearer ${token}`,
      Accept: 'application/json',
    },
  };

  // 1. Feed de veículos (paginado)
  const feedRes = http.get(`${BASE_URL}/user-vehicles/feed`, {
    ...params,
    tags: { name: 'GET /user-vehicles/feed' },
  });
  const feedBody = safeJson(feedRes);
  const feedItems = feedBody && Array.isArray(feedBody.content) ? feedBody.content : null;
  check(feedRes, {
    'GET /user-vehicles/feed status 200': (r) => r.status === 200,
    'GET /user-vehicles/feed returns paginated content': () =>
      Array.isArray(feedItems) && feedItems.length > 0,
  });

  // 2. Catálogo de veículos
  const catalogRes = http.get(`${BASE_URL}/catalog/vehicles`, {
    ...params,
    tags: { name: 'GET /catalog/vehicles' },
  });
  const catalogBody = safeJson(catalogRes);
  check(catalogRes, {
    'GET /catalog/vehicles status 200': (r) => r.status === 200,
    'GET /catalog/vehicles returns array': () => Array.isArray(catalogBody),
  });

  // 3. Modelos com problemas crônicos
  const modelsRes = http.get(`${BASE_URL}/chronic-issues/models`, {
    ...params,
    tags: { name: 'GET /chronic-issues/models' },
  });
  const modelsBody = safeJson(modelsRes);
  check(modelsRes, {
    'GET /chronic-issues/models status 200': (r) => r.status === 200,
    'GET /chronic-issues/models non-empty': () =>
      Array.isArray(modelsBody) && modelsBody.length > 0,
  });

  if (Array.isArray(modelsBody) && modelsBody.length > 0) {
    const modelsWithIssues = modelsBody.filter(
      (m) => Array.isArray(m.topIssueNames) && m.topIssueNames.length > 0
    );
    const chosenModel = pickRandom(
      modelsWithIssues.length > 0 ? modelsWithIssues : modelsBody
    );

    // 4. Página de crônicos do modelo selecionado
    const modelPageRes = http.get(
      `${BASE_URL}/chronic-issues/models/${chosenModel.id}`,
      {
        ...params,
        tags: { name: 'GET /chronic-issues/models/{id}' },
      }
    );
    const modelPageBody = safeJson(modelPageRes);
    const issues = modelPageBody && Array.isArray(modelPageBody.issues)
      ? modelPageBody.issues
      : [];

    check(modelPageRes, {
      'GET /chronic-issues/models/{id} status 200': (r) => r.status === 200,
      'GET /chronic-issues/models/{id} has issues': () => issues.length > 0,
    });

    if (issues.length > 0) {
      const chosenIssue = pickRandom(issues);

      // 5. Comentários de um crônico
      const commentsRes = http.get(
        `${BASE_URL}/chronic-issues/${chosenIssue.id}/comments`,
        {
          ...params,
          tags: { name: 'GET /chronic-issues/{issueId}/comments' },
        }
      );
      const commentsBody = safeJson(commentsRes);
      check(commentsRes, {
        'GET /chronic-issues/{issueId}/comments status 200': (r) => r.status === 200,
        'GET /chronic-issues/{issueId}/comments returns array': () =>
          Array.isArray(commentsBody),
      });
    }
  }

  sleep(1);
}
