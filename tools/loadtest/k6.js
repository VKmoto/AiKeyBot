// k6: базовый нагрузочный профиль AiKeyBot без вызовов AI (не тратит токены).
// Запуск:
//   k6 run -e BASE_URL=https://aikeybot.ru -e API_KEY=<ключ устройства> tools/loadtest/k6.js
import http from "k6/http";
import { check, sleep } from "k6";

const BASE = __ENV.BASE_URL || "https://aikeybot.ru";
const KEY = __ENV.API_KEY || "";

export const options = {
  scenarios: {
    api: { executor: "ramping-vus", startVUs: 1, stages: [
      { duration: "30s", target: 20 },
      { duration: "1m", target: 50 },
      { duration: "30s", target: 0 },
    ] },
  },
  thresholds: {
    http_req_failed: ["rate<0.01"],
    http_req_duration: ["p(95)<800", "p(99)<1500"],
  },
};

export default function () {
  const headers = KEY ? { "X-API-Key": KEY } : {};
  const health = http.get(`${BASE}/health`);
  check(health, { "health 200": (r) => r.status === 200 });

  if (KEY) {
    const status = http.get(`${BASE}/api/v1/keyboard/status`, { headers });
    check(status, { "status 200": (r) => r.status === 200 });
  }
  sleep(1);
}
