import http from 'k6/http';
import { check } from 'k6';
import { Counter, Trend } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://car-service:8080';
const SEED_PASSWORD = __ENV.SEED_PASSWORD || 'Senha@12345';
const ISSUE_ID = Number(__ENV.ISSUE_ID || 11);

// 50 usuarios do seed (baseline_small.dump) sem voto previo no chronic_issue id=11
const VOTER_EMAILS = [
  'seed_user_16@loadtest.local',
  'seed_user_17@loadtest.local',
  'seed_user_27@loadtest.local',
  'seed_user_31@loadtest.local',
  'seed_user_35@loadtest.local',
  'seed_user_37@loadtest.local',
  'seed_user_40@loadtest.local',
  'seed_user_50@loadtest.local',
  'seed_user_53@loadtest.local',
  'seed_user_57@loadtest.local',
  'seed_user_78@loadtest.local',
  'seed_user_81@loadtest.local',
  'seed_user_93@loadtest.local',
  'seed_user_98@loadtest.local',
  'seed_user_102@loadtest.local',
  'seed_user_110@loadtest.local',
  'seed_user_124@loadtest.local',
  'seed_user_135@loadtest.local',
  'seed_user_140@loadtest.local',
  'seed_user_144@loadtest.local',
  'seed_user_147@loadtest.local',
  'seed_user_161@loadtest.local',
  'seed_user_163@loadtest.local',
  'seed_user_179@loadtest.local',
  'seed_user_185@loadtest.local',
  'seed_user_206@loadtest.local',
  'seed_user_214@loadtest.local',
  'seed_user_215@loadtest.local',
  'seed_user_218@loadtest.local',
  'seed_user_221@loadtest.local',
  'seed_user_258@loadtest.local',
  'seed_user_259@loadtest.local',
  'seed_user_269@loadtest.local',
  'seed_user_272@loadtest.local',
  'seed_user_274@loadtest.local',
  'seed_user_283@loadtest.local',
  'seed_user_293@loadtest.local',
  'seed_user_306@loadtest.local',
  'seed_user_315@loadtest.local',
  'seed_user_322@loadtest.local',
  'seed_user_329@loadtest.local',
  'seed_user_333@loadtest.local',
  'seed_user_357@loadtest.local',
  'seed_user_359@loadtest.local',
  'seed_user_365@loadtest.local',
  'seed_user_366@loadtest.local',
  'seed_user_371@loadtest.local',
  'seed_user_375@loadtest.local',
  'seed_user_405@loadtest.local',
  'seed_user_418@loadtest.local',
];

const voteStatus2xx = new Counter('vote_status_2xx');
const voteStatus4xx = new Counter('vote_status_4xx');
const voteStatus5xx = new Counter('vote_status_5xx');
const voteDuration = new Trend('vote_req_duration', true);

export const options = {
  setupTimeout: '120s',
  scenarios: {
    vote_concurrency: {
      executor: 'per-vu-iterations',
      vus: 50,
      iterations: 1,
      maxDuration: '60s',
    },
  },
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
};

export function setup() {
  const tokens = [];

  for (let i = 0; i < VOTER_EMAILS.length; i++) {
    const email = VOTER_EMAILS[i];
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

  return { tokens, issueId: ISSUE_ID };
}

export default function (data) {
  const idx = __VU - 1;
  const token = data.tokens[idx];

  const res = http.post(
    `${BASE_URL}/chronic-issues/${data.issueId}/vote`,
    JSON.stringify({ voteType: 'USEFUL' }),
    {
      headers: {
        Authorization: `Bearer ${token}`,
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      tags: { name: 'POST /chronic-issues/{issueId}/vote' },
    }
  );

  voteDuration.add(res.timings.duration);

  if (res.status >= 200 && res.status < 300) {
    voteStatus2xx.add(1);
  } else if (res.status >= 400 && res.status < 500) {
    voteStatus4xx.add(1);
  } else if (res.status >= 500) {
    voteStatus5xx.add(1);
  }

  check(res, {
    'POST /chronic-issues/{issueId}/vote status 200': (r) => r.status === 200,
  });
}
