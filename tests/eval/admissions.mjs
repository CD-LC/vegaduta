#!/usr/bin/env node
// One command for the admissions-helpdesk evaluation:
//   node tests/eval/admissions.mjs [--repeats 3]
// Signs in, installs the use-case pack (a no-op when it is there) and runs tasks/admissions.v1.json against it.
// Environment: EVAL_BASE_URL (default http://localhost:8080) and either EVAL_TOKEN, or EVAL_EMAIL and
// EVAL_PASSWORD of a local account (personal tier). EVAL_MODEL labels the report. The runs, their traces and the
// approval decisions stay in the product: workflow run history, /admin/approvals and /admin/audit.
import { spawnSync } from "node:child_process";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const here = dirname(fileURLToPath(import.meta.url));
const base = (process.env.EVAL_BASE_URL ?? "http://localhost:8080").replace(/\/+$/, "");

async function post(path, body, token) {
  const res = await fetch(base + path, {
    method: "POST",
    headers: { "Content-Type": "application/json", ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: JSON.stringify(body ?? {}),
    signal: AbortSignal.timeout(300_000),
  });
  if (!res.ok) throw new Error(`POST ${path} -> ${res.status}: ${(await res.text()).slice(0, 200)}`);
  return res.json();
}

async function main() {
  let token = process.env.EVAL_TOKEN;
  if (!token) {
    const { EVAL_EMAIL: identifier, EVAL_PASSWORD: password } = process.env;
    if (!identifier || !password) throw new Error("set EVAL_TOKEN, or EVAL_EMAIL and EVAL_PASSWORD");
    token = (await post("/api/auth/local/login", { identifier, password })).accessToken;
  }
  const { workflowId } = await post("/api/use-cases/admissions-helpdesk/install", {}, token);
  const out = join(here, "results", "admissions");
  const run = spawnSync(
    process.execPath,
    [join(here, "run.mjs"), "--suite", "tasks/admissions.v1.json", "--out", out, ...process.argv.slice(2)],
    {
      stdio: "inherit",
      env: {
        ...process.env,
        EVAL_BASE_URL: base,
        EVAL_TOKEN: token,
        EVAL_WORKFLOW_ID_ADMISSIONS: workflowId,
        // A local model on a laptop can need minutes for one answer.
        EVAL_TIMEOUT_MS: process.env.EVAL_TIMEOUT_MS ?? "600000",
      },
    },
  );
  process.exit(run.status ?? 2);
}

main().catch((e) => {
  console.error(`eval: ${e.message}`);
  process.exit(2);
});
