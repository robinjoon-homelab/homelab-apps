import { requestJson } from "/ui/api.js";
import { button, field, muted, node, notice, table, toolbar } from "./homelab-dom.js";

const root = document.querySelector("#homelab-requests");
const view = root.querySelector("#requests-view");
const params = new URLSearchParams(window.location.search);
const uuid = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
const requestId = params.get("requestId");
const initialAdapter = params.get("adapterId") ?? "";
const origin = params.get("fromAdapter") ?? initialAdapter;
const fromAdapter = uuid.test(origin) ? origin.toLowerCase() : "";
const pageNumber = Number(params.get("page"));
const statuses = new Map([
    ["PENDING", ["출력 대기", ""]],
    ["RETRYING", ["재시도 중", "warning"]],
    ["STORED", ["저장 완료", "success"]],
    ["FAILED", ["처리 실패", "danger"]],
]);
const selected = {
    adapter: uuid.test(initialAdapter) ? initialAdapter.toLowerCase() : "",
    status: statuses.has(params.get("status")) ? params.get("status") : "",
    page: Number.isSafeInteger(pageNumber) && pageNumber > 0 ? Math.min(pageNumber, 300) : 1,
};
let loading;
let adapterChoices;
const stages = new Map([
    ["INPUT", "입력"],
    ["SCHEMA", "스키마 검증"],
    ["TRANSFORM", "변환"],
    ["MAPPING", "컬럼 매핑"],
    ["QUEUE", "저장 대기열"],
    ["STORAGE", "DB 저장"],
]);
const koreaTime = new Intl.DateTimeFormat("ko-KR", {
    timeZone: "Asia/Seoul",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit",
    fractionalSecondDigits: 3,
    hourCycle: "h23",
});

function link(label, href, className = "ui-button") {
    const anchor = node("a", className, label);
    anchor.href = href;
    return anchor;
}

function screenUrl(page = selected.page, requestId) {
    const url = new URL(root.dataset.requests, window.location.href);
    if (selected.adapter) url.searchParams.set("adapterId", selected.adapter);
    if (selected.status) url.searchParams.set("status", selected.status);
    if (page > 1) url.searchParams.set("page", page);
    if (fromAdapter !== selected.adapter) url.searchParams.set("fromAdapter", fromAdapter);
    if (requestId) url.searchParams.set("requestId", requestId);
    return url;
}

function adapterLink() {
    const url = new URL(root.dataset.adapters, window.location.href);
    if (fromAdapter) url.searchParams.set("adapterId", fromAdapter);
    return link(fromAdapter ? "어댑터 상세로" : "어댑터 목록으로", url);
}

function listLink(requestId) {
    const url = screenUrl();
    url.hash = `request-${requestId}`;
    const back = link("최근 요청 목록", url);
    back.dataset.requestList = "";
    return back;
}

function receivedTime(value) {
    const date = new Date(value);
    const time = node("time", "", koreaTime.format(date));
    time.dateTime = date.toISOString();
    return time;
}

function badge(status) {
    const [label, tone] = statuses.get(status) ?? ["상태 미확인", ""];
    return node("span", tone ? `ui-badge ui-badge-${tone}` : "ui-badge", label);
}

function responseLabel(code) {
    if (code === 202) return "202 · 접수";
    return code > 0 ? String(code) : "미기록";
}

function stageSummary(summary) {
    if (summary.status !== "FAILED" && summary.status !== "RETRYING") return "—";
    return [stages.get(summary.stage), summary.reason].filter(Boolean).join(" · ") || "사유 미기록";
}

function requestRow(summary) {
    const open = link("상세 보기", screenUrl(selected.page, summary.id));
    open.id = "request-" + summary.id;
    open.setAttribute("aria-label", `${summary.id} 요청 상세 보기`);
    open.addEventListener("click", () => window.history.replaceState({ focusId: open.id }, ""));
    return [
        receivedTime(summary.receivedAt),
        node("div", "", node("strong", "", summary.adapterName), muted(`/ingest/${summary.slug}`)),
        node("code", "homelab-request-id", summary.id),
        responseLabel(summary.httpStatus),
        badge(summary.status),
        stageSummary(summary),
        open,
    ];
}

function snapshot(body, missing) {
    if (body.kind === "JSON" && typeof body.json === "string") {
        const pre = node("pre", "homelab-code");
        pre.textContent = body.json;
        pre.tabIndex = 0;
        return pre;
    }
    if (body.kind === "TOO_LARGE") return muted(body.reason || "본문이 표시 크기 한도를 초과했습니다.");
    if (body.kind === "UNAVAILABLE") return muted(body.reason || "본문을 표시할 수 없습니다.");
    return muted(missing);
}

