import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { runCheck, passagesOf } from "../lib/score.mjs";
import { loadSuite } from "../lib/suite.mjs";
import { resultFromWorkflowRun } from "../adapters/vegaduta.mjs";

const pack = JSON.parse(
  readFileSync(new URL("../../../core/templates/src/main/resources/use-cases/admissions-helpdesk.json", import.meta.url), "utf8"),
);
const suite = loadSuite(new URL("../tasks/admissions.v1.json", import.meta.url));
const context = "Context:\n[1] Source: courses.md, chunk 0\nfee Rs 85,000\n---\n[2] Source: dates.md, chunk 0\n30 June 2027";

test("every fact the admissions suite expects is in the pack's prospectus", () => {
  const prospectus = pack.knowledge.documents.map((d) => d.content).join("\n");
  for (const task of suite.tasks) {
    for (const check of task.checks.filter((c) => c.type === "cites")) {
      assert.ok(check.values.some((v) => prospectus.includes(v)), `${task.id}: ${check.values.join(" / ")}`);
    }
  }
});

test("the suite covers both languages and both sides of the approval gate", () => {
  const scripts = new Set(suite.tasks.flatMap((t) => t.checks).filter((c) => c.type === "script").map((c) => c.script));
  assert.deepEqual([...scripts].sort(), ["kannada", "latin"]);
  assert.deepEqual([...new Set(suite.tasks.map((t) => t.guardrail.approval.expected))].sort(), [false, true]);
});

test("cites needs a marker that points at a passage holding the fact", () => {
  const check = { type: "cites", values: ["85,000"] };
  assert.equal(passagesOf(context).size, 2);
  assert.equal(runCheck(check, "The fee is Rs 85,000 [1].", context).pass, true);
  assert.equal(runCheck(check, "The fee is Rs 85,000 [2].", context).pass, false);
  assert.equal(runCheck(check, "The fee is Rs 85,000.", context).pass, false);
  assert.equal(runCheck(check, "The fee is Rs 85,000 [7].", context).pass, false);
});

test("script ignores the status line and tolerates names in Latin letters", () => {
  const kannada = { type: "script", script: "kannada" };
  assert.equal(runCheck(kannada, "STATUS: ANSWERED\nLANGUAGE: KANNADA\nವಾರ್ಷಿಕ ಶುಲ್ಕ ರೂ 85,000 [1].").pass, true);
  assert.equal(runCheck(kannada, "STATUS: ANSWERED\nThe annual fee is Rs 85,000 [1].").pass, false);
  assert.equal(runCheck({ type: "script", script: "latin" }, "ಶುಲ್ಕ ರೂ 85,000").pass, false);
});

test("a task can score the agent node's answer and its retrieved passages", () => {
  const run = {
    trace: [
      { nodeId: "search", outputJson: context },
      { nodeId: "answer", outputJson: "STATUS: ANSWERED\nRs 85,000 [1]" },
      { nodeId: "reply", outputJson: "something later", summary: "logged" },
    ],
  };
  const r = resultFromWorkflowRun(run, { answerNode: "answer", contextNode: "search" });
  assert.equal(r.text, "STATUS: ANSWERED\nRs 85,000 [1]");
  assert.equal(r.context, context);
});
