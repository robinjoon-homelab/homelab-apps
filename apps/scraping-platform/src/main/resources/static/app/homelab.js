import { requestJson } from "/ui/api.js";
import { button, code, focusError, muted, node, notice, table, toolbar } from "./homelab-dom.js";
import { createEditor, errorStage, previewMessage, previewValue, renderEditor } from "./homelab-editor.js";
import { hasConnection } from "./homelab-connection.js";
import { selectedAppTable } from "./homelab-table.js";

const root = document.querySelector("#homelab");
const view = root.querySelector("#homelab-view");
const progress = root.querySelector("#adapter-progress");
const endpoint = root.dataset.api;
const requestsNav = document.querySelector("[data-requests-nav]");
const time = new Intl.DateTimeFormat("ko-KR", { dateStyle: "medium", timeStyle: "short", timeZone: "Asia/Seoul" });
let currentPreview;
let editor;

async function send(path = "", body, signal) {
    let field;
    const fetchImpl = async (...parameters) => {
        const response = await fetch(...parameters);
        if (!response.ok && response.headers.get("content-type")?.includes("json")) {
            const problem = await response
                .clone()
                .json()
                .catch(() => null);
            field = problem?.field;
        }
        return response;
    };
    try {
        return await requestJson(
            endpoint + path,
            { method: body === undefined ? "GET" : "POST", body, signal },
            {
                fetchImpl,
            },
        );
    } catch (error) {
        if ([200, 401, 403].includes(error.status)) {
            error.message = "관리자 로그인 상태와 권한을 확인하세요. 다시 로그인한 후 이 페이지를 열어 주세요.";
        } else if (error.name === "TypeError") {
            error.message = "서버와 연결하지 못했습니다. 네트워크와 처리 결과를 확인하세요.";
        }
        error.field = field;
        throw error;
    }
}

function screen(title, actions, ...contents) {
    return node("section", "", node("div", "ui-page-head", node("h1", "", title), actions), ...contents);
}

function focusHeading() {
    const title = view.querySelector("h1");
    title.tabIndex = -1;
    title.focus();
}

function show(content, focus = true) {
    currentPreview?.abort();
    view.replaceChildren(content);
    if (focus && !view.inert) focusHeading();
    const entry = content.querySelector("[data-requests-entry]");
    if (requestsNav) requestsNav.href = root.dataset.requests;
    const adapterId = entry?.dataset.requestsEntry || null;
    if ((window.history.state?.adapterId ?? null) !== adapterId) {
        window.history.replaceState(adapterId ? { adapterId } : null, "");
    }
}

async function run(action, failure, message = "어댑터를 불러오는 중입니다.") {
    if (view.getAttribute("aria-busy") === "true") return;
    view.setAttribute("aria-busy", "true");
    view.inert = true;
    progress.textContent = message;
    try {
        await action();
    } catch (error) {
        view.inert = false;
        await failure(error);
    } finally {
        view.inert = false;
        view.setAttribute("aria-busy", "false");
        progress.textContent = "";
        if (document.activeElement === document.body) focusHeading();
    }
}

function renderError(error) {
    show(screen("어댑터 관리", button("다시 불러오기", list), notice(error.message, true)));
}

function date(version) {
    const timestamp = typeof version.changedAt === "number" ? version.changedAt * 1000 : version.changedAt;
    const changedAt = new Date(timestamp);
    const element = node("time", "", time.format(changedAt));
    element.dateTime = changedAt.toISOString();
    return element;
}

function stateTemplate(active) {
    return root.querySelector(active ? "#active-badge" : "#inactive-badge").content.firstElementChild;
}

function stateLabel(active) {
    return stateTemplate(active).textContent.trim();
}

function badge(active) {
    return stateTemplate(active).cloneNode(true);
}

function listRow(adapter) {
    return [
        node(
            "div",
            "",
            node("strong", "", adapter.current.settings.name),
            node("code", "adapter-route", `/ingest/${adapter.current.settings.slug}`),
        ),
        badge(adapter.active),
        node("code", "", `v${adapter.current.number}`),
        date(adapter.current),
        toolbar(
            button("상세 보기", () => detail(adapter), { title: `${adapter.current.settings.name} 상세 보기` }),
            button("설정 편집", () => edit(adapter), { title: `${adapter.current.settings.name} 설정 편집` }),
        ),
    ];
}

