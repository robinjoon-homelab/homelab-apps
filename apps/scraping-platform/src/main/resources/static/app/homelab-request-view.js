import { code, muted, node, notice } from "./homelab-dom.js";

export const statuses = new Map([
    ["PENDING", ["출력 대기", "pending", "◷"]],
    ["RETRYING", ["재시도 중", "retry", "↻"]],
    ["STORED", ["저장 완료", "stored", "✓"]],
    ["FAILED", ["처리 실패", "failed", "!"]],
]);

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
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit",
    fractionalSecondDigits: 3,
    hourCycle: "h23",
});
const koreaDate = new Intl.DateTimeFormat("ko-KR", { timeZone: "Asia/Seoul", dateStyle: "medium" });

export function pageDate(items) {
    const date = koreaDate.format(new Date(items[0].receivedAt));
    return date === koreaDate.format(new Date(items.at(-1).receivedAt)) ? date : "";
}

function receivedTime(value, includeDate) {
    const date = new Date(value);
    const day = koreaDate.format(date);
    const time = node(
        "time",
        "homelab-time",
        includeDate ? node("span", "ui-muted", day) : null,
        koreaTime.format(date),
    );
    time.dateTime = date.toISOString();
    time.title = `${day} ${koreaTime.format(date)} (한국 시간)`;
    return time;
}

function badge(status) {
    const [label, tone, symbol] = statuses.get(status) ?? ["상태 미확인", "pending", "?"];
    const icon = node("span", "", symbol);
    icon.setAttribute("aria-hidden", "true");
    return node("span", `request-status request-${tone}`, icon, label);
}

function responseLabel(code) {
    if (code === 202) return "202 · 접수";
    return code > 0 ? String(code) : "미기록";
}

function stageSummary(summary) {
    if (summary.status !== "FAILED" && summary.status !== "RETRYING") return null;
    return node(
        "div",
        "request-reason",
        node("strong", "", stages.get(summary.stage) ?? "단계 미기록"),
        node("span", "ui-muted", summary.reason || "사유 미기록"),
    );
}

export function requestRow(summary, open, includeDate) {
    const time = receivedTime(summary.receivedAt, includeDate);
    open.setAttribute("aria-label", `${summary.adapterName} ${time.title} 요청 상세, 요청 ID ${summary.id}`);
    const cells = [
        time,
        node(
            "div",
            "",
            node("strong", "", summary.adapterName),
            node("code", "request-route", `/ingest/${summary.slug}`),
        ),
        responseLabel(summary.httpStatus),
        badge(summary.status),
        stageSummary(summary) ?? node("span", "ui-muted", "—"),
        node("code", "request-id", summary.id),
        open,
    ];
    return node("tr", "", ...cells.map((value) => node("td", "", value)));
}

function snapshot(body, missing) {
    if (body.kind === "JSON" && typeof body.json === "string") {
        // The history API has already masked and bounded this text. Keep its exact numeric values and escaping.
        return code(body.json);
    }
    if (body.kind === "TOO_LARGE") return muted(body.reason || "본문이 표시 크기 한도를 초과했습니다.");
    if (body.kind === "UNAVAILABLE") return muted(body.reason || "본문을 표시할 수 없습니다.");
    return muted(missing);
}

function outputPanel(summary, output) {
    if (summary.status === "STORED") {
        return payloadPanel(
            "DB에 보낸 컬럼 값 JSON",
            snapshot(output, "보관된 출력값이 없습니다."),
            "DB 자동 생성값과 트리거가 적용되기 전에 앱이 전달한 값입니다.",
        );
    }
    if (summary.status === "RETRYING") {
        return payloadPanel(
            "재시도 중인 컬럼 값 JSON",
            snapshot(output, "보관된 출력값이 없습니다."),
            "DB가 이미 수신했을 수 있습니다. 중복 전달을 피하려면 직접 다시 보내지 마세요. 서버가 자동으로 다시 시도합니다. 이력을 새로고침해 저장 결과를 확인하세요.",
        );
    }
    if (summary.status === "FAILED") {
        if (output.kind === "NONE")
            return payloadPanel("출력 없음", muted("출력값을 만들기 전에 처리가 실패했습니다."));
        return payloadPanel(
            "DB에 보낼 예정이었던 값",
            snapshot(output, "보관된 출력값이 없습니다."),
            summary.stage === "MAPPING"
                ? "출력 타입 확인 중 실패해 DB에 보내지 못했습니다."
                : "DB 저장 완료가 확인되지 않았습니다.",
        );
    }
    return payloadPanel("기록 예정 컬럼 값 JSON", snapshot(output, "보관된 출력값이 없습니다."));
}

function metadata(entries, className) {
    return node(
        "dl",
        className,
        ...entries.map(([name, value]) => node("div", "", node("dt", "", name), node("dd", "", value))),
    );
}

function payloadPanel(title, content, explanation) {
    return node("section", "request-payload", node("h2", "", title), content, explanation && muted(explanation));
}

function outcomeNote(summary) {
    if (summary.status === "RETRYING") {
        return notice(summary.reason || "DB 저장 결과를 확인하지 못해 서버가 자동으로 다시 시도합니다.");
    }
    if (summary.status === "PENDING") return muted("대기열에 접수했습니다. 이력을 새로고침해 저장 결과를 확인하세요.");
    if (summary.reason || summary.status === "FAILED") return notice(summary.reason || "처리 사유 미기록", true);
    return null;
}

export function detailView({ summary, target, input, output }) {
    const targetName = [
        target.source === "APP_DB" ? "앱 DB" : "외부 PostgreSQL",
        target.database,
        `${target.schema}.${target.table}`,
    ]
        .filter(Boolean)
        .join(" · ");
    return [
        metadata(
            [
                ["수신 응답", responseLabel(summary.httpStatus)],
                ["처리 상태", badge(summary.status)],
                ["처리 단계", stages.get(summary.stage) ?? "미기록"],
            ],
            "request-outcome",
        ),
        outcomeNote(summary),
        metadata(
            [
                ["수신 시각", node("span", "", receivedTime(summary.receivedAt, true), " (한국 시간)")],
                ["수신 경로", node("code", "", `/ingest/${summary.slug}`)],
                ["요청 ID", node("code", "request-id", summary.id)],
                ["처리 설정", `v${summary.version}`],
                ["출력 대상", targetName],
            ],
            "request-meta",
        ),
        node(
            "div",
            "homelab-request-payloads",
            payloadPanel("입력 JSON", snapshot(input, "보관된 입력 JSON이 없습니다.")),
            outputPanel(summary, output),
        ),
        muted("민감한 값은 ***로 가립니다. 표시 한도 4 KiB를 넘은 본문은 생략합니다."),
    ].filter(Boolean);
}
