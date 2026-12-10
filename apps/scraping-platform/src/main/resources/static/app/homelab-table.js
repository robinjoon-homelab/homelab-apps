import { button, field, focusError, muted, node, notice, toolbar } from "./homelab-dom.js";

const emptyColumn = () => ({ name: "", type: "" });
const parameterGroups = {
    NONE: "기본 타입",
    LENGTH: "길이 지정 가능",
    NUMERIC: "정밀도·소수 자릿수 지정 가능",
    TEMPORAL: "시간 정밀도 지정 가능",
};

function groupedChoices(types) {
    const groups = new Map();
    for (const type of types) {
        const group = parameterGroups[type.parameter] ?? "기타 타입";
        if (!groups.has(group)) groups.set(group, []);
        groups.get(group).push([type.type, type.label]);
    }
    return [["", "타입 선택"], ...Array.from(groups, ([label, options]) => ({ label, options }))];
}

function optionFields(column, type, path) {
    const fields = [];
    const number = (key, label, min, max) => {
        fields.push(
            field(
                label,
                path + "." + key,
                column[key] ?? "",
                (value) => {
                    if (value === "") delete column[key];
                    else column[key] = Number(value);
                },
                { type: "number", min, max },
            ),
        );
    };
    if (type.parameter === "LENGTH") number("length", "길이 (선택)", 1, 10485760);
    if (type.parameter === "NUMERIC") {
        number("precision", "정밀도 (선택)", 1, 1000);
        number("scale", "소수 자릿수 (선택)", -1000, 1000);
    }
    if (type.parameter === "TEMPORAL") number("precision", "초의 소수 자릿수 (선택)", 0, 6);
    if (type.allowsArray) {
        const choices = Array.from({ length: 7 }, (_, n) => [String(n), n ? `${n}차원 배열` : "단일 값"]);
        fields.push(
            field(
                "배열",
                path + ".arrayDimensions",
                column.arrayDimensions ?? 0,
                (value) => {
                    column.arrayDimensions = Number(value);
                },
                { type: "select", choices },
            ),
        );
    }
    return fields;
}

function columnEditor(draft, index, types, choices, remove) {
    let column = draft.columns[index];
    const path = `newTable.columns.${index}`;
    const options = node("div", "homelab-columns homelab-type-options");
    const updateOptions = () => {
        const type = types.find((item) => item.type === column.type);
        options.replaceChildren(...(type ? optionFields(column, type, path) : []));
    };
    updateOptions();
    return node(
        "div",
        "homelab-table-column",
        field(
            "컬럼 이름",
            path + ".name",
            column.name,
            (value) => {
                column.name = value;
            },
            { required: true },
        ),
        field(
            "PostgreSQL 타입",
            path + ".type",
            column.type,
            (value) => {
                column = { name: column.name, type: value };
                draft.columns[index] = column;
                updateOptions();
            },
            { type: "select", choices, required: true },
        ),
        button("삭제", () => remove(index), { title: `컬럼 ${index + 1} 삭제` }),
        options,
    );
}

function reconcileMappings(mappings, previous, selected) {
    const names = new Set(selected.map((column) => column.name));
    const before = new Set(previous.map((column) => column.name));
    const retained = mappings.filter((mapping) => names.has(mapping.column));
    const mapped = new Set(retained.map((mapping) => mapping.column));
    for (const { name, type } of selected) {
        if (!before.has(name) && !mapped.has(name) && !["SMALLSERIAL", "SERIAL", "BIGSERIAL"].includes(type))
            retained.push({ column: name, source: "TRANSFORMED", path: "" });
    }
    return retained;
}

function changeTable(output, previous, selected) {
    output.table = selected?.name ?? "";
    output.columns = reconcileMappings(output.columns, previous?.columns ?? [], selected?.columns ?? []);
}

export function selectedAppTable(editor) {
    return editor.newTable ?? editor.catalog?.tables.find((item) => item.name === editor.settings.output.table);
}