function recentRequests(adapterId) {
    const url = new URL(root.dataset.requests, window.location.href);
    if (adapterId) url.searchParams.set("adapterId", adapterId);
    const anchor = node("a", "ui-button", "최근 요청");
    anchor.dataset.requestsEntry = adapterId ?? "";
    anchor.href = url;
    return anchor;
}

function list() {
    return run(async () => {
        const adapters = await send();
        const contents = adapters.length
            ? table(
                  ["이름 · 경로", "실행 상태", "설정 버전", "최근 설정 변경", "관리"],
                  adapters.map(listRow),
                  "adapter-list",
                  "어댑터 목록",
              )
            : node(
                  "div",
                  "ui-empty",
                  node("strong", "", "아직 어댑터가 없습니다."),
                  muted("새 어댑터에서 수신 경로와 변환, 저장할 DB를 설정하세요."),
              );
        show(
            screen(
                "어댑터 목록",
                toolbar(
                    recentRequests(),
                    button("새 어댑터", () => edit(null), { primary: true }),
                ),
                adapters.length ? muted(`${adapters.length}개 · 최근 설정 변경 시각은 한국 시간입니다.`) : null,
                contents,
            ),
        );
    }, renderError);
}

function facts(entries) {
    return node(
        "dl",
        "homelab-facts",
        ...entries.flatMap(([term, value]) => [node("dt", "", term), node("dd", "", value)]),
    );
}

function complete(adapter, message) {
    show(
        screen(
            "설정 완료",
            button("목록", list),
            notice(message),
            muted(`${adapter.current.settings.name} · v${adapter.current.number} · ${stateLabel(adapter.active)}`),
            toolbar(
                button("상세 보기", () => detail(adapter), { primary: true }),
                button("설정 이력", () => history(adapter)),
            ),
        ),
    );
}

function connectionSummary(version) {
    const { connection, credentialRef, source } = version.settings.output;
    if (source === "APP_DB") return "앱 DB · 복원 시 테이블과 매핑 확인";
    if (!connection) return "연결 설정 없음";
    const tls = connection.tls === true ? "verify-full" : connection.tls === false ? "disable" : "prefer";
    const reference = credentialRef
        ? "등록 자격 참조 있음"
        : connection.passwordEnv
          ? "환경 자격 참조 있음"
          : "자격 참조 없음";
    return `${connection.user}@${connection.host}:${connection.port}/${connection.database} · TLS ${tls} · ${reference} · 복원 시 유효성 검사`;
}

function detail(adapter, message, error = false) {
    const { current, active } = adapter;
    const { name, slug, input, sequences, output } = current.settings;
    const direction = active ? "비활성화" : "활성화";
    show(
        screen(
            name,
            button("목록", list),
            message && notice(message, error),
            node(
                "div",
                "ui-panel",
                facts([
                    ["실행 상태", badge(active)],
                    ["현재 설정 버전", `v${current.number}`],
                    ["최근 설정 변경", node("span", "", date(current), " (한국 시간)")],
                    [
                        "HTTP JSON 수신",
                        node(
                            "span",
                            "",
                            node("code", "", `POST /ingest/${slug}`),
                            ` · 입력 필드 ${input.length}개`,
                            muted(
                                input
                                    .map((item) => `${item.path} (${item.type}, ${item.required ? "필수" : "선택"})`)
                                    .join(", "),
                            ),
                        ),
                    ],
                    [
                        "변환",
                        node(
                            "div",
                            "",
                            ...sequences.map((row, i) =>
                                muted(
                                    `${i + 1}. ${row.map((p) => [p.kind, p.path, p.argument].filter(Boolean).join(" ")).join(" → ")}`,
                                ),
                            ),
                        ),
                    ],
                    [
                        "PostgreSQL",
                        `${output.source === "APP_DB" ? "앱 DB" : output.connection.database} / ${output.schema}.${output.table}`,
                    ],
                ]),
            ),
            toolbar(
                recentRequests(adapter.id),
                button("설정 이력", () => history(adapter)),
                button(direction, () => confirmState(adapter, direction)),
                button("설정 편집", () => edit(adapter), { primary: true }),
            ),
        ),
    );
}

