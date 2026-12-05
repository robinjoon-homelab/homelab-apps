import { requestJson } from "/ui/api.js";
import { button, code, focusError, muted, node, notice, table, toolbar } from "./homelab-dom.js";
import { createEditor, errorStage, previewMessage, previewValue, renderEditor } from "./homelab-editor.js";
import { hasConnection } from "./homelab-connection.js";
import { selectedAppTable } from "./homelab-table.js";

const root = document.querySelector("#homelab");
const view = root.querySelector("#homelab-view");
const endpoint = root.dataset.api;
const requestsNav = document.querySelector("[data-requests-nav]");
const time = new Intl.DateTimeFormat("ko-KR", { dateStyle: "medium", timeStyle: "short" });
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
        error.field = field;
        throw error;
    }
}

function screen(title, actions, ...contents) {
    return node("section", "", node("div", "ui-page-head", node("h1", "", title), actions), ...contents);
}

function show(content) {
    currentPreview?.abort();
    view.replaceChildren(content);
    const entry = content.querySelector("[data-requests-entry]");
    if (requestsNav) requestsNav.href = entry?.href ?? root.dataset.requests;
    const adapterId = entry?.dataset.requestsEntry || null;
    if ((window.history.state?.adapterId ?? null) !== adapterId) {
        window.history.replaceState(adapterId ? { adapterId } : null, "");
    }
}

async function run(action, failure) {
    if (view.getAttribute("aria-busy") === "true") return;
    view.setAttribute("aria-busy", "true");
    view.inert = true;
    try {
        await action();
    } catch (error) {
        view.inert = false;
        failure(error);
    } finally {
        view.inert = false;
        view.setAttribute("aria-busy", "false");
    }
}

function renderError(error) {
    show(screen("어댑터 관리", button("다시 불러오기", list), notice(error.message, true)));
}

function date(version) {
    const timestamp = typeof version.changedAt === "number" ? version.changedAt * 1000 : version.changedAt;
    return time.format(new Date(timestamp));
}

function stateLabel(active) {
    return active ? "활성" : "비활성";
}

function badge(active) {
    return node("span", active ? "ui-badge ui-badge-success" : "ui-badge", stateLabel(active));
}

function listRow(adapter) {
    return [
        adapter.current.settings.name,
        badge(adapter.active),
        `v${adapter.current.number}`,
        date(adapter.current),
        toolbar(
            button("상세 보기", () => detail(adapter)),
            button("설정 편집", () => edit(adapter)),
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
            ? table(["이름", "실행 상태", "설정 버전", "최근 설정 변경", "관리"], adapters.map(listRow))
            : node("div", "ui-panel", muted("아직 어댑터가 없습니다."));
        show(
            screen(
                "어댑터 목록",
                toolbar(
                    recentRequests(),
                    button("새 어댑터", () => edit(null), { primary: true }),
                ),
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
                    ["최근 설정 변경", date(current)],
                    ["HTTP JSON 수신", `POST /ingest/${slug} · 입력 필드 ${input.length}개`],
                    ["변환", `시퀀스 ${sequences.length}개`],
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
            (error) => detail(adapter, error.message, true),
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
        `v${version.number}`,
        index === 0 ? "현재 설정" : "복원 가능",
        date(version),
        restored + summary,
        index > 0 ? button("비교 및 복원", () => restoreView(adapter, version)) : "",
    ];
}

function history(adapter) {
    show(
        screen(
            "설정 이력",
            button("상세", () => detail(adapter)),
            muted(`${adapter.current.settings.name} · 현재 설정 포함 최근 5개 보관`),
            table(
                ["버전", "상태", "시각", "변경", "작업"],
                adapter.versions.map((version, index) => historyRow(adapter, version, index)),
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
                detail(
                    updated,
                    changed
                        ? `v${source.number} 설정을 v${updated.current.number}으로 복원했습니다.`
                        : "이미 현재와 같은 설정입니다.",
                );
            },
            (failure) => restoreView(adapter, source, failure.message),
        );
    show(
        screen(
            "이전 버전 복원",
            button("이력", () => history(adapter)),
            muted(
                `현재 v${adapter.current.number} · 복원 원본 v${source.number} · 실행 상태 ${stateLabel(adapter.active)}`,
            ),
            error && notice(error, true),
            diff.length
                ? table(
                      ["설정", "현재", "복원할 값"],
                      diff.map(([label, before, after]) => [label, code(before), code(after)]),
                  )
                : muted("현재와 같은 설정입니다."),
            toolbar(
                button("취소", () => history(adapter)),
                button("이 버전으로 복원", restore, { primary: true }),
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

function drawEditor(error) {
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
            editor = null;
            return adapter ? detail(adapter) : list();
        },
    };
    show(renderEditor(context));
    refreshPreview(context);
    if (app && editor.stage === 2 && !editor.catalog && !editor.catalogError) loadCatalog(editor);
    if (tableFailure) context.openTable(error);
    else if (connectionFailure) context.openConnection(error);
    else if (error) focusError(view, error.field)?.focus();
}

function refreshPreview(context) {
    if (!context.preview) return;
    currentPreview?.abort();
    const controller = new AbortController();
    currentPreview = controller;
    const { editor, preview } = context;
    if (editor.stage === 2 && editor.settings.output.source === "APP_DB" && !selectedAppTable(editor)) {
        preview.replaceChildren(muted("출력 테이블을 선택하거나 새 테이블을 정의하세요."));
        return;
    }
    const hasSample = editor.sample.trim() !== "";
    preview.replaceChildren(muted(hasSample ? "계산 중…" : "변환 설정에서 원본 JSON 샘플을 입력하면 값이 표시됩니다."));
    focusError(view);
    if (!hasSample) return;
    const timer = setTimeout(() => loadPreview(context, controller.signal), 180);
    controller.signal.addEventListener("abort", () => clearTimeout(timer), { once: true });
}

async function loadPreview(context, signal) {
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
                    ? "현재와 같은 설정입니다."
                    : `v${saved.current.number} 설정을 저장했습니다.`;
            editor.password = undefined;
            editor = null;
            detail(saved, message);
        },
        (error) => {
            editor.stage = errorStage(error.field) ?? editor.stage;
            drawEditor(error);
        },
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
