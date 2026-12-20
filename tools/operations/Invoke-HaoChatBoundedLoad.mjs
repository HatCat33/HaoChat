import fs from "node:fs";
import path from "node:path";
import { performance } from "node:perf_hooks";

const options = Object.fromEntries(process.argv.slice(2).map((value, index, all) => {
  if (!value.startsWith("--")) return null;
  return [value.slice(2), all[index + 1]];
}).filter(Boolean));
const baseUrl = options.baseUrl;
const credentialsPath = options.credentials;
const outputPath = options.output;
const concurrency = Number(options.concurrency ?? 10);
const requests = Number(options.requests ?? 500);
const abortP95Ms = Number(options.abortP95Ms ?? 2000);
const abortErrorRate = Number(options.abortErrorRate ?? 0.02);
if (!baseUrl || !credentialsPath || !outputPath) throw new Error("baseUrl, credentials and output are required");
const parsed = new URL(baseUrl);
if (!["127.0.0.1", "localhost", "::1"].includes(parsed.hostname)) throw new Error("Load target must be loopback");
if (concurrency < 1 || concurrency > 100 || requests < 10 || requests > 10000) throw new Error("Load bounds exceeded");
const credentialRelative = path.relative(path.resolve(process.cwd()), path.resolve(credentialsPath));
if (credentialRelative === "" || (!credentialRelative.startsWith("..") && !path.isAbsolute(credentialRelative))) {
  throw new Error("Credentials must stay outside the repository");
}
const credentials = JSON.parse(fs.readFileSync(credentialsPath, "utf8").replace(/^\uFEFF/, ""));
for (const field of ["tenantCode", "username", "password"]) if (!credentials[field]) throw new Error(`missing credential field ${field}`);

async function timed(url, init = {}) {
  const started = performance.now();
  try {
    const response = await fetch(new URL(url, baseUrl), { ...init, signal: AbortSignal.timeout(5000) });
    await response.arrayBuffer();
    return { duration: performance.now() - started, ok: response.ok, status: response.status };
  } catch (error) {
    return { duration: performance.now() - started, ok: false, status: 0 };
  }
}

const loginResponse = await fetch(new URL("/api/v1/identity/login", baseUrl), {
  method: "POST", headers: { "content-type": "application/json", "x-request-id": "load-login" },
  body: JSON.stringify(credentials), signal: AbortSignal.timeout(5000)
});
if (!loginResponse.ok) throw new Error(`login failed with ${loginResponse.status}`);
const session = await loginResponse.json();
const headers = { authorization: `Bearer ${session.accessToken}` };
const paths = ["/actuator/health/liveness", "/api/v1/identity/me", "/api/v1/messaging/conversations"];
const durations = [];
const statuses = new Map();
let next = 0;
const startedAt = performance.now();
async function worker() {
  while (true) {
    const index = next++;
    if (index >= requests) return;
    const endpoint = paths[index % paths.length];
    const result = await timed(endpoint, endpoint.startsWith("/api/") ? { headers } : {});
    durations.push(result.duration);
    statuses.set(result.status, (statuses.get(result.status) ?? 0) + 1);
  }
}
await Promise.all(Array.from({ length: concurrency }, worker));
const elapsedMs = performance.now() - startedAt;
durations.sort((a, b) => a - b);
const percentile = p => durations[Math.min(durations.length - 1, Math.ceil(durations.length * p) - 1)];
const errors = [...statuses].filter(([status]) => status < 200 || status >= 400).reduce((sum, [, count]) => sum + count, 0);
const result = {
  schemaVersion: "haochat.bounded-load.v1", target: `${parsed.protocol}//${parsed.host}`, concurrency, requests,
  paths, elapsedMs: Number(elapsedMs.toFixed(2)), throughputRps: Number((requests / (elapsedMs / 1000)).toFixed(2)),
  latencyMs: { p50: Number(percentile(0.5).toFixed(2)), p95: Number(percentile(0.95).toFixed(2)), p99: Number(percentile(0.99).toFixed(2)) },
  errors, errorRate: Number((errors / requests).toFixed(6)), statuses: Object.fromEntries([...statuses].sort()),
  limits: { maxConcurrency: 100, maxRequests: 10000, requestBodyBytes: 0, abortP95Ms, abortErrorRate },
  status: percentile(0.95) <= abortP95Ms && errors / requests <= abortErrorRate ? "PASS" : "ABORT_LIMIT_EXCEEDED"
};
fs.mkdirSync(path.dirname(path.resolve(outputPath)), { recursive: true });
fs.writeFileSync(outputPath, JSON.stringify(result, null, 2));
process.stdout.write(JSON.stringify({ status: result.status, requests, p95Ms: result.latencyMs.p95, errorRate: result.errorRate }) + "\n");
if (result.status !== "PASS") process.exitCode = 2;
