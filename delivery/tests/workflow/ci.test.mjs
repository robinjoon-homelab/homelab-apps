import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import test from "node:test";
import { Evaluator, Lexer, Parser, data } from "@actions/expressions";
import { parse } from "yaml";

const workflow = parse(readFileSync(new URL("../../../.github/workflows/ci.yml", import.meta.url), "utf8"));
const { select, verify, checks, deploy } = workflow.jobs;
const main = {
    repository_id: "1490772404",
    repository_owner_id: "328391212",
    ref: "refs/heads/main",
    event_name: "push",
};
const revision = { sha: "a".repeat(40), mode: "source", sample: false, buildLogic: false };
const app = { app: "agent-docs", imageRepository: "apps/agent-docs" };
const image = { ...app, sha: revision.sha, mode: "source", javaImageVersion: "25", publish: true };

function evaluate(expression, context) {
    const source = expression.replace(/^\s*\$\{\{|\}\}\s*$/g, "");
    const tokens = new Lexer(source).lex().tokens;
    const tree = new Parser(tokens, Object.keys(context), []).parse();
    const result = new Evaluator(tree, JSON.parse(JSON.stringify(context), data.reviver)).evaluate();
    return JSON.parse(JSON.stringify(result, data.replacer));
}

function selection(revisions, targets, releases) {
    const outputs = {
        revisions: JSON.stringify(revisions),
        targets: JSON.stringify(targets),
        releases: JSON.stringify(releases),
    };
    const steps = { matrix: { outputs } };
    return {
        result: "success",
        outputs: Object.fromEntries(
            Object.entries(select.outputs).map(([key, value]) => [key, evaluate(value, { steps })]),
        ),
    };
}

function rows(job, needs, github = main) {
    const required = [job.needs].flat();
    const context = { github, needs: Object.fromEntries(required.map((key) => [key, needs[key]])) };
    if (required.some((key) => needs[key].result !== "success")) return [];
    if (job.if && !evaluate(job.if, context)) return [];
    return evaluate(job.strategy.matrix.include, context);
}

function enabled(id, matrix, job = checks) {
    const step = job.steps.find((step) => step.id === id);
    return !step.if || evaluate(step.if, { matrix });
}

test("an app-only push can verify and release while the sample and TestKit steps are skipped", () => {
    const needs = { select: selection([revision], [image], [app]) };
    const [matrix] = rows(checks, needs);
    assert.equal(enabled("sample", matrix), false);
    assert.equal(enabled("plugins", matrix), false);
    assert.deepEqual(rows(verify, needs), [image]);
    needs.checks = needs.verify = { result: "success" };
    assert.deepEqual(rows(deploy, needs), [app]);
    assert.equal(deploy.concurrency.queue, "max");
    assert.equal(deploy.concurrency["cancel-in-progress"], false);
});

test("AI 라이브러리만 검증할 때 앱 이미지와 예제를 빌드하지 않는다", () => {
    const needs = { select: selection([{ ...revision, aiClient: true }], [], []) };
    const [matrix] = rows(checks, needs);
    assert.equal(enabled("ai-client", matrix), true);
    assert.equal(enabled("sample", matrix), false);
    assert.deepEqual(rows(verify, needs), []);
});

test("a sample-only push has no image or release and retains read-only permissions", () => {
    const needs = { select: selection([{ ...revision, sample: true }], [], []) };
    const [matrix] = rows(checks, needs);
    assert.equal(enabled("sample", matrix), true);
    assert.equal(enabled("plugins", matrix), false);
    assert.deepEqual(checks.permissions ?? workflow.permissions, { contents: "read" });
    assert.deepEqual(rows(verify, needs), []);
    needs.checks = { result: "success" };
    needs.verify = { result: "skipped" };
    assert.deepEqual(rows(deploy, needs), []);
});

test("CLI verification skips server and Docker builds until an outstanding release promotes it", () => {
    const app = { app: "cli-app", imageRepository: "apps/cli-app" };
    const image = { ...app, sha: revision.sha, mode: "source", javaImageVersion: "25", publish: true };
    const cli = { ...app, mode: "source", sha: revision.sha, cliOnly: true };
    const docker = verify.steps.filter((step) => step.uses?.startsWith("docker/"));
    assert.ok(docker.length);
    for (const target of [cli, image]) {
        const pending = target === image;
        const needs = { select: selection([revision], [target], pending ? [app] : []) };
        const [matrix] = rows(verify, needs);
        assert.equal(Boolean(enabled("cli", matrix, verify)), !pending);
        assert.equal(enabled("server", matrix, verify), pending);
        for (const step of docker) assert.equal(evaluate(step.if, { matrix }), pending);
        needs.checks = needs.verify = { result: "success" };
        assert.deepEqual(rows(deploy, needs), pending ? [app] : []);
    }
});

test("source and merge revisions retain separate sample and plugin checks", () => {
    const merge = { ...revision, sha: "b".repeat(40), mode: "merge", sample: true, buildLogic: true };
    const matrices = rows(checks, { select: selection([revision, merge], [image], []) });
    assert.deepEqual(matrices, [revision, merge]);
    assert.deepEqual(
        matrices.map((row) => enabled("sample", row)),
        [false, true],
    );
    assert.deepEqual(
        matrices.map((row) => enabled("plugins", row)),
        [false, true],
    );
});

test("mixed changes require both checks before release and cannot relax the trust boundary", () => {
    const needs = {
        select: selection([{ ...revision, sample: true }], [image], [app]),
        checks: { result: "success" },
        verify: { result: "success" },
    };
    assert.deepEqual(rows(deploy, needs), [app]);
    for (const key of ["checks", "verify"]) {
        for (const result of ["skipped", "failure", "cancelled"]) {
            assert.deepEqual(rows(deploy, { ...needs, [key]: { result } }), []);
        }
    }
    for (const override of [
        { event_name: "pull_request" },
        { ref: "refs/heads/topic" },
        { repository_id: "1" },
        { repository_owner_id: "1" },
    ]) {
        assert.deepEqual(rows(deploy, needs, { ...main, ...override }), []);
    }
});

test("initial publication keeps Zot, image checks and evidence but skips both harness steps", () => {
    assert.ok(workflow.on.workflow_dispatch.inputs.operation.options.includes("publish-initial"));
    const harness = deploy.steps.filter((step) => step.with?.app === "harness" || step.run === "python3 delivery/deploy.py apply");
    const publication = deploy.steps.filter((step) =>
        step.with?.app === "zot" || step.run?.includes("publish-image.sh") || step.with?.path?.endsWith("/release.txt"));
    assert.equal(harness.length, 2);
    assert.equal(publication.length, 4);
    for (const operation of ["publish-initial", "rebuild", ""]) {
        for (const eligible of ["true", "false"]) {
            const context = { inputs: { operation }, steps: { guard: { outputs: { eligible } } } };
            for (const step of harness) {
                assert.equal(evaluate(step.if, context), eligible === "true" && operation !== "publish-initial");
            }
            for (const step of publication) assert.equal(evaluate(step.if, context), eligible === "true");
        }
    }
});
