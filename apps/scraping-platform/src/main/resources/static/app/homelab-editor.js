import { button, code, field, muted, node, notice, toolbar } from "./homelab-dom.js";
import { connectionSection } from "./homelab-connection.js";
import { appTableSection, selectedAppTable } from "./homelab-table.js";

const stages = ["입력", "변환", "출력"];
const types = [
    ["STRING", "문자열"],
    ["NUMBER", "숫자"],
    ["BOOLEAN", "불리언"],
    ["OBJECT", "객체"],
    ["ARRAY", "배열"],
    ["NULL", "null"],
];
const processors = [
    ["EXTRACT", "하위 필드 추출"],
    ["REMOVE", "필드 제거"],
    ["COPY", "필드 복제"],
    ["RENAME", "키 이름 변경"],
    ["CONVERT", "값 변형"],
];
const conversions = [
    ["NUMBER", "숫자로 변환"],
    ["STRING", "문자열로 변환"],
    ["BOOLEAN", "불리언으로 변환"],
    ["TRIM", "앞뒤 공백 제거"],
    ["UPPERCASE", "대문자로 변환"],
    ["LOWERCASE", "소문자로 변환"],
];
const sources = [
    ["INPUT", "입력 JSON"],
    ["TRANSFORMED", "변환 결과 JSON"],
];
const newProcessor = () => ({ kind: "EXTRACT", path: "", argument: "" });
const newMapping = () => ({ column: "", source: "TRANSFORMED", path: "" });

function emptyExternalOutput() {
    return {
        source: "EXTERNAL",
        connection: { host: "", port: 5432, database: "", user: "", tls: null },
        schema: "public",
        table: "",
        columns: [],
    };
}

function emptySettings() {
    return {
        name: "",
        slug: "",
        input: [],
        sequences: [[newProcessor()]],
        output: emptyExternalOutput(),
    };
}

export function createEditor(adapter) {
    const settings = adapter ? structuredClone(adapter.current.settings) : emptySettings();
    // 서버가 현재 버전에서 자격을 찾으므로 편집이나 미리보기에는 참조가 필요 없다.
    delete settings.output.credentialRef;
    if (settings.output.connection) delete settings.output.connection.passwordEnv;
    const appMode = settings.output.source === "APP_DB";
    return {
        adapter,
        settings,
        outputs: {
            EXTERNAL: appMode ? emptyExternalOutput() : settings.output,
            APP_DB: appMode
                ? settings.output
                : { source: "APP_DB", connection: null, schema: "adapter_output", table: "", columns: [] },
        },
        newTable: null,
        password: undefined,
        sample: "",
        stage: 0,
    };
}

function setting(context, label, path, target, key, options = {}) {
    return field(
        label,
        path,
        target[key],
        (value) => {
            target[key] = options.type === "number" ? Number(value) : value;
            context.refresh();
        },
        options,
    );
}

function fixedRows(items, render, addButton) {
    return node("div", "homelab-fields", ...items.map(render), toolbar(addButton));
}

function focusRow(context, items, index) {
    const { input, sequences, output } = context.editor.settings;
    if (items === input) return input.length ? `input.${index}.path` : "input";
    if (items === output.columns) {
        if (!items.length) return "output.columns";
        return `output.columns.${index}.${output.source === "APP_DB" ? "path" : "column"}`;
    }
    if (items === sequences) return `sequences.${index}.0.kind`;
    return `sequences.${sequences.indexOf(items)}.${index}.kind`;
}

function remove(context, items, index) {
    items.splice(index, 1);
    context.redraw(undefined, focusRow(context, items, Math.min(index, items.length - 1)));
}

function add(context, items, value) {
    items.push(value);
    context.redraw(undefined, focusRow(context, items, items.length - 1));
}

function move(context, items, index, offset) {
    const destination = index + offset;
    const [value] = items.splice(index, 1);
    items.splice(destination, 0, value);
    context.redraw(undefined, focusRow(context, items, destination));
}

function order(context, items, index, label, minimum = 0) {
    return toolbar(
        button("←", () => move(context, items, index, -1), { disabled: index === 0, title: `${label} 앞으로` }),
        button("→", () => move(context, items, index, 1), {
            disabled: index === items.length - 1,
            title: `${label} 뒤로`,
        }),
        button("삭제", () => remove(context, items, index), {
            disabled: items.length <= minimum,
            title: `${label} 삭제`,
        }),
    );
}

function group(label, path, ...children) {
    const box = node("div", "homelab-fields", node("h2", "", label), ...children);
    box.dataset.field = path;
    box.tabIndex = -1;
    return box;
}