export function appTableSection(context) {
    const { editor } = context;
    const { output } = editor.settings;
    const { catalog } = editor;
    const section = node("div", "homelab-fields", node("h2", "", "앱 DB 연결"));
    if (!catalog) {
        section.append(
            editor.catalogError ? notice(editor.catalogError, true) : muted("출력 테이블 목록을 불러오는 중입니다."),
        );
        if (editor.catalogError) section.append(toolbar(button("다시 불러오기", context.reloadCatalog)));
        return section;
    }
    if (!catalog.available) {
        section.append(notice("앱 DB 출력에는 PostgreSQL이 필요합니다."));
        return section;
    }
    const target = selectedAppTable(editor);
    const select = field(
        "기존 출력 테이블",
        "output.table",
        editor.newTable ? "" : output.table,
        (name) => {
            const table = catalog.tables.find((item) => item.name === name);
            changeTable(output, target, table);
            editor.newTable = null;
            context.redraw();
            document.querySelector('#homelab-view [data-field="output.table"]')?.focus();
        },
        {
            type: "select",
            choices: [["", "기존 테이블 선택"], ...catalog.tables.map(({ name }) => [name, name])],
        },
    );
    const opener = button(editor.newTable ? "정의 수정" : "새 테이블", () => context.openTable());
    opener.dataset.tableDefinition = "";
    context.openTable = (error) =>
        openTableDialog(
            opener,
            editor.newTable,
            context,
            (definition) => {
                changeTable(output, target, definition);
                editor.newTable = definition;
                context.redraw();
                document.querySelector("#homelab-view [data-table-definition]")?.focus();
            },
            error,
        );
    section.append(
        node("p", "", catalog.database ? `배포에 연결된 PostgreSQL · ${catalog.database}` : "배포에 연결된 PostgreSQL"),
        node("h2", "", "기록 대상과 매핑"),
        muted(`출력 스키마 · ${catalog.schema}`),
        select,
    );
    if (!catalog.tables.length) section.append(muted("등록된 출력 테이블이 없습니다."));
    if (output.table && !target)
        section.append(notice("선택한 테이블이 등록 목록에 없습니다. 출력 테이블을 다시 선택하세요.", true));
    if (editor.newTable) section.append(node("p", "", `생성 예정 · ${editor.newTable.name}`));
    section.append(toolbar(opener));
    return section;
}

function openTableDialog(opener, initial, context, apply, initialError) {
    const draft = initial ? structuredClone(initial) : { name: "", columns: [emptyColumn()] };
    const dialog = node("dialog", "homelab-dialog homelab-table-dialog");
    const title = node("h2", "", initial ? "테이블 정의 수정" : "새 테이블");
    title.id = "homelab-table-title";
    dialog.setAttribute("aria-labelledby", title.id);
    const status = node("div", "homelab-status");
    const rows = node("div");
    const types = context.editor.catalog.types;
    const choices = groupedChoices(types);
    const name = field(
        "테이블 이름",
        "newTable.name",
        draft.name,
        (value) => {
            draft.name = value;
        },
        { required: true },
    );
    let confirmed = false;
    let validating;

    function clearFeedback() {
        validating?.abort();
        confirmButton.disabled = false;
        focusError(dialog);
        status.replaceChildren();
    }

    function report(error) {
        status.replaceChildren(notice(error.message, true));
        focusError(dialog, error.field)?.focus();
    }

    function renderColumns() {
        rows.replaceChildren(...draft.columns.map((_, index) => columnEditor(draft, index, types, choices, remove)));
    }

    function focusColumn(index) {
        const input = rows.children[index]?.querySelector("input");
        (input ?? add).focus();
    }

    function remove(index) {
        clearFeedback();
        draft.columns.splice(index, 1);
        renderColumns();
        focusColumn(Math.min(index, draft.columns.length - 1));
    }

    const add = button("컬럼 추가", () => {
        clearFeedback();
        draft.columns.push(emptyColumn());
        rows.append(columnEditor(draft, draft.columns.length - 1, types, choices, remove));
        focusColumn(draft.columns.length - 1);
    });
    add.dataset.field = "newTable.columns";
    async function confirm() {
        const invalid = dialog.querySelector("input:invalid, select:invalid");
        if (invalid) {
            report({ field: invalid.dataset.field, message: invalid.validationMessage });
            return;
        }
        clearFeedback();
        const controller = new AbortController();
        validating = controller;
        confirmButton.disabled = true;
        status.replaceChildren(notice("테이블 정의를 확인하는 중입니다."));
        try {
            await context.validateTable(draft, controller.signal);
            if (!dialog.open || controller.signal.aborted) return;
            confirmed = true;
            dialog.close();
        } catch (error) {
            if (dialog.open && !controller.signal.aborted) report(error);
        } finally {
            if (validating === controller) confirmButton.disabled = false;
        }
    }

    const confirmButton = button("확인", confirm, { primary: true });
    renderColumns();
    dialog.append(
        node(
            "div",
            "ui-page-head",
            title,
            button("닫기", () => dialog.close()),
        ),
        name,
        rows,
        toolbar(add),
        muted("확인하면 생성 예정 테이블로 표시합니다. 테이블은 설정을 저장할 때 만듭니다."),
        status,
        toolbar(
            button("취소", () => dialog.close()),
            confirmButton,
        ),
    );
    dialog.addEventListener("input", clearFeedback);
    dialog.addEventListener(
        "close",
        () => {
            validating?.abort();
            dialog.remove();
            if (confirmed) apply(draft);
            else opener.focus();
        },
        { once: true },
    );
    opener.closest("#homelab").append(dialog);
    dialog.showModal();
    if (initialError) report(initialError);
    else name.querySelector("input").focus();
}