function detailView(request) {
    const { summary, target, input, output } = request;
    let outputTitle = "기록 예정 컬럼 값 JSON";
    let explanation;
    let missingOutput = "보관된 출력값이 없습니다.";
    if (summary.status === "STORED") {
        outputTitle = "DB에 보낸 컬럼 값 JSON";
        explanation = "DB 자동 생성값과 트리거가 적용되기 전에 앱이 전달한 값입니다.";
    } else if (summary.status === "FAILED") {
        outputTitle = output.kind === "NONE" ? "출력 없음" : "DB에 보낼 예정이었던 값";
        if (output.kind === "NONE") {
            missingOutput = "출력값을 만들기 전에 처리가 실패했습니다.";
        } else if (summary.stage === "MAPPING") {
            explanation = "출력 타입 확인 중 실패해 DB에 보내지 못했습니다.";
        } else {
            explanation = "DB 저장 완료가 확인되지 않았습니다.";
        }
    }
    const targetName = [
        target.source === "APP_DB" ? "앱 DB" : "외부 PostgreSQL",
        target.database,
        `${target.schema}.${target.table}`,
    ]
        .filter(Boolean)
        .join(" · ");
    const fields = [
        ["요청 식별자", node("code", "homelab-request-id", summary.id)],
        ["수신 시각 (한국 시간)", receivedTime(summary.receivedAt)],
        ["어댑터 · 수신 경로", `${summary.adapterName} · /ingest/${summary.slug}`],
        ["처리 설정 버전", `v${summary.version}`],
        ["출력 대상", targetName],
        ["수신 응답", responseLabel(summary.httpStatus)],
        ["처리 상태", badge(summary.status)],
        ["처리 단계", stages.get(summary.stage) ?? "미기록"],
    ];
    if (summary.reason) fields.push(["처리 사유", summary.reason]);
    return [
        heading("요청 상세", listLink(summary.id)),
        node("div", "ui-panel", metadata(fields)),
        node(
            "div",
            "homelab-request-payloads",
            payloadPanel("입력 JSON", snapshot(input, "보관된 입력 JSON이 없습니다.")),
            payloadPanel(outputTitle, snapshot(output, missingOutput), explanation),
        ),
        muted("민감한 값은 ***로 가립니다. 표시 한도를 넘은 본문은 생략합니다."),
    ];
}

function heading(label, action) {
    const title = node("h1", "", label);
    title.tabIndex = -1;
    return node("div", "ui-page-head", title, action);
}

function metadata(entries) {
    return node(
        "dl",
        "homelab-facts",
        ...entries.flatMap(([name, value]) => [node("dt", "", name), node("dd", "", value)]),
    );
}

function payloadPanel(title, content, explanation) {
    return node("section", "ui-panel", node("h2", "", title), content, explanation && muted(explanation));
}

function emptyList(filtered, reset) {
    return node(
        "div",
        "ui-empty",
        node("strong", "", filtered ? "조건에 맞는 최근 요청이 없습니다." : "최근 요청이 없습니다."),
        filtered ? muted("다른 어댑터나 처리 상태를 선택하세요.") : muted("수신한 요청이 생기면 여기에 표시됩니다."),
        filtered ? toolbar(reset) : null,
    );
}

function filterBar(adapterChoices, change, refresh) {
    const statusChoices = Array.from(statuses, ([key, [label]]) => [key, label]);
    const adapter = field("어댑터", "adapter", selected.adapter, (value) => change("adapter", value), {
        type: "select",
        choices: [["", "전체 어댑터"], ...adapterChoices],
    });
    const status = field("처리 상태", "status", selected.status, (value) => change("status", value), {
        type: "select",
        choices: [["", "전체 상태"], ...statusChoices],
    });
    const reload = button("새로고침", refresh);
    reload.dataset.focus = "refresh";
    return node("div", "homelab-request-filters", adapter, status, reload);
}

function pagination(page, pages, count) {
    const nav = node(
        "nav",
        "ui-toolbar",
        page > 1 ? link("이전 페이지", screenUrl(page - 1)) : null,
        muted(`${page} / ${pages}페이지 · ${count}건`),
        page < pages ? link("다음 페이지", screenUrl(page + 1)) : null,
    );
    nav.setAttribute("aria-label", "최근 요청 페이지");
    return nav;
}

function requestTable(rows) {
    const container = table(
        [
            "수신 시각 (한국 시간)",
            "어댑터 · 수신 경로",
            "요청 식별자",
            "수신 응답",
            "처리 상태",
            "실패 단계와 요약",
            "상세",
        ],
        rows,
    );
    container.querySelector("table").setAttribute("aria-label", "최근 요청 목록");
    container.querySelector("th").setAttribute("aria-sort", "descending");
    return container;
}

