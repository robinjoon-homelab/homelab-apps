import { button, field, focusError, muted, node, notice, toolbar } from "./homelab-dom.js";

const prefix = "output.connection.";
function sameTarget(left, right) {
    return (
        right &&
        left.host.toLowerCase() === right.host.toLowerCase() &&
        left.port === right.port &&
        left.database === right.database &&
        left.user === right.user &&
        (left.tls ?? null) === (right.tls ?? null)
    );
}

function hasStoredPassword(editor, connection) {
    const saved = editor.adapter?.current.settings.output;
    return sameTarget(connection, saved?.connection) && Boolean(saved.credentialRef || saved.connection.passwordEnv);
}

export function hasConnection(editor) {
    return Boolean(editor.password || hasStoredPassword(editor, editor.settings.output.connection));
}

function connectionError(connection, password, hasPassword) {
    const error = (key, message) => ({ field: prefix + key, message });
    if (!/^[a-zA-Z0-9][a-zA-Z0-9.-]{0,252}$/.test(connection.host)) {
        return error("host", "호스트 이름 또는 IPv4 주소를 입력하세요.");
    }
    if (!Number.isInteger(connection.port) || connection.port < 1 || connection.port > 65535) {
        return error("port", "포트 번호는 1~65535입니다.");
    }
    if (!/^[a-zA-Z0-9_-]{1,63}$/.test(connection.database)) {
        return error("database", "영문, 숫자, 밑줄, 하이픈으로 DB 이름을 입력하세요.");
    }
    const bytes = new TextEncoder();
    if (!connection.user.trim() || bytes.encode(connection.user).length > 63 || /\p{Cc}/u.test(connection.user)) {
        return error("user", "DB 사용자를 1~63바이트로 입력하세요.");
    }
    if (!hasPassword && !password) return error("password", "이 연결에 사용할 새 비밀번호를 입력하세요.");
    if (password && bytes.encode(password).length > 4096)
        return error("password", "비밀번호는 4096바이트까지 입력하세요.");
    return null;
}

