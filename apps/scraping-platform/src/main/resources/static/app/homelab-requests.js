import { requestJson } from "/ui/api.js";
import { button, muted, node, notice, toolbar } from "./homelab-dom.js";
import { detailView, pageDate, requestRow, statuses } from "./homelab-request-view.js";

const root = document.querySelector("#homelab-requests");
const view = root.querySelector("#requests-view");
const heading = root.querySelector("h1");
const progress = root.querySelector("#request-progress");
const refresh = root.querySelector("#request-refresh");
const feedback = view.querySelector("#request-feedback");
const results = view.querySelector("#request-results");
const region = results?.querySelector(".ui-table-wrap");
const adapter = root.querySelector("[name=adapterId]");
const status = root.querySelector("[name=status]");
const reset = root.querySelector("#request-reset");
const columns = root.querySelector("#request-columns");
const back = root.querySelector("#request-back");
const params = new URLSearchParams(window.location.search);
const uuid = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
const requestId = params.get("requestId");
const initialAdapter = params.get("adapterId") ?? "";
const origin = params.get("fromAdapter") ?? initialAdapter;
const fromAdapter = uuid.test(origin) ? origin.toLowerCase() : "";
const pageNumber = Number(params.get("page"));
const pageSize = 20;
const selected = {
    adapter: uuid.test(initialAdapter) ? initialAdapter.toLowerCase() : "",
    status: statuses.has(params.get("status")) ? params.get("status") : "",
    page: Number.isSafeInteger(pageNumber) && pageNumber > 0 ? Math.min(pageNumber, 300 / pageSize) : 1,
    full: params.get("columns") === "all",
};
let loading;

function filteredUrl(path) {
    const url = new URL(path, window.location.href);
    if (selected.adapter) url.searchParams.set("adapterId", selected.adapter);
    if (selected.status) url.searchParams.set("status", selected.status);
    return url;
}

function screenUrl(page = selected.page, id) {
    const url = filteredUrl(root.dataset.requests);
    if (page > 1) url.searchParams.set("page", page);
    if (fromAdapter !== selected.adapter) url.searchParams.set("fromAdapter", fromAdapter);
    if (selected.full) url.searchParams.set("columns", "all");
    if (id) url.searchParams.set("requestId", id);
    return url;
}

function link(label, href, className = "ui-button") {
    const anchor = node("a", className, label);
    anchor.href = href;
    return anchor;
}

function detailLink(item) {
    const open = link("상세", screenUrl(selected.page, item.id), "homelab-link request-open");
    open.id = "request-" + item.id;
    open.addEventListener("click", () => {
        const position = { focusId: open.id, top: region.scrollTop, left: region.scrollLeft, y: window.scrollY };
        window.history.replaceState(position, "", screenUrl());
        // A link back from detail creates a new history entry, unlike the browser's Back button.
        try {
            sessionStorage.setItem("request-position", JSON.stringify(position));
        } catch {
            // With storage disabled, the fragment still identifies the request.
        }
    });
    return open;
}

function focusAfterLoad() {
    if (document.activeElement !== document.body && !view.contains(document.activeElement)) return;
    const focusId = window.location.hash.slice(1) || window.history.state?.focusId;
    const opener = focusId?.startsWith("request-") ? document.getElementById(focusId) : null;
    if (!opener || !region) {
        heading.focus();
        return;
    }
    let position = window.history.state;
    if (!position) {
        try {
            position = JSON.parse(sessionStorage.getItem("request-position"));
        } catch {
            // Browser privacy settings may block storage.
        }
    }
    if (position?.focusId === opener.id) {
        region.scrollTo(position.left, position.top);
        window.scrollTo(0, position.y);
    }
    opener.focus({ preventScroll: true });
    opener.scrollIntoView({ block: "nearest", inline: "nearest" });
}

