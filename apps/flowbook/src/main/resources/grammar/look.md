# look
How a part is drawn: "look":{"html":"<button type=\"button\">{{label}}<slot name=\"icon\"></slot></button>","css":":host{display:inline-block} button{font:var(--small)}"}
Each part is drawn alone in its own shadow root. html and css may be 8192 bytes each.
html: exactly one root element, every tag closed, no comments
- {{input}} in text or attribute values becomes the value. <img src="{{photo}}"> is the only use of an image input.
- <slot name="actions"></slot> for every slot of the part. Not inside table, tbody or tr: browsers move it out. To take rows in a
  slot, draw the table with div and display grid.
- data-when="error" keeps the element only when that input has a value; data-when="tone=danger" only for that value;
  data-when="wide=false" when it is off or missing, for any input.
- checked="{{on}}" and disabled="{{off}}" are set only when the input has a value. Without {{}} they are always set.
- tags: div span p strong em small h1-h6 ul ol li dl dt dd table thead tbody tr th td button a input textarea select option label
  fieldset legend progress img hr section header footer nav main article aside figure figcaption slot, and svg g path rect circle
  ellipse line polyline polygon
- attributes: class role aria-* data-when alt type placeholder value checked disabled colspan rowspan, and svg shape attributes.
  svg fill and stroke: var(--token), currentColor or none.
css: plain rules only, no @rules, nesting or !important
- A screen is drawn in a frame of 390x844 px (phone), 834x1112 (tablet) or 1280x800 (desktop) and scrolls when longer. The part
  around a whole screen fills it with :host { min-height: 100%; background: var(--surface) }. A height in px leaves a gap.
- Flags and choices are attributes of the host, and so is the state: :host([tone="danger"]) button {}, :host([state="busy"]) {}
- selectors: :host, :host([attr]), tags, .class, [attr], > + ~, :not(), :hover :focus-visible :active :checked :disabled,
  first/last/only/nth-child and -of-type, ::before ::after ::placeholder ::slotted(*)
- Use each token where its kind fits, or the browser drops the line. colors: a color token, transparent, currentColor, inherit.
  font: one text token or inherit; it sets size, weight and line height, so font-size, font-weight, font-family, line-height and
  letter-spacing take only inherit. box-shadow: one shadow token or none. everything else: space and radius tokens.
- borders and outline: 1px solid var(--line), or none. content: a quoted string. position: static relative absolute sticky.
- everything else: layout, size, spacing and text properties with px % em rem ch lh fr deg turn, and var calc min max clamp minmax
  repeat fit-content translate scale rotate.

To publish, a change must be visible. LOOK_INPUT_UNSEEN: show the input once, by {{name}} or data-when in html, or :host([name]) in
css for a flag or choice. LOOK_STATE_UNSEEN: values are states without a rule like :host([state="busy"]) button { opacity: .5 }.

Values of these rules are line, column and the refused text; at ends in html or css.
LOOK_TOO_LONG. LOOK_BROKEN: not well formed. ROOT_NOT_SINGLE. TAG_NOT_ALLOWED. ATTRIBUTE_NOT_ALLOWED. SELECTOR_NOT_ALLOWED.
PROPERTY_NOT_ALLOWED. VALUE_NOT_ALLOWED. HOST_HIDDEN: a plain :host with display none, visibility hidden or opacity 0 never
shows the part; do it for a state or flag, like :host([state="busy"]). LOOK_TOKEN_KIND: the token is of
another kind. FONT_ONLY: use try instead of this property. LOOK_TOKEN_UNKNOWN, LOOK_INPUT_UNKNOWN, LOOK_SLOT_UNKNOWN: the kit or part has no such name.
LOOK_SLOT_MISSING: the part declares a slot its html does not show.