function openConnectionDialog(context, opener, applied, initialError) {
    const { editor } = context;
    const { output } = editor.settings;
    let connection = { ...output.connection };
    const replacing = Boolean(editor.password || initialError?.replacePassword);
    const dialog = node("dialog", "homelab-dialog homelab-connection-dialog");
    const title = node("h2", "", "DB 연결 설정");
    title.id = "homelab-connection-title";
    dialog.setAttribute("aria-labelledby", title.id);
    const status = node("div", "homelab-status");
    const passwordArea = node("div");
    const passwordField = field("새 비밀번호", prefix + "password", "", clearFeedback, {
        type: "password",
        autocomplete: "new-password",
    });
    const input = passwordField.querySelector("input");
    const check = button("연결 확인", checkConnection);
    let checking;

    function clearFeedback() {
        checking?.abort();
        check.disabled = false;
        status.replaceChildren();
        focusError(dialog);
    }

    function updatePasswordArea() {
        input.value = "";
        if (replacing || initialError?.field === prefix + "password" || !hasStoredPassword(editor, connection)) {
            passwordArea.replaceChildren(passwordField);
            return;
        }
        const replace = button("비밀번호 교체", () => {
            clearFeedback();
            passwordArea.replaceChildren(passwordField);
            input.focus();
        });
        replace.dataset.field = prefix + "password";
        const state = "등록됨";
        passwordArea.replaceChildren(toolbar(node("span", "", `비밀번호 · ${state}`), replace));
    }

    function connectionField(label, key, options = {}, parse = String) {
        return field(
            label,
            prefix + key,
            key === "tls" ? (connection.tls ?? "prefer") : (connection[key] ?? ""),
            (value) => {
                const next = { ...connection, [key]: parse(value) };
                const changedTarget = !sameTarget(connection, next);
                connection = next;
                clearFeedback();
                if (changedTarget) updatePasswordArea();
            },
            options,
        );
    }

    function report(error) {
        if (error.field === prefix + "password" && sameTarget(connection, output.connection) && editor.password) {
            passwordArea.replaceChildren(passwordField);
        }
        status.replaceChildren(notice(error.message, true));
        focusError(dialog, error.field)?.focus();
        if (error.field === prefix + "host" && error.message.includes("포트"))
            dialog.querySelector('[data-field="output.connection.port"]').setAttribute("aria-invalid", "true");
    }

    function candidate() {
        const editingPassword = passwordArea.contains(input);
        const password = editingPassword ? input.value : undefined;
        const error = connectionError(connection, password, !editingPassword && hasStoredPassword(editor, connection));
        if (error) {
            report(error);
            return null;
        }
        return { connection, password };
    }

    async function checkConnection() {
        const draft = candidate();
        if (!draft) return;
        clearFeedback();
        const controller = new AbortController();
        checking = controller;
        check.disabled = true;
        status.replaceChildren(notice("DB 연결을 확인하는 중입니다."));
        try {
            await context.checkConnection(draft, controller.signal);
            if (dialog.open && !controller.signal.aborted)
                status.replaceChildren(notice("DB에 연결했습니다. 설정 저장 전입니다."));
        } catch (error) {
            if (dialog.open && !controller.signal.aborted) report(error);
        } finally {
            if (checking === controller) check.disabled = false;
        }
    }

    function confirm() {
        const draft = candidate();
        if (!draft) return;
        output.connection = draft.connection;
        editor.password = draft.password;
        applied();
        dialog.close();
    }

    updatePasswordArea();
    dialog.append(
        node(
            "div",
            "ui-page-head",
            title,
            button("닫기", () => dialog.close()),
        ),
        node(
            "div",
            "homelab-columns",
            connectionField("호스트", "host"),
            connectionField("포트", "port", { type: "number", min: 1, max: 65535 }, Number),
            connectionField("데이터베이스", "database"),
            connectionField("사용자", "user"),
        ),
        connectionField(
            "TLS",
            "tls",
            {
                type: "select",
                choices: [
                    ["prefer", "TLS 우선 (기본)"],
                    ["true", "서버 인증서와 호스트명 확인"],
                    ["false", "사용 안 함"],
                ],
                hint: "인증서 확인 시 서버에 등록된 신뢰 CA로 인증서와 호스트명을 검증합니다. TLS 우선은 가능하면 암호화하며 인증서와 호스트명은 검증하지 않습니다. TLS를 지원하지 않는 서버에는 평문으로 연결될 수 있습니다.",
            },
            (value) => (value === "prefer" ? null : value === "true"),
        ),
        passwordArea,
        muted("호스트, 포트, 데이터베이스, 사용자 또는 TLS 설정을 바꾸면 새 비밀번호가 필요합니다."),
        status,
        node(
            "div",
            "ui-page-head",
            check,
            toolbar(
                button("취소", () => dialog.close()),
                button("확인", confirm, { primary: true }),
            ),
        ),
    );
    dialog.addEventListener(
        "close",
        () => {
            checking?.abort();
            input.value = "";
            applied();
            dialog.remove();
            opener.focus();
        },
        { once: true },
    );
    opener.closest("#homelab").append(dialog);
    dialog.showModal();
    if (initialError) report(initialError);
    else dialog.querySelector("[data-field]").focus();
}

export function connectionSection(context) {
    const { editor } = context;
    const summary = node("p");
    const configure = button("DB 연결 설정", () => context.openConnection());
    const updateSummary = () => {
        const connection = editor.settings.output.connection;
        if (!hasConnection(editor)) {
            summary.textContent = "미등록";
            return;
        }
        const savedHost = editor.adapter?.current.settings.output.connection?.host;
        const pending = editor.password || savedHost !== connection.host;
        summary.textContent = `${connection.database} / ${connection.host}:${connection.port}${pending ? " · 저장 전" : ""}`;
    };
    context.openConnection = (error) => openConnectionDialog(context, configure, updateSummary, error);
    updateSummary();
    return node("div", "homelab-fields", node("h2", "", "DB 연결"), node("div", "ui-page-head", summary, configure));
}