function pagination(page) {
    const start = (selected.page - 1) * pageSize;
    const pages = Math.ceil(page.total / pageSize);
    const controls = toolbar(
        selected.page > 1 ? link("이전 페이지", screenUrl(selected.page - 1)) : null,
        node("span", "", `${selected.page} / ${pages}`),
        selected.page < pages ? link("다음 페이지", screenUrl(selected.page + 1)) : null,
    );
    const range = muted(`${page.total}건 중 ${start + 1}–${start + page.items.length}건`);
    results.querySelector("nav").replaceChildren(range, ...(pages > 1 ? [controls] : []));
}

function updateColumns() {
    results.classList.toggle("request-full", selected.full);
    columns.textContent = selected.full ? "요약 행" : "전체 7열";
    columns.setAttribute("aria-pressed", String(selected.full));
}

function renderPage(page) {
    if (!page.items.length) {
        const empty = selected.adapter || selected.status;
        feedback.append(
            node(
                "div",
                "ui-empty",
                node("strong", "", empty ? "조건에 맞는 최근 요청이 없습니다." : "최근 요청이 없습니다."),
                muted(
                    empty ? "필터를 초기화하거나 다른 조건을 선택하세요." : "수신한 요청이 생기면 여기에 표시됩니다.",
                ),
            ),
        );
        return;
    }
    const day = pageDate(page.items);
    results
        .querySelector("#request-count")
        .replaceChildren(
            node("strong", "", `${page.total}건`),
            node("span", "ui-muted", day ? `${day} · 한국 시간` : "한국 시간"),
        );
    updateColumns();
    results
        .querySelector("tbody")
        .replaceChildren(...page.items.map((item) => requestRow(item, detailLink(item), !day)));
    pagination(page);
    results.hidden = false;
    region.scrollTo(0, 0);
}

function chooseAdapters(choices, fallback) {
    const options = [
        new Option("전체 어댑터", ""),
        ...choices.map(({ id, current }) => new Option(current.settings.name, id)),
    ];
    if (selected.adapter && !choices.some(({ id }) => id === selected.adapter)) {
        options.push(new Option(fallback ?? selected.adapter, selected.adapter));
    }
    adapter.replaceChildren(...options);
    adapter.value = selected.adapter;
}

function applyFilters() {
    selected.adapter = adapter.value;
    selected.status = status.value;
    selected.page = 1;
    reset.hidden = !selected.adapter && !selected.status;
    window.history.replaceState(null, "", screenUrl());
    load();
}

function setupList() {
    window.addEventListener("resize", () => {
        const focused = document.activeElement;
        if (focused?.matches(".request-open")) focused.scrollIntoView({ block: "nearest", inline: "nearest" });
    });
    if (params.has("page") && pageNumber !== selected.page) window.history.replaceState(null, "", screenUrl());
    chooseAdapters([]);
    status.value = selected.status;
    reset.hidden = !selected.adapter && !selected.status;
    adapter.addEventListener("change", applyFilters);
    status.addEventListener("change", applyFilters);
    reset.addEventListener("click", () => {
        adapter.value = "";
        status.value = "";
        (adapter.disabled ? status : adapter).focus();
        applyFilters();
    });
    columns.addEventListener("click", () => {
        selected.full = !selected.full;
        updateColumns();
        window.history.replaceState(null, "", screenUrl());
        for (const anchor of results.querySelectorAll("a")) {
            const url = new URL(anchor.href);
            if (selected.full) url.searchParams.set("columns", "all");
            else url.searchParams.delete("columns");
            anchor.href = url;
        }
    });
    const returnTo = root.querySelector("#adapter-back");
    if (fromAdapter) {
        const url = new URL(root.dataset.adapters, window.location.href);
        url.searchParams.set("adapterId", fromAdapter);
        returnTo.href = url;
        returnTo.hidden = false;
    }
}

