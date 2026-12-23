// 송금 API에 정해진 속도로 요청을 보내고 목표를 지키는지 잰다. 사용법: docs/performance/load-test.md
import http from 'k6/http';
import exec from 'k6/execution';
import { check, fail } from 'k6';

const BASE_URL = (__ENV.BASE_URL || 'http://localhost:18080').replace(/\/$/, '');
const RATES = (__ENV.RATES || '100').split(',').map(Number);
const SECONDS = Number(__ENV.SECONDS || 300);
const ACCOUNTS = Number(__ENV.ACCOUNTS || 1000);
const HOT = __ENV.TARGET === 'hot';
const SIDE_RATE = Number(__ENV.SIDE || 0);

const TARGET_P95_MS = 300;
const WARMUP_SECONDS = 30;
const WARMUP_RATE = 50;
const GAP_SECONDS = 10;
const PASSWORD = 'loadtest1';
const SETUP_BATCH = 20;

if (RATES.some((rate) => !Number.isInteger(rate) || rate < 1) || !(SECONDS >= 1)) {
  throw new Error('RATES는 100 또는 100,200,300처럼, SECONDS는 1 이상으로 적어 주세요.');
}
if (!Number.isInteger(ACCOUNTS) || ACCOUNTS < 4) {
  throw new Error('ACCOUNTS는 4 이상이어야 합니다.');
}
if (!Number.isInteger(SIDE_RATE) || SIDE_RATE < 0) {
  throw new Error('SIDE는 0 이상의 정수여야 합니다.');
}
// 운영 DB의 거래는 지울 수 없다. 공개 주소로 잘못 보내는 일을 막는다.
if (!/^http:\/\/(localhost|127\.|10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.|100\.|host\.docker\.internal)/.test(BASE_URL)) {
  throw new Error(`내부망 주소에만 부하를 줄 수 있습니다: ${BASE_URL}`);
}

// SIDE를 주면 단계마다, 본 부하와 계좌가 겹치지 않는 송금을 함께 보내 다른 손님도 느려지는지 잰다.
const steps = RATES.flatMap((rate, i) => {
  const step = { name: `step${i + 1}_${rate}tps`, label: `${rate}`, rate, index: i, exec: 'main' };
  return SIDE_RATE === 0 ? [step]
    : [step, { ...step, name: `${step.name}_side`, label: `${SIDE_RATE} (다른 계좌)`, rate: SIDE_RATE, exec: 'side' }];
});

/** 앞 요청이 끝나지 않아도 정해진 속도로 새 요청을 보낸다. 서버가 느려져도 부하가 줄지 않는다. */
function constantRate(rate, startTime, seconds) {
  // 응답이 2초까지 늦어져도 보낼 수 있는 수. 모자라면 k6가 요청을 건너뛰고 dropped로 센다.
  const vus = Math.max(20, rate * 2);
  return {
    executor: 'constant-arrival-rate', rate, timeUnit: '1s', startTime: `${startTime}s`,
    duration: `${seconds}s`, preAllocatedVUs: vus, maxVUs: vus, gracefulStop: `${GAP_SECONDS}s`,
  };
}

const scenarios = { warmup: { ...constantRate(WARMUP_RATE, 0, WARMUP_SECONDS), exec: 'main' } };
const thresholds = {};
steps.forEach(({ name, rate, index, exec: run }) => {
  scenarios[name] = {
    ...constantRate(rate, WARMUP_SECONDS + GAP_SECONDS + index * (SECONDS + GAP_SECONDS), SECONDS), exec: run,
  };
  thresholds[`http_req_duration{scenario:${name}}`] = [`p(95)<=${TARGET_P95_MS}`];
  thresholds[`http_req_failed{scenario:${name}}`] = ['rate==0'];
  thresholds[`http_reqs{scenario:${name}}`] = ['count>0'];
  thresholds[`dropped_iterations{scenario:${name}}`] = ['count==0'];
});

export const options = {
  scenarios,
  thresholds,
  setupTimeout: '10m',
  summaryTrendStats: ['med', 'p(95)', 'p(99)', 'max'],
};

function jsonHeaders(token) {
  const headers = { 'Content-Type': 'application/json' };
  if (token) {
    headers.Authorization = `Bearer ${token}`;
    headers['Idempotency-Key'] = crypto.randomUUID();
  }
  return { headers };
}