function listView(result, adapterChoices, reload) {
    const isFiltered = Boolean(selected.adapter || selected.status);
    const pages = Math.max(1, Math.ceil(result.total / result.size));
    const applyFilters = (focus) => {
        selected.page = 1;
        window.history.replaceState(null, "", screenUrl());
        reload(focus);
    };
    const change = (key, value) => {
        selected[key] = value;
        applyFilters(key);
    };
    const reset = button("필터 초기화", () => {
        selected.adapter = "";
        selected.status = "";
        applyFilters("adapter");
    });
    const filters = filterBar(adapterChoices, change, () => reload("refresh"));
    if (isFiltered && result.items.length) filters.append(reset);
    const results = node("div", "homelab-fields");
    results.dataset.results = "";
    if (result.items.length) {
        results.append(requestTable(result.items.map(requestRow)), pagination(selected.page, pages, result.total));
    } else {
        results.append(emptyList(isFiltered, reset));
    }
    return [
        heading("최근 요청", adapterLink()),
        muted("앱 전체 최근 최대 300건 · 수신 시각 최신순 · 필터는 이 범위 안에서 적용됩니다."),
        filters,
        results,
    ];
}

function focusAfterLoad(key) {
    if (document.activeElement !== document.body && !view.contains(document.activeElement)) return;
    const focusId = window.location.hash.slice(1) || window.history.state?.focusId;
    const opener = focusId?.startsWith("request-") ? document.getElementById(focusId) : null;
    const control =
        key === "refresh"
            ? view.querySelector("[data-focus=refresh]")
            : [...view.querySelectorAll("[data-field]")].find((item) => item.dataset.field === key);
    (control ?? opener ?? view.querySelector("h1")).focus();
}

function loadFailure(error, id, retry) {
    let message = "요청 이력을 불러오지 못했습니다.";
    let action = button("다시 불러오기", retry);
    if ([200, 401, 403].includes(error.status)) {
        message = "관리자 로그인 상태와 요청 이력 조회 권한을 확인하세요.";
        action = link("페이지 다시 열기", screenUrl(selected.page, id));
    }
    if (id && error.status === 404) message = "이 요청은 현재 보관 중인 최근 300건에서 찾을 수 없습니다.";
    view.replaceChildren(
        heading(id ? "요청 상세" : "최근 요청", id ? listLink(id) : adapterLink()),
        notice(message, true),
        toolbar(action),
    );
    focusAfterLoad();
}

async function fetchPage(signal) {
    const url = new URL(root.dataset.api, window.location.href);
    if (selected.adapter) url.searchParams.set("adapterId", selected.adapter);
    if (selected.status) url.searchParams.set("status", selected.status);
    url.searchParams.set("size", "20");
    url.searchParams.set("page", selected.page);
    const page = await requestJson(url, { signal, cache: "no-store" });
    const last = Math.max(1, Math.ceil(page.total / page.size));
    if (!signal.aborted && selected.page > last) {
        selected.page = last;
        window.history.replaceState(null, "", screenUrl());
        if (page.total) return fetchPage(signal);
    }
    return page;
}

async function fetchAdapterChoices(signal) {
    const adapters = await requestJson(root.dataset.adapterApi, { signal, cache: "no-store" });
    return adapters.map(({ id, current }) => [id, current.settings.name]);
}

async function load(focus) {
    loading?.abort();
    const controller = new AbortController();
    const { signal } = controller;
    loading = controller;
    view.setAttribute("aria-busy", "true");
    view.querySelector("[data-results]")?.replaceChildren(muted("요청 이력을 불러오는 중입니다."));
    try {
        if (requestId !== null) {
            if (!uuid.test(requestId)) {
                view.replaceChildren(
                    heading("요청 상세", link("최근 요청 목록", screenUrl())),
                    notice("요청 식별자가 올바르지 않습니다.", true),
                );
            } else {
                const detail = await requestJson(`${root.dataset.api}/${requestId}`, { signal, cache: "no-store" });
                if (signal.aborted) return;
                view.replaceChildren(...detailView(detail));
            }
        } else {
            const [page, choices] = await Promise.all([
                fetchPage(signal),
                adapterChoices && focus !== "refresh" ? adapterChoices : fetchAdapterChoices(signal),
            ]);
            if (signal.aborted) return;
            adapterChoices = choices;
            const displayedChoices = [...choices];
            if (selected.adapter && !choices.some(([id]) => id === selected.adapter)) {
                displayedChoices.push([selected.adapter, page.items[0]?.adapterName ?? selected.adapter]);
            }
            view.replaceChildren(...listView(page, displayedChoices, load));
        }
        focusAfterLoad(focus);
    } catch (error) {
        if (!signal.aborted) {
            controller.abort();
            loadFailure(error, requestId, () => load());
        }
    } finally {
        if (loading === controller) view.setAttribute("aria-busy", "false");
    }
}

window.addEventListener("pagehide", () => {
    loading?.abort();
    adapterChoices = null;
    view.replaceChildren(muted("요청 이력을 불러오는 중입니다."));
});
window.addEventListener("pageshow", (event) => {
    if (event.persisted) load();
});
document.addEventListener("keydown", (event) => {
    if (event.key !== "Escape" || event.defaultPrevented || event.isComposing) return;
    const back = view.querySelector("[data-request-list]");
    if (back) window.location.assign(back.href);
});
load();