function setupDetail() {
    const url = screenUrl();
    if (uuid.test(requestId)) url.hash = `request-${requestId.toLowerCase()}`;
    back.href = url;
    document.addEventListener("keydown", (event) => {
        if (event.key === "Escape" && !event.defaultPrevented && !event.isComposing) window.location.assign(back.href);
    });
}

async function fetchPage(signal) {
    const url = filteredUrl(root.dataset.api);
    url.searchParams.set("size", pageSize);
    url.searchParams.set("page", selected.page);
    const page = await requestJson(url, { signal, cache: "no-store" });
    const last = Math.max(1, Math.ceil(page.total / pageSize));
    if (!signal.aborted && selected.page > last) {
        selected.page = last;
        window.history.replaceState(null, "", screenUrl());
        if (page.total) return fetchPage(signal);
    }
    return page;
}

async function loadList(signal, refreshChoices) {
    const [page, choices] = await Promise.all([
        fetchPage(signal),
        adapter.disabled || refreshChoices ? requestJson(root.dataset.adapterApi, { signal, cache: "no-store" }) : null,
    ]);
    if (signal.aborted) return;
    if (choices) {
        chooseAdapters(choices, page.items[0]?.adapterName);
        adapter.disabled = false;
    }
    renderPage(page);
    progress.textContent = `최근 요청 ${page.total}건, ${selected.page}페이지`;
}

async function loadDetail(signal) {
    const detail = await requestJson(`${root.dataset.api}/${requestId}`, { signal, cache: "no-store" });
    if (signal.aborted) return;
    heading.textContent = `${detail.summary.adapterName} 요청 상세`;
    feedback.replaceChildren(...detailView(detail));
    progress.textContent = "요청 상세 조회 완료";
}

function loadFailure(error) {
    let message = "이력을 불러오지 못했습니다. 선택한 조건은 유지됩니다.";
    let action = button("다시 불러오기", () => load(true));
    if ([200, 401, 403].includes(error.status)) {
        message = "관리자 로그인 상태와 요청 이력 조회 권한을 확인하세요.";
        action = link("페이지 다시 열기", screenUrl(selected.page, requestId));
    } else if (back && error.status === 404) {
        message = "이 요청은 현재 보관 중인 최근 300건에서 찾을 수 없습니다.";
    }
    feedback.replaceChildren(notice(message, true), toolbar(action));
    progress.textContent = "조회 실패";
}

function clearResults() {
    view.setAttribute("aria-busy", "true");
    refresh.disabled = true;
    progress.textContent = "요청 이력을 불러오는 중입니다.";
    feedback.replaceChildren();
    if (back) heading.textContent = "요청 상세";
    if (results) {
        results.hidden = true;
        region.querySelector("tbody").replaceChildren();
    }
}

async function load(reload = false) {
    if (back && !uuid.test(requestId)) {
        view.setAttribute("aria-busy", "false");
        progress.textContent = "";
        feedback.replaceChildren(notice("요청 식별자가 올바르지 않습니다.", true));
        heading.focus();
        return;
    }
    loading?.abort();
    const controller = new AbortController();
    const { signal } = controller;
    loading = controller;
    clearResults();
    try {
        if (back) await loadDetail(signal);
        else await loadList(signal, reload);
    } catch (error) {
        if (signal.aborted) return;
        controller.abort();
        loadFailure(error);
    } finally {
        if (loading === controller) {
            view.setAttribute("aria-busy", "false");
            refresh.disabled = false;
            if (reload && document.activeElement === document.body) refresh.focus();
            else if (!reload) focusAfterLoad();
        }
    }
}

window.addEventListener("pagehide", () => {
    loading?.abort();
    loading = null;
    clearResults();
    if (adapter) {
        chooseAdapters([]);
        adapter.disabled = true;
    }
});
window.addEventListener("pageshow", (event) => {
    if (event.persisted) load();
});
refresh.addEventListener("click", () => load(true));
if (back) setupDetail();
else setupList();
load();
