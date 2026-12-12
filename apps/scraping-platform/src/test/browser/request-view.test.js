// Run in a local app tab with orca eval --page <id> --expression "$(cat src/test/browser/request-view.test.js)".
// Render detached DOM so test values never reach the app, browser history or HTTP endpoints.
(async () => {
    const { requestRow, detailView, pageDate } = await import("/app/homelab-request-view.js");
    const expect = (condition, message) => {
        if (!condition) throw new Error(message);
    };
    const request = {
        receivedAt: "2026-01-01T15:00:00.005Z",
        adapterName: "가상 계측기",
        slug: "sensor",
        id: "55a2a9ab-1ccb-4463-ae86-aa5757399bc6",
        version: 2,
        httpStatus: 202,
    };
    const target = { source: "APP_DB", schema: "adapter_output", table: "readings" };
    const input = { kind: "JSON", json: '{"token":"***","label":"<em>text</em>","n":9007199254740993}' };
    const render = (summary, output) => {
        const detail = document.createElement("div");
        detail.replaceChildren(...detailView({ summary, input, output, target }));
        expect(detail.querySelector("pre").textContent === input.json, "가린 JSON의 원문과 정밀도 유지");
        expect(!detail.querySelector("em, button, form"), "이력은 읽기 전용 텍스트");
        return detail;
    };
    for (const [status, label] of [
        ["PENDING", "출력 대기"],
        ["RETRYING", "재시도 중"],
        ["STORED", "저장 완료"],
    ]) {
        const summary = { ...request, status, stage: status === "PENDING" ? "QUEUE" : "STORAGE" };
        const row = requestRow(summary, document.createElement("a"), false);
        expect(row.cells.length === 7 && row.cells[2].textContent === "202 · 접수", "수신 응답");
        expect(row.cells[3].textContent.includes(label), label);
        expect(row.cells[5].textContent === request.id, "요청 식별자");
        expect(row.querySelector("time").textContent === "00:00:00.005", "밀리초까지 한국 시간 표시");
        const detail = render(summary, { kind: "TOO_LARGE", json: "ignored" });
        expect(detail.textContent.includes(label) && !detail.textContent.includes("ignored"), "표시 한도 준수");
        expect(detail.textContent.includes("DB에 보낸") === (status === "STORED"), "전달 완료는 STORED만");
        expect(!detail.textContent.includes("null"), "빈 처리 사유");
    }
    const failure = { ...request, status: "FAILED", httpStatus: 400, stage: "SCHEMA", reason: "자료형 오류" };
    const detail = render(failure, { kind: "NONE" });
    for (const word of ["400", "처리 실패", "스키마 검증", "자료형 오류", "출력 없음"]) {
        expect(detail.textContent.includes(word), word);
    }
    const previous = { ...request, receivedAt: "2026-01-01T14:59:59.999Z" };
    expect(!pageDate([request, previous]), "한국 시간으로 자정을 넘긴 페이지에는 공통 일자가 없음");
    return "수신 응답, 저장 단계, 실패, JSON, 시각 통과";
})();
