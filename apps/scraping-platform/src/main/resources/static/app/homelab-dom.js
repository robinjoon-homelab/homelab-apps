export function node(tag, className, ...children) {
    const element = document.createElement(tag);
    if (className) element.className = className;
    element.append(...children.filter((child) => child !== null && child !== undefined));
    return element;
}

export function button(label, action, options = {}) {
    const element = node("button", options.primary ? "ui-button ui-button-primary" : "ui-button", label);
    element.type = "button";
    element.disabled = Boolean(options.disabled);
    if (options.title) element.setAttribute("aria-label", options.title);
    element.addEventListener("click", action);
    return element;
}

export function toolbar(...children) {
    return node("div", "ui-toolbar", ...children);
}

export function muted(text) {
    return node("p", "ui-muted", text);
}

export function table(headers, rows, className, label) {
    const head = node("tr", "", ...headers.map((text) => node("th", "", text)));
    for (const cell of head.cells) cell.scope = "col";
    const body = rows.map((row) =>
        node(
            "tr",
            "",
            ...row.map((value, index) => {
                const cell = node("td", "", value);
                cell.dataset.label = headers[index];
                return cell;
            }),
        ),
    );
    const grid = node("table", `ui-table ${className}`, node("thead", "", head), node("tbody", "", ...body));
    grid.setAttribute("aria-label", label);
    const region = node("div", "ui-table-wrap", grid);
    region.tabIndex = 0;
    region.setAttribute("role", "region");
    region.setAttribute("aria-label", label);
    return region;
}

function option([value, label]) {
    const item = node("option", "", label);
    item.value = value;
    return item;
}

function control(fieldType, choices) {
    if (fieldType === "textarea") return node("textarea", "ui-input homelab-json");
    if (fieldType === "select") {
        return node(
            "select",
            "ui-input",
            ...choices.map((choice) => {
                if (Array.isArray(choice)) return option(choice);
                const group = node("optgroup", "", ...choice.options.map(option));
                group.label = choice.label;
                return group;
            }),
        );
    }
    const input = node("input", fieldType === "checkbox" ? "" : "ui-input");
    input.type = fieldType;
    return input;
}

export function field(label, path, value, update, options = {}) {
    const type = options.type ?? "text";
    const input = control(type, options.choices);
    input.dataset.field = path;
    if (type === "textarea") input.spellcheck = false;
    if (options.autocomplete) input.autocomplete = options.autocomplete;
    if (options.readOnly) input.readOnly = true;
    if (options.required) input.required = true;
    if (type === "checkbox") input.checked = value;
    else input.value = value;
    if (type === "number") {
        if (options.min !== undefined) input.min = options.min;
        if (options.max !== undefined) input.max = options.max;
    }
    input.addEventListener("input", () => {
        input.removeAttribute("aria-invalid");
        update(type === "checkbox" ? input.checked : input.value);
    });
    const hint = options.hint ? muted(options.hint) : null;
    if (hint) {
        hint.id = `hint-${path}`;
        input.setAttribute("aria-describedby", hint.id);
    }
    return node(
        "div",
        "ui-field",
        node("label", type === "checkbox" ? "homelab-check" : "homelab-label", label, input),
        hint,
    );
}

export function focusError(root, path) {
    for (const element of root.querySelectorAll("[aria-invalid]")) element.removeAttribute("aria-invalid");
    if (!path) return;
    const target = [...root.querySelectorAll("[data-field]")].find((element) => element.dataset.field === path);
    if (target) target.setAttribute("aria-invalid", "true");
    return target;
}

export function notice(text, error = false) {
    const message = node("p", error ? "ui-notice ui-notice-error" : "ui-notice", text);
    message.setAttribute("role", error ? "alert" : "status");
    return message;
}

export function code(text) {
    const pre = node("pre", "homelab-code", text);
    pre.tabIndex = 0;
    return pre;
}