/** 여러 회원의 같은 단계를 한꺼번에 보내고, 하나라도 실패하면 측정을 시작하지 않는다. */
function postAll(path, items, body, token) {
  const responses = http.batch(items.map((item) => [
    'POST', `${BASE_URL}${path}`, body ? JSON.stringify(body(item)) : null, jsonHeaders(token && token(item)),
  ]));
  return responses.map((response) => {
    if (response.status !== 200 && response.status !== 201) {
      fail(`준비 실패: POST ${path} → ${response.status} ${response.body || response.error}`);
    }
    return response.json();
  });
}

/** 측정할 때마다 새 회원을 만든다. 앞 측정의 거래가 1일 한도와 잔액에 섞이지 않는다. */
export function setup() {
  const run = Date.now();
  const users = [];
  for (let start = 0; start < ACCOUNTS; start += SETUP_BATCH) {
    const emails = Array.from({ length: Math.min(SETUP_BATCH, ACCOUNTS - start) },
      (_, i) => `load-${run}-${start + i}@example.com`);
    postAll('/api/v1/members', emails, (email) => ({ email, password: PASSWORD, name: '부하테스트' }));
    const tokens = postAll('/api/v1/auth/login', emails, (email) => ({ email, password: PASSWORD }))
      .map((login) => login.accessToken);
    const created = postAll('/api/v1/accounts', tokens, null, (token) => token)
      .map((account, i) => ({ token: tokens[i], accountNo: account.accountNo }));
    postAll('/api/v1/charges', created, (user) => ({ accountNo: user.accountNo, amount: 1000000 }),
      (user) => user.token);
    users.push(...created);
  }
  return users;
}

export function main(users) {
  // 다른 손님이 쓸 뒤쪽 절반은 남겨 둔다.
  transfer(SIDE_RATE > 0 ? users.slice(0, users.length / 2) : users, HOT);
}

export function side(users) {
  transfer(users.slice(users.length / 2), false);
}

function transfer(users, hot) {
  // hot이면 모두가 첫 계좌 하나로 보낸다. 같은 행을 잠그려고 줄을 서는 최악의 경우다.
  const to = hot ? 0 : Math.floor(Math.random() * users.length);
  const from = (to + 1 + Math.floor(Math.random() * (users.length - 1))) % users.length;
  const response = http.post(`${BASE_URL}/api/v1/transfers`, JSON.stringify({
    fromAccountNo: users[from].accountNo,
    toAccountNo: users[to].accountNo,
    amount: 1 + Math.floor(Math.random() * 100),
  }), jsonHeaders(users[from].token));
  if (!check(response, { '송금 성공(201)': (r) => r.status === 201 }) && exec.vu.iterationInScenario < 1) {
    console.error(`송금 실패: ${response.status} ${response.body || response.error}`);
  }
}

export function handleSummary(data) {
  const value = (metric, name, key) => {
    const found = data.metrics[`${metric}{scenario:${name}}`];
    return found && found.values[key] !== undefined ? found.values[key] : 0;
  };
  const rows = steps.map(({ name, label }) => {
    const total = value('http_reqs', name, 'count');
    const failed = Math.round(value('http_req_failed', name, 'rate') * total);
    const dropped = value('dropped_iterations', name, 'count');
    const ms = ['med', 'p(95)', 'p(99)', 'max'].map((key) => value('http_req_duration', name, key));
    const passed = total > 0 && failed === 0 && dropped === 0 && ms[1] <= TARGET_P95_MS;
    return [label, ((total - failed) / SECONDS).toFixed(1), total - failed, failed, dropped,
      ...ms.map((v) => v.toFixed(1)), passed ? '달성' : '미달'];
  });
  const allRequests = data.metrics.http_reqs.values.count;
  const report = [
    `# 송금 부하 테스트 ${new Date().toISOString()}`,
    '',
    `- 주소: ${BASE_URL}`,
    `- 계좌 ${ACCOUNTS}개, 단계마다 ${SECONDS}초, ${HOT ? '모두 한 계좌로 송금(집중)' : '여러 계좌에 고르게 송금(분산)'}`,
    `- 목표: 95%가 ${TARGET_P95_MS}ms 이하, 실패 0건, 못 보낸 요청 0건`,
    `- 준비와 예열을 포함해 보낸 전체 요청: ${allRequests}건`,
    '',
    '| 초당 요청 | 초당 성공 | 성공 | 실패 | 못 보냄 | 중앙값(ms) | p95(ms) | p99(ms) | 최대(ms) | 목표 |',
    '| ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | --- |',
    ...rows.map((row) => `| ${row.join(' | ')} |`),
    '',
  ].join('\n');
  return { stdout: `\n${report}\n`, [__ENV.REPORT || 'load-test-result.md']: report };
}
