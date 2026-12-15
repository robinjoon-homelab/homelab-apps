const sample = JSON.stringify({ device_id: "sensor", reading: 42 });
const settings = {
    name: "기온",
    slug: "temperature",
    input: [{ path: "device_id", type: "STRING", required: true }],
    sequences: [
        [
            { kind: "RENAME", path: "reading", argument: "value" },
            { kind: "REMOVE", path: "device_id" },
        ],
        [{ kind: "REMOVE", path: "reading" }],
    ],
    output: {
        source: "EXTERNAL",
        schema: "public",
        table: "original",
        connection: { host: "db", port: 5432, user: "reader", database: "lab", tls: null },
        credentialRef: { id: "stored" },
        columns: [{ column: "device_id", path: "device_id", source: "INPUT" }],
    },
};
const current = { settings, number: 1, changedAt: 1 };
const adapter = { id: "a", active: false, current, versions: [current] };
const changes = [];
let unavailable = false;
const view = document.querySelector("#homelab-view");
const status = document.querySelector("#status");

function assert(condition, message) {
    if (!condition) throw new Error(message);
}

function activePanel() {
    return document.querySelector("dialog[open]") ?? view;
}

function button(name) {
    return [...activePanel().querySelectorAll("button")].find((item) => item.textContent === name && !item.disabled);
}

function click(name) {
    const item = button(name);
    assert(item, `버튼 없음 · ${name}`);
    item.click();
}

function field(path) {
    return activePanel().querySelector(`[data-field="${path}"]`);
}

function enter(path, value) {
    const input = field(path);
    assert(input, `입력 없음 · ${path}`);
    input.value = value;
    input.dispatchEvent(new Event("input", { bubbles: true }));
}

async function until(check, message) {
    const deadline = performance.now() + 4000;
    while (!check()) {
        assert(performance.now() < deadline, message);
        await new Promise((resolve) => setTimeout(resolve, 25));
    }
}

function pass(label) {
    const line = document.createElement("li");
    line.textContent = label;
    document.querySelector("#results").append(line);
}

// Mutations reach only this in-memory adapter. A lost reply may follow a successful write.
window.fetch = async (url, init) => {
    if (url === "/fixtures" && init.method === "GET") return Response.json([adapter]);
    if (url.startsWith("/fixtures/a")) {
        changes.push([init.method, url]);
        if (url.endsWith("/state") && init.method === "POST") {
            adapter.active = JSON.parse(init.body).active;
            throw new TypeError("lost response");
        }
        if (url === "/fixtures/a" && init.method === "GET") {
            return unavailable ? Response.error() : Response.json(adapter);
        }
    }
    if (url === "/fixtures/preview/steps") {
        return Response.json([
            [{ json: '{"value":"sensor","reading":42}' }, { error: "device_id 없음" }],
            [{ json: '{"device_id":"sensor"}' }],
        ]);
    }
    if (url === "/fixtures/preview") {
        return Response.json({ field: "sequences.0.1.path", detail: "device_id 없음" }, { status: 422 });
    }
    throw new Error("예상하지 않은 요청");
};

async function lostResponse() {
    await until(() => button("상세 보기"), "목록 조회 실패");
    click("상세 보기");
    click("활성화");
    click("활성화");
    await until(() => button("비활성화"), "응답 유실 뒤 최신 실행 상태가 표시되지 않음");
    assert(view.querySelector('[role="alert"]'), "실패 사유 없음");
    unavailable = true;
    click("비활성화");
    click("비활성화");
    await until(() => button("다시 조회"), "상태 미확인 안내 없음");
    assert(!button("활성화") && !button("비활성화"), "이전 상태로 실행 버튼 노출");
    unavailable = false;
    click("다시 조회");
    await until(() => button("활성화"), "재조회 실패");
    const update = ["POST", "/fixtures/a/state"];
    const read = ["GET", "/fixtures/a"];
    assert(
        JSON.stringify(changes) === JSON.stringify([update, read, update, read, read]),
        "상태 변경 재전송 또는 조회 누락",
    );
    pass("A-17 · 변경 응답 유실, 상태 재조회 실패와 복구");
}

async function independentRows() {
    click("설정 편집");
    enter("name", "새 기온");
    click("변환 설정");
    enter("sample", sample);
    enter("sequences.0.0.path", "device_id");
    const output = () => field("sequences.1.0").querySelectorAll("pre");
    await until(
        () => output().length === 2 && view.querySelector(".homelab-preview [role=alert]"),
        "독립 행 결과 또는 병합 실패 안내 없음",
    );
    const [input, result] = output();
    assert(JSON.parse(input.textContent).reading === 42, "B 입력 원본 유실");
    const value = JSON.parse(result.textContent);
    assert(value.device_id === "sensor" && !("reading" in value), "B 최종 결과 오류");
    assert(field("sequences.0.1").querySelector('[role="alert"]'), "A2 오류 누락");
    const candidates = field("sequences.0.1.path").list.options;
    assert([...candidates].map((item) => item.value).join(",") === "value,reading", "A1 출력과 후보가 다름");
    assert(!view.querySelector(".homelab-preview pre"), "실패한 병합 결과 노출");
    pass("A-08 · A2 실패 시 B 유지, 직전 출력 후보와 병합 숨김");
}

async function cancelOutput() {
    click("출력 설정");
    enter("output.table", "draft");
    click("이전");
    click("출력 설정");
    assert(field("output.table").value === "draft", "이전 이동에서 출력 초안 유실");
    click("DB 연결 설정");
    click("비밀번호 교체");
    enter("output.connection.password", crypto.randomUUID());
    click("확인");
    await until(() => !document.querySelector("dialog[open]"), "연결 창 닫기 실패");
    click("편집 취소");
    assert(field("sample").value === sample, "샘플 유실");
    assert(field("sequences.0.0.path").value === "device_id", "처리기 초안 유실");
    click("이전");
    assert(field("name").value === "새 기온", "입력 초안 유실");
    click("변환 설정");
    click("출력 설정");
    assert(field("output.table").value === "original", "출력 초안이 남음");
    click("DB 연결 설정");
    assert(button("비밀번호 교체") && !activePanel().querySelector("input[type=password]"), "임시 암호가 남음");
    click("취소");
    pass("A-06 · 이전은 유지, 취소는 출력과 임시 암호만 폐기");
}

try {
    await import("/app/homelab.js");
    await lostResponse();
    await independentRows();
    await cancelOutput();
    status.textContent = "3건 통과";
} catch (error) {
    status.textContent = "실패 · " + error.message;
}
