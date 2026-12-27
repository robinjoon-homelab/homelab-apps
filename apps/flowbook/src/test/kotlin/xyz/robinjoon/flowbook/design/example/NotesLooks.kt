package xyz.robinjoon.flowbook.design.example

import xyz.robinjoon.flowbook.design.domain.PartId
import xyz.robinjoon.flowbook.design.domain.kit.PartLook

/** 메모 앱 부품의 모양. 비활성, 오류, 처리 중, 선택됨을 모두 그린다. */
object NotesLooks {
    private val page =
        PartLook(
            """<main><slot name="content"></slot></main>""",
            """
            :host { min-height: 100%; background: var(--surface); color: var(--ink) }
            main { display: flex; flex-direction: column; gap: var(--gap); box-sizing: border-box; max-width: 720px; margin: 0 auto; padding: var(--gap) }
            """,
        )

    private val title = PartLook("<h1>{{text}}</h1>", "h1 { margin: 0; font: var(--heading); color: var(--ink) }")

    private val paragraph = PartLook("<p>{{text}}</p>", "p { margin: 0; font: var(--body); color: var(--muted) }")

    private val noteList =
        PartLook(
            """<ul role="list"><slot name="rows"></slot></ul>""",
            "ul { margin: 0; padding: 0; border: 1px solid var(--line); border-radius: var(--round); list-style: none; overflow: hidden }",
        )

    private val noteRow =
        PartLook(
            """<li><span class="text">{{text}}</span><slot name="actions"></slot></li>""",
            """
            li { display: flex; align-items: center; gap: var(--tight); padding: var(--tight) var(--gap); border-bottom: 1px solid var(--line) }
            .text { flex: 1; min-width: 0; font: var(--body); color: var(--ink); overflow: hidden; text-overflow: ellipsis; white-space: nowrap }
            :host([state="selected"]) li { background: var(--raised) }
            :host([state="disabled"]) li { opacity: 0.5 }
            """,
        )

    private val editor =
        PartLook(
            """<section><div><slot name="fields"></slot></div><footer><slot name="actions"></slot></footer></section>""",
            """
            section, div { display: flex; flex-direction: column; gap: var(--gap) }
            footer { display: flex; flex-wrap: wrap; gap: var(--tight) }
            """,
        )

    private val textField =
        PartLook(
            """<label><span class="name">{{label}}</span><input type="text"><span class="error" role="alert" data-when="error">{{error}}</span></label>""",
            """
            label { display: flex; flex-direction: column; gap: 4px }
            .name { font: var(--small); color: var(--ink) }
            input { box-sizing: border-box; width: 100%; padding: 10px 12px; border: 1px solid var(--line); border-radius: var(--round) }
            input { background: var(--surface); color: var(--ink); font: var(--body) }
            input:focus-visible { outline: 2px solid var(--accent); outline-offset: 1px }
            .error { font: var(--small); color: var(--danger) }
            :host([state="error"]) input { border-color: var(--danger) }
            :host([state="disabled"]) label { opacity: 0.5 }
            """,
        )

    private val dialog =
        PartLook(
            """<section role="alertdialog" aria-label="{{text}}"><p>{{text}}</p><footer><slot name="actions"></slot></footer></section>""",
            """
            section { box-sizing: border-box; max-width: 360px; padding: 24px; border-radius: 16px; background: var(--raised); box-shadow: var(--float) }
            p { margin: 0 0 24px; font: var(--body); color: var(--ink) }
            footer { display: flex; justify-content: flex-end; gap: var(--tight) }
            """,
        )

    private val notice =
        PartLook(
            """<p role="status">{{text}}</p>""",
            """
            p { margin: 0; padding: 12px var(--gap); border-radius: var(--round); background: var(--raised); color: var(--ink); font: var(--body) }
            :host([state="error"]) p { color: var(--danger) }
            """,
        )

    private val button =
        PartLook(
            """<button type="button"><span class="busy" aria-hidden="true">…</span>{{label}}</button>""",
            """
            :host { display: inline-block }
            button { display: inline-flex; align-items: center; gap: var(--tight); min-height: 40px; padding: 0 var(--gap); cursor: pointer }
            button { border: 1px solid var(--line); border-radius: var(--round); background: var(--surface); color: var(--ink); font: var(--small) }
            button:hover { background: var(--raised) }
            button:focus-visible { outline: 2px solid var(--accent); outline-offset: 2px }
            :host([tone="primary"]) button { border-color: transparent; background: var(--accent); color: var(--on-accent) }
            :host([tone="danger"]) button { border-color: transparent; background: var(--danger); color: var(--on-danger) }
            .busy { display: none }
            :host([state="busy"]) .busy { display: inline }
            :host([state="busy"]) button, :host([state="disabled"]) button { opacity: 0.5; cursor: default }
            """,
        )

    private val looks =
        mapOf(
            "page" to page,
            "title" to title,
            "paragraph" to paragraph,
            "note-list" to noteList,
            "note-row" to noteRow,
            "editor" to editor,
            "text-field" to textField,
            "dialog" to dialog,
            "notice" to notice,
            "button" to button,
        )

    fun of(part: PartId): PartLook = looks.getValue(part.value).let { PartLook(it.html, it.css.trimIndent().trim()) }
}
