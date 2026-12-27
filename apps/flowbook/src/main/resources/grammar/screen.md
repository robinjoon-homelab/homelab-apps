# screen
Draw a screen with the kit's parts: {"screen":"list","body":"<stack><title>Notes</title><button el=\"new\" go=\"create\">New note</button></stack>"}
A tag is a part id. Other attributes are its inputs; a flag may stand alone: <field wide/>. read the kit question with ids for them.
Text goes to the first text input of a part without slots. Children go to the only slot; with several use <slot name="actions">.
Reserved attributes
- el: element id, unique in the body. Omitted ones are named after the part (button, button-2). Name what states will change.
- go: transition ids of this node, space separated. stay: why pressing goes nowhere. Roles action, link, input, choice and
  navigation need a user transition or stay.
- state: disabled | error | busy | selected, if the part has it. repeat: one of many. hidden: not shown until a state shows it.
Escape & < as &amp; &lt;. No DTD, entities or processing instructions.
Change parts of it instead of sending it again:
- {"edit":"list","after":"title","body":"<label>5 notes</label>"}; also before, replace, or into with slot
- {"edit":"list","remove":"new"}
- {"set":"list/new","inputs":{"variant":"plain"},"state":"busy","go":"create"}; null removes an input. stay as in the body.
- {"erase":"list"} removes the body.
States show the change too: restyled in the answer lists the ones that now look different. Check them.

Markup: MARKUP_BROKEN, MARKUP_TOO_DEEP, MARKUP_EMPTY, MARKUP_TOO_LONG: 100000 characters. values are line and column.
ASSET_MISSING: no such image in this space; get an id with the upload tool. TEXT_NOT_ALLOWED: no text here. SLOT_NAME_NEEDED: pick one of values. UNKNOWN_ATTRIBUTE.
Body: BODY_NOT_ALLOWED: only screens and states have one, and edit is for screens. EMPTY_BODY: nothing visible besides layout.
BODY_TOO_DEEP: 64. TOO_MANY_ELEMENTS: 1000. TOO_LONG: text 5000, stay 500.
Parts: UNKNOWN_PART. UNKNOWN_INPUT: values are the inputs it has. INPUT_MISMATCH: values are what it takes.
INPUT_MISSING: required and empty. STATE_NOT_SUPPORTED: values are its states. UNKNOWN_SLOT. ROLE_NOT_ACCEPTED: values are the
  roles the slot takes. CONNECTION_MISSING: needs a user transition or stay. FOREIGN_TRANSITION: values belong to another node.
After use_kit the same problem of one part is one finding with its first place and count.
Left in screens: BODY_MISSING. TRANSITION_NOT_CONNECTED: a user transition has no visible element in its own node's body.
Pressing a disabled or busy part does nothing, so it does not count.
USER_ACTION_MISSING (skip on the node): nothing visible to press; not asked of loading and submitting.
NO_WAY_TO_END: what can be pressed here never leads to the end.
When no part fits, see topic exception.