function confirmState(adapter, direction) {
    const active = !adapter.active;
    const change = () =>
        run(
            async () => {
                const updated = await send(`/${adapter.id}/state`, { active });
                detail(updated, active ? "활성화했습니다." : "비활성화했습니다. 새 HTTP 요청은 404로 응답합니다.");
            },
            async (error) => {
                try {
                    const current = await send(`/${adapter.id}`);
                    detail(current, `${error.message} 현재 실행 상태를 다시 조회했습니다.`, true);
                } catch {
                    show(
                        screen(
                            "실행 상태 확인 실패",
                            button("목록", list),
                            notice(
                                `${error.message} 현재 상태를 확인하지 못했습니다. 변경을 반복하기 전에 다시 조회하세요.`,
                                true,
                            ),
                            button("다시 조회", () =>
                                run(async () => detail(await send(`/${adapter.id}`)), renderError),
                            ),
                        ),
                    );
                }
            },
            "실행 상태를 변경하는 중입니다.",
        );
    show(
        screen(
            "실행 상태 변경 확인",
            null,
            node(
                "div",
                "ui-panel",
                node("h2", "", adapter.current.settings.name),
                facts([
                    ["변경", `${stateLabel(adapter.active)} → ${stateLabel(active)}`],
                    ["설정 버전", `v${adapter.current.number}`],
                ]),
                notice(
                    active
                        ? "현재 설정으로 새 요청을 처리합니다."
                        : "새 HTTP 요청은 즉시 404로 응답합니다. 이미 시작한 처리는 계속합니다.",
                ),
            ),
            toolbar(
                button("취소", () => detail(adapter)),
                button(direction, change, { primary: true }),
            ),
        ),
    );
}

const sections = [
    ["이름", (settings) => settings.name],
    ["입력", (settings) => ({ slug: settings.slug, schema: settings.input })],
    ["변환", (settings) => settings.sequences],
    ["출력", (settings) => settings.output],
];

function differences(before, after) {
    return sections.flatMap(([label, value]) => {
        const oldValue = value(before.settings);
        const newValue = value(after.settings);
        return JSON.stringify(oldValue) === JSON.stringify(newValue) ? [] : [[label, oldValue, newValue]];
    });
}

function historyRow(adapter, version, index) {
    const previous = adapter.versions[index + 1];
    const summary = previous
        ? differences(previous, version)
              .map(([label]) => label)
              .join(" · ")
        : version.number === 1
          ? "최초 설정"
          : "보관 중인 가장 오래된 설정";
    const restored = version.restoredFrom ? `v${version.restoredFrom} 복원 · ` : "";
    return [
        node("code", "", `v${version.number}`),
        index === 0 ? "현재 설정" : "복원 가능",
        date(version),
        node("div", "", restored + summary, muted(connectionSummary(version))),
        index > 0
            ? button("비교 및 복원", () => restoreView(adapter, version), { title: `v${version.number} 비교 및 복원` })
            : "",
    ];
}

function history(adapter) {
    show(
        screen(
            "설정 이력",
            button("상세", () => detail(adapter)),
            muted(`${adapter.current.settings.name} · 현재 설정 포함 최근 5개 보관 · 한국 시간`),
            adapter.versions.length > 5
                ? notice("보관 중인 설정이 5개를 초과해 새 버전 저장과 복원이 제한됩니다.", true)
                : null,
            table(
                ["버전", "상태", "시각", "변경", "작업"],
                adapter.versions.map((version, index) => historyRow(adapter, version, index)),
                "adapter-history",
                "설정 이력",
            ),
        ),
    );
}

function restoreView(adapter, source, error) {
    const diff = differences(adapter.current, source);
    const restore = () =>
        run(
            async () => {
                const updated = await send(`/${adapter.id}/restore`, {
                    version: adapter.current.number,
                    source: source.number,
                });
                const changed = updated.current.number !== adapter.current.number;
                complete(
                    updated,
                    changed
                        ? `v${source.number} 설정을 v${updated.current.number}으로 복원했습니다.`
                        : "이미 현재와 같은 설정입니다.",
                );
            },
            (failure) => restoreView(adapter, source, failure.message),
            "설정을 복원하는 중입니다.",
        );
    show(
        screen(
            "이전 버전 복원",
            button("이력", () => history(adapter)),
            muted(
                `현재 v${adapter.current.number} · 복원 원본 v${source.number} · 실행 상태 ${stateLabel(adapter.active)}`,
            ),
            muted(`현재 연결 · ${connectionSummary(adapter.current)}`),
            muted(`이전 연결 · ${connectionSummary(source)}`),
            error && notice(error, true),
            diff.length ? muted("복원하면 새 버전이 생깁니다. 이미 접수한 요청에는 기존 설정이 적용됩니다.") : null,
            diff.length
                ? table(
                      ["설정", "현재", "복원할 값"],
                      diff.map(([label, before, after]) => [
                          label,
                          code(JSON.stringify(before, null, 2)),
                          code(JSON.stringify(after, null, 2)),
                      ]),
                      "adapter-diff",
                      "이전 버전과 현재 설정 비교",
                  )
                : muted("현재와 같은 설정입니다."),
            toolbar(
                button("취소", () => history(adapter)),
                button("이 버전으로 복원", restore, { primary: true, disabled: !diff.length }),
            ),
        ),
    );
}