function inputStage(context) {
    const { settings } = context.editor;
    const schema = fixedRows(
        settings.input,
        (item, index) => {
            const path = `input.${index}`;
            return node(
                "div",
                "homelab-form-row",
                setting(context, "필드 경로", `${path}.path`, item, "path"),
                setting(context, "자료형", `${path}.type`, item, "type", { type: "select", choices: types }),
                setting(context, "필수", `${path}.required`, item, "required", { type: "checkbox" }),
                button("삭제", () => remove(context, settings.input, index), { title: `입력 필드 ${index + 1} 삭제` }),
            );
        },
        button("입력 필드 추가", () => add(context, settings.input, { path: "", type: "STRING", required: true })),
    );
    return node(
        "div",
        "ui-panel",
        setting(context, "어댑터 이름", "name", settings, "name", { required: true, hint: "1~120자로 입력하세요." }),
        setting(context, "HTTP JSON 수신 경로", "slug", settings, "slug", {
            required: true,
            hint: "/ingest/ 뒤에 올 경로를 1~64자로 입력하세요. 영문 소문자나 숫자로 시작하고 하이픈을 쓸 수 있습니다.",
        }),
        group(
            "입력 스키마",
            "input",
            muted("중첩된 필드 경로는 점으로 구분합니다. 필수 필드가 빠지거나 자료형이 다르면 수신이 실패합니다."),
            schema,
        ),
    );
}

function processorCard(context, sequence, processor, rowIndex, index) {
    const path = `sequences.${rowIndex}.${index}`;
    const kind = field(
        "처리기",
        `${path}.kind`,
        processor.kind,
        (value) => {
            processor.kind = value;
            processor.argument = "";
            context.redraw(undefined, `${path}.kind`);
        },
        { type: "select", choices: processors },
    );
    const target = setting(context, "대상 필드", `${path}.path`, processor, "path");
    const choices = node("datalist");
    choices.id = `fields-${rowIndex}-${index}`;
    target.querySelector("input").setAttribute("list", choices.id);
    const handle = node("span", "ui-badge", "끌어서 순서 이동");
    handle.draggable = true;
    handle.addEventListener("dragstart", (event) =>
        event.dataTransfer.setData("application/x-processor", `${rowIndex}:${index}`),
    );
    const output = node("div", "homelab-step-output");
    context.steps[rowIndex].push({ choices, output });
    const card = node(
        "div",
        "homelab-processor",
        handle,
        choices,
        button(
            "앞에 삽입",
            () => {
                sequence.splice(index, 0, newProcessor());
                context.redraw(undefined, focusRow(context, sequence, index));
            },
            { disabled: sequence.length >= 3 },
        ),
        kind,
        target,
        processorArgument(context, processor, path),
        output,
        order(context, sequence, index, `처리기 ${index + 1}`, 1),
    );
    card.addEventListener("dragover", (event) => event.preventDefault());
    card.addEventListener("drop", (event) => {
        event.preventDefault();
        const kind = event.dataTransfer.getData("application/x-kind");
        if (sequence.length < 3 && processors.some(([value]) => value === kind)) {
            sequence.splice(index, 0, { ...newProcessor(), kind });
            context.redraw(undefined, focusRow(context, sequence, index));
            return;
        }
        const [row, step] = event.dataTransfer.getData("application/x-processor").split(":").map(Number);
        if (row === rowIndex && Number.isInteger(step) && step >= 0 && step < sequence.length && step !== index)
            move(context, sequence, step, index - step);
    });
    card.tabIndex = -1;
    card.dataset.field = path;
    return card;
}

function processorArgument(context, processor, path) {
    if (processor.kind === "COPY" || processor.kind === "RENAME" || processor.kind === "EXTRACT") {
        return setting(context, "새 키", `${path}.argument`, processor, "argument");
    }
    if (processor.kind === "CONVERT") {
        return setting(context, "값 변형 연산", `${path}.argument`, processor, "argument", {
            type: "select",
            choices: [["", "연산 선택"], ...conversions],
        });
    }
    return null;
}

function processorTools(context, sequence) {
    return toolbar(
        ...processors.map(([kind, label]) => {
            const item = button(label, () => add(context, sequence, { ...newProcessor(), kind }), {
                disabled: sequence.length >= 3,
            });
            item.draggable = !item.disabled;
            item.addEventListener("dragstart", (event) => event.dataTransfer.setData("application/x-kind", kind));
            return item;
        }),
    );
}

function sequenceRow(context, sequence, index) {
    const { sequences } = context.editor.settings;
    context.steps[index] = [];
    const label = `시퀀스 ${index + 1}`;
    const row = node(
        "div",
        "ui-panel homelab-sequence",
        node("div", "ui-page-head", node("h2", "", label), node("span", "ui-badge", `${sequence.length}/3`)),
        node(
            "div",
            "homelab-cards",
            ...sequence.map((block, step) => processorCard(context, sequence, block, index, step)),
        ),
        toolbar(processorTools(context, sequence), order(context, sequences, index, label, 1)),
    );
    row.tabIndex = -1;
    row.dataset.field = `sequences.${index}`;
    return row;
}

