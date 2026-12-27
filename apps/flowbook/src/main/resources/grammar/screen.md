# screen
{"screen":"list","body":"<stack><title>Notes</title><button el=\"new\" variant=\"primary\" go=\"create\">New note</button></stack>"}
A tag is a part id from the kit. Other attributes are its inputs; a flag may stand alone: <field wide/>.
Text goes to the first text input of a part without slots. Children go to the only slot; with several use <slot name="actions">.
Reserved attributes
- el: element id, unique in the body. Omitted ones are named after the part (button, button-2). Name what states will change.
- go: transition ids of this node, space separated. stay: why pressing goes nowhere. Roles action, link, input, choice and
  navigation need a user transition or stay.
- state: disabled | error | busy | selected, if the part has it. repeat: one of many. hidden: not shown until a state shows it.
Escape & < as &amp; &lt;. No DTD, entities or processing instructions. Up to 100000 characters and 64 levels.
Change one element: {"set":"list/new","inputs":{"variant":"plain"},"state":"busy","go":"create"}; null removes an input.
{"erase":"list"} removes the body.

Draw by hand only when no part fits:
<exception reason="why no part fits" tried="table"><vector d="M0 30L40 12"/></exception>
Pieces: <text>words</text>, <image src="asset id"/>, <icon d=""/> path on a 24x24 grid, <vector d=""/> path in px,
  <shape form="circle 40"/> or ellipse 60 40, rect 60 40 8, line 60, <box size="240 80 8"/> width height radius
Every piece counts; pieces may be at most 1 in 10 of visible parts plus pieces. Layout parts and empty parts do not count.

Markup: MARKUP_BROKEN, MARKUP_TOO_LONG, MARKUP_TOO_DEEP, MARKUP_EMPTY: values are line and column.
TEXT_NOT_ALLOWED: this part takes no text here. SLOT_NAME_NEEDED: pick one of values. UNKNOWN_ATTRIBUTE. UNKNOWN_PIECE.
Body: BODY_NOT_ALLOWED: only screens have one. EMPTY_BODY: nothing visible besides layout. BODY_TOO_DEEP.
Parts: UNKNOWN_PART. UNKNOWN_INPUT: values are the inputs it has. INPUT_MISMATCH: values are what it takes.
INPUT_MISSING: required and empty. STATE_NOT_SUPPORTED: values are its states. UNKNOWN_SLOT. ROLE_NOT_ACCEPTED: values are the
  roles the slot takes. CONNECTION_MISSING: needs a user transition or stay. FOREIGN_TRANSITION: values belong to another node.
Exceptions: EXEMPTION_REASON_MISSING. EXEMPTION_REVIEW_MISSING: tried is empty. EXEMPTION_EMPTY: a piece has no content.
PIECE_INVALID: the piece cannot be drawn from this value.
EXEMPTION_RATIO_EXCEEDED: values are pieces and the total. EXEMPTION_REPEATED: the same piece on a third screen (a warning on
  the second); make it a part. try lists parts to use instead.