function edit(adapter) {
    editor = createEditor(adapter);
    drawEditor();
}

async function loadCatalog(editing) {
    if (editing.loadingCatalog) return;
    editing.loadingCatalog = true;
    try {
        editing.catalog = await send("/app-tables");
        editing.outputs.APP_DB.schema = editing.catalog.schema;
    } catch (error) {
        editing.catalogError = error.message;
    } finally {
        editing.loadingCatalog = false;
    }
    if (editor === editing && editor.stage === 2 && editor.settings.output.source === "APP_DB") {
        const restoreFocus = document.activeElement?.dataset.outputMode === "APP_DB";
        drawEditor();
        if (restoreFocus) view.querySelector('[data-output-mode="APP_DB"]')?.focus();
    }
}

function drawEditor(error, field) {
    const app = editor.settings.output.source === "APP_DB";
    const connectionFailure = !app && error?.field?.startsWith("output.connection");
    const tableFailure = app && editor.newTable && error?.field?.startsWith("newTable");
    const context = {
        editor,
        status: node(
            "div",
            "homelab-status",
            error && !connectionFailure && !tableFailure ? notice(error.message, true) : null,
        ),
        redraw: drawEditor,
        refresh: () => {
            context.status.replaceChildren();
            refreshPreview(context);
        },
        checkConnection: (draft, signal) => send("/connection-check", { id: editor.adapter?.id, ...draft }, signal),
        validateTable: (draft, signal) => send("/app-tables/validate", draft, signal),
        reloadCatalog: () => {
            editor.catalogError = null;
            drawEditor();
        },
        save: () => saveSettings(context),
        cancel: () => {
            const { adapter } = editor;
            editor.password = undefined;
            if (editor.stage === 2) {
                const reset = createEditor(adapter);
                editor.outputs = reset.outputs;
                editor.settings.output = reset.settings.output;
                editor.newTable = null;
                editor.stage = 1;
                drawEditor();
                return;
            }
            editor = null;
            return adapter ? detail(adapter) : list();
        },
    };
    show(renderEditor(context), false);
    refreshPreview(context);
    if (app && editor.stage === 2 && !editor.catalog && !editor.catalogError) loadCatalog(editor);
    if (tableFailure) context.openTable(error);
    else if (connectionFailure) context.openConnection(error);
    else {
        const target = error ? focusError(view, error.field) : field && view.querySelector(`[data-field="${field}"]`);
        if (target) target.focus();
        else focusHeading();
    }
}

function refreshPreview(context) {
    if (!context.preview) return;
    currentPreview?.abort();
    const controller = new AbortController();
    currentPreview = controller;
    for (const row of context.steps ?? [])
        for (const step of row) {
            step.choices.replaceChildren();
            step.output.replaceChildren();
        }
    const { editor, preview } = context;
    if (editor.stage === 2 && editor.settings.output.source === "APP_DB" && !selectedAppTable(editor)) {
        preview.replaceChildren(muted("출력 테이블을 선택하거나 새 테이블을 정의하세요."));
        return;
    }
    const hasSample = editor.sample.trim() !== "";
    preview.setAttribute("aria-busy", String(hasSample));
    preview.replaceChildren(muted(hasSample ? "계산 중…" : "변환 설정에서 원본 JSON을 입력하면 값이 표시됩니다."));
    focusError(view);
    if (!hasSample) return;
    const timer = setTimeout(() => loadPreview(context, controller.signal), 180);
    controller.signal.addEventListener("abort", () => clearTimeout(timer), { once: true });
}

function paths(value, prefix = "") {
    if (!value || typeof value !== "object" || Array.isArray(value)) return [];
    return Object.keys(value)
        .filter((key) => key.trim() && !key.includes("."))
        .flatMap((key) => {
            const path = prefix + key;
            return [path, ...paths(value[key], path + ".")];
        });
}