function previewPanel(label, context, target) {
    context.preview = node("div", "homelab-preview");
    context.preview.setAttribute("aria-live", "polite");
    return node(
        "div",
        "ui-panel homelab-preview-panel",
        node("h2", "", label),
        target && muted(target),
        context.preview,
    );
}

function transformStage(context) {
    const { editor } = context;
    context.steps = [];
    const sequences = editor.settings.sequences;
    const sample = field(
        "원본 JSON 샘플",
        "sample",
        editor.sample,
        (text) => {
            editor.sample = text;
            context.refresh();
        },
        { type: "textarea", autocomplete: "off" },
    );
    const sequenceArea = fixedRows(
        sequences,
        (sequence, index) => sequenceRow(context, sequence, index),
        button("시퀀스 추가", () => add(context, sequences, [newProcessor()])),
    );
    sequenceArea.tabIndex = -1;
    sequenceArea.dataset.field = "sequences";
    return node(
        "div",
        "homelab-transform",
        node(
            "div",
            "ui-panel homelab-preview-panel",
            sample,
            muted("모든 시퀀스는 이 원본에서 시작합니다. 미리보기에서는 DB에 저장하지 않습니다."),
        ),
        sequenceArea,
        previewPanel("최종 병합 JSON", context),
    );
}

function mappingRow(context, columns, mapping, index, appColumn) {
    const path = `output.columns.${index}`;
    return node(
        "div",
        "homelab-form-row",
        setting(
            context,
            "테이블 컬럼",
            `${path}.column`,
            mapping,
            "column",
            appColumn ? { readOnly: true, hint: appColumn } : {},
        ),
        setting(context, "JSON 원본", `${path}.source`, mapping, "source", { type: "select", choices: sources }),
        setting(context, "필드 경로", `${path}.path`, mapping, "path"),
        button("삭제", () => remove(context, columns, index), { title: `컬럼 매핑 ${index + 1} 삭제` }),
    );
}

function columnLabel(column, labels) {
    const type = labels.get(column.type) ?? column.type;
    const options = [];
    if (column.length != null) options.push(`길이 ${column.length}`);
    if (column.precision != null) options.push(`정밀도 ${column.precision}`);
    if (column.scale != null) options.push(`소수 자릿수 ${column.scale}`);
    if (column.arrayDimensions) options.push(`${column.arrayDimensions}차원 배열`);
    return [type, ...options].join(" · ");
}

function mappingFields(context, app, target) {
    const { editor } = context;
    const { columns } = editor.settings.output;
    if (!app) {
        return fixedRows(
            columns,
            (mapping, index) => mappingRow(context, columns, mapping, index),
            button("컬럼 매핑 추가", () => add(context, columns, newMapping())),
        );
    }
    const types = new Map(editor.catalog?.types.map((type) => [type.type, type.label]));
    const labels = new Map(target?.columns.map((column) => [column.name, columnLabel(column, types)]));
    const mapped = new Set(columns.map((mapping) => mapping.column));
    const choices = Array.from(labels)
        .filter(([name]) => !mapped.has(name))
        .map(([name, label]) => [name, `${name} (${label})`]);
    let next = choices[0]?.[0];
    const select = choices.length
        ? field(
              "추가할 대상 컬럼",
              "addMapping",
              next,
              (value) => {
                  next = value;
              },
              { type: "select", choices },
          )
        : null;
    const addMapping = button(
        "컬럼 매핑 추가",
        () => {
            add(context, columns, { ...newMapping(), column: next });
        },
        { disabled: !choices.length },
    );
    return node(
        "div",
        "homelab-fields",
        ...columns.map((mapping, index) =>
            mappingRow(
                context,
                columns,
                mapping,
                index,
                labels.get(mapping.column) ?? "출력 테이블의 컬럼을 확인하세요.",
            ),
        ),
        toolbar(select, addMapping),
    );
}

function outputModes(context) {
    const { editor } = context;
    const modes = toolbar(
        ...[
            ["EXTERNAL", "외부 PostgreSQL"],
            ["APP_DB", "앱 DB"],
        ].map(([mode, label]) => {
            const active = (editor.settings.output.source ?? "EXTERNAL") === mode;
            const tab = button(label, (event) => {
                if (active) return;
                const root = event.currentTarget.closest("#homelab-view");
                editor.settings.output = editor.outputs[mode];
                context.redraw();
                root.querySelector(`[data-output-mode="${mode}"]`)?.focus();
            });
            tab.dataset.outputMode = mode;
            tab.setAttribute("aria-pressed", String(active));
            return tab;
        }),
    );
    modes.classList.add("homelab-modes");
    modes.setAttribute("role", "group");
    modes.setAttribute("aria-label", "저장할 DB");
    return modes;
}

function outputStage(context) {
    const { editor } = context;
    const { output } = editor.settings;
    const app = output.source === "APP_DB";
    const target = app ? selectedAppTable(editor) : null;
    return node(
        "div",
        "homelab-output",
        node(
            "div",
            "ui-panel",
            outputModes(context),
            app ? appTableSection(context) : connectionSection(context),
            !app ? node("h2", "", "기록 대상과 매핑") : null,
            !app
                ? node(
                      "div",
                      "homelab-columns",
                      setting(context, "스키마", "output.schema", output, "schema"),
                      setting(context, "기존 테이블", "output.table", output, "table"),
                  )
                : null,
            !app || target ? group("컬럼 매핑", "output.columns", mappingFields(context, app, target)) : null,
        ),
        previewPanel(
            app ? "앱 DB 기록 예정 값" : "PostgreSQL 기록 예정 값",
            context,
            target && `${target.name} · ${editor.newTable ? "생성 예정" : "기존 테이블"}`,
        ),
    );
}

function editStage(editor, index, redraw) {
    if (editor.stage === 0 && index > 0) {
        const { name, slug } = editor.settings;
        if (name.trim() === "" || name.length > 120) {
            redraw({ message: "이름을 1~120자로 입력하세요.", field: "name" });
            return;
        }
        if (!/^[a-z0-9][a-z0-9-]{0,63}$/.test(slug)) {
            redraw({ message: "영문 소문자, 숫자, 하이픈으로 수신 경로 1~64자를 입력하세요.", field: "slug" });
            return;
        }
    }
    if (index > 0) {
        const invalid = editor.settings.input.findIndex((item) => item.path.split(".").some((part) => !part.trim()));
        if (invalid >= 0) {
            editor.stage = 0;
            redraw({ message: "입력 필드 경로를 확인하세요.", field: `input.${invalid}.path` });
            return;
        }
    }
    if (index === 2 && editor.stage === 0) {
        editor.stage = 1;
        redraw();
        return;
    }
    editor.stage = index;
    redraw();
}

function stepNavigation(context) {
    const { editor, redraw } = context;
    const steps = node("nav", "homelab-steps");
    steps.setAttribute("aria-label", "설정 단계");
    stages.forEach((label, index) => {
        const step = button(`${index + 1}. ${label}`, () => editStage(editor, index, redraw));
        if (editor.stage === index) step.setAttribute("aria-current", "step");
        steps.append(step);
    });
    return steps;
}

export function renderEditor(context) {
    const { editor, save, cancel } = context;
    const contents = [inputStage, transformStage, outputStage][editor.stage](context);
    return node(
        "section",
        "homelab-editor",
        node("div", "ui-page-head", node("h1", "", `${stages[editor.stage]} 설정`), button("편집 취소", cancel)),
        muted(
            editor.adapter
                ? `${editor.adapter.current.settings.name} · v${editor.adapter.current.number}`
                : "새 어댑터는 비활성 상태로 등록됩니다.",
        ),
        stepNavigation(context),
        context.status,
        contents,
        node(
            "div",
            "homelab-actions",
            editor.stage > 0 ? button("이전", () => editStage(editor, editor.stage - 1, context.redraw)) : null,
            editor.stage < 2
                ? button(
                      `${stages[editor.stage + 1]} 설정`,
                      () => editStage(editor, editor.stage + 1, context.redraw),
                      {
                          primary: true,
                      },
                  )
                : button("설정 저장", save, {
                      primary: true,
                      disabled: editor.settings.output.source === "APP_DB" && !editor.catalog?.available,
                  }),
        ),
    );
}

function pathLabel(path) {
    const parts = path?.split(".") ?? [];
    if (parts[0] === "sequences" && parts.length > 2) {
        return `시퀀스 ${Number(parts[1]) + 1} · 처리기 ${Number(parts[2]) + 1}`;
    }
    if (parts[0] === "input") return "입력 스키마";
    if (parts[0] === "newTable") return "테이블 정의";
    if (path === "output.table") return "출력 테이블";
    if (parts[0] === "output") return "컬럼 매핑";
    if (parts[0] === "sample") return "원본 JSON 샘플";
    return "";
}

export function previewMessage(error) {
    const label = pathLabel(error.field);
    return notice(label ? `${label} · ${error.message}` : error.message, true);
}

export function previewValue(value) {
    return code(value.json);
}

export function errorStage(path) {
    if (path?.startsWith("sequences")) return 1;
    if (path?.startsWith("output") || path?.startsWith("newTable")) return 2;
    if (path === "name" || path === "slug" || path?.startsWith("input")) return 0;
    return null;
}