async function previewSteps(context, signal) {
    const { editor, steps } = context;
    const { settings, sample } = editor;
    try {
        const rows = await send("/preview/steps", { settings, sample, includeOutput: false }, signal);
        if (signal.aborted) return;
        rows.forEach((row, i) => {
            row.forEach((result, j) => {
                const { choices, output } = steps[i][j];
                const input = j ? row[j - 1].json : sample;
                for (const path of paths(JSON.parse(input))) {
                    const option = node("option");
                    option.value = path;
                    choices.append(option);
                }
                output.replaceChildren(
                    muted("입력"),
                    code(input),
                    result.error ? notice(result.error, true) : muted("출력"),
                );
                if (result.json) output.append(code(result.json));
            });
        });
    } catch (error) {
        if (!signal.aborted) steps[0]?.[0]?.output.replaceChildren(notice(error.message, true));
    }
}

async function loadPreview(context, signal) {
    if (context.steps) void previewSteps(context, signal);
    const { editor, preview } = context;
    try {
        const data = await send(
            "/preview",
            {
                settings: editor.settings,
                sample: editor.sample,
                includeOutput: editor.stage === 2,
                newTable:
                    editor.stage === 2 && editor.settings.output.source === "APP_DB"
                        ? (editor.newTable ?? undefined)
                        : undefined,
            },
            signal,
        );
        if (!signal.aborted) preview.replaceChildren(previewValue(data));
    } catch (error) {
        if (signal.aborted) return;
        if (error.field?.startsWith("newTable") && context.openTable) {
            preview.replaceChildren(
                previewMessage(error),
                button("테이블 정의 수정", () => context.openTable(error)),
            );
            return;
        }
        const target = !context.status.hasChildNodes() && focusError(view, error.field);
        const stage = errorStage(error.field) ?? (error.field === "sample" ? 1 : null);
        const fix =
            !target && stage !== null && stage !== editor.stage
                ? button(stage === 0 ? "입력 설정 수정" : "변환 설정 수정", () => {
                      editor.stage = stage;
                      drawEditor(error);
                  })
                : null;
        preview.replaceChildren(previewMessage(error), fix ?? "");
    } finally {
        if (!signal.aborted) preview.setAttribute("aria-busy", "false");
    }
}

function saveSettings(context) {
    const { adapter, settings } = editor;
    const app = settings.output.source === "APP_DB";
    if (app && (!editor.catalog?.available || !selectedAppTable(editor))) {
        context.status.replaceChildren(notice("등록된 출력 테이블을 선택하거나 새 테이블을 정의하세요.", true));
        focusError(view, "output.table")?.focus();
        return;
    }
    if (!app && !hasConnection(editor)) {
        const field = settings.output.connection.host ? "output.connection.password" : "output.connection.host";
        context.openConnection({ field, message: "저장할 DB 연결을 설정하세요." });
        return;
    }
    return run(
        async () => {
            const saved = await send(adapter ? `/${adapter.id}/settings` : "", {
                version: adapter?.current.number,
                settings,
                password: app ? undefined : editor.password,
                newTable: app ? (editor.newTable ?? undefined) : undefined,
            });
            const message =
                saved.current.number === adapter?.current.number
                    ? !app && editor.password
                        ? "비밀번호를 교체했습니다. 설정 버전은 유지됩니다."
                        : "현재와 같은 설정입니다."
                    : `v${saved.current.number} 설정을 저장했습니다.`;
            editor.password = undefined;
            editor = null;
            complete(saved, message);
        },
        (error) => {
            if (error.field?.startsWith("output.connection") && editor.password) {
                editor.password = undefined;
                error.replacePassword = true;
            }
            editor.stage = errorStage(error.field) ?? editor.stage;
            drawEditor(error);
        },
        "설정을 저장하는 중입니다.",
    );
}

window.addEventListener("pagehide", () => {
    if (editor) editor.password = undefined;
    const dialog = root.querySelector("dialog[open]");
    const input = dialog?.querySelector('input[type="password"]');
    if (input) input.value = "";
    dialog?.close();
});
window.addEventListener("pageshow", (event) => {
    if (event.persisted && editor) drawEditor();
});

view.setAttribute("aria-busy", "false");
const initialAdapter = new URLSearchParams(window.location.search).get("adapterId") ?? window.history.state?.adapterId;
if (initialAdapter && /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(initialAdapter)) {
    const url = new URL(window.location.href);
    url.searchParams.delete("adapterId");
    window.history.replaceState(null, "", url);
    run(async () => detail(await send(`/${initialAdapter}`)), renderError);
} else {
    list();
}
