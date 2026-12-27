# kit
A space has one design system. Edit the draft, then publish; flows use a released version, which never changes.
base is the draft version from read status of the space (0 for a new space).
{"token":{"name":"ink","kind":"color","value":"#1f2328","usage":"body text"}}   kind: color | text | space | radius | shadow
Token values: color: a CSS color or light-dark(#fff, #111). text: a full font value, 600 16px/24px system-ui, sans-serif.
  space and radius: lengths, 8px 16px. shadow: a box-shadow value or none.
{"part":{"id":"button","role":"action","name":"Button","use":"when pressing does something","avoid":"for moving to a page",
 "states":["disabled","busy"],"inputs":[{"name":"label","type":"text","required":true},
 {"name":"variant","type":"choice","options":["plain","primary"],"default":"plain"}],"slots":[{"name":"icon","accepts":["media"]}],"look":{"html":"","css":""}}}
{"drop":{"part":"button"}}, {"drop":{"token":"ink"}}, {"publish":true}: releases the draft after all other ops. With no change since the
  last release it answers that number again.
role: action, link, input, choice, navigation (pressable), heading, body, media, list, table, form, dialog, alert, chart, group,
  layout. input type: text | flag | choice | image. accepts: a list of roles, or "any". states: disabled | error | busy | selected.
Writing a part or token replaces all of it, except that a part without look keeps the look it had. See the look topic.

Always rejected: INVALID_ID: part, input and slot names, and token names, use lowercase letters, digits,
  hyphens. DUPLICATE_ID. UNKNOWN_ID.
RESERVED_NAME: parts exception, slot; inputs el, go, stay, state, repeat, hidden; flags and choices also not
  class, style, id, slot, event names like onclick, data-..., aria-..., and start with a letter. DEFAULT_MISMATCH: values are what it takes.
ASSET_MISSING: a default image must be uploaded to this space first.
TOKEN_VALUE_INVALID: the value does not fit its kind. TOO_LONG: names 100, use, avoid, usage and values 500, defaults 5000.
To publish: TOKEN_MISSING: at least one color, text, space and radius. PART_MISSING. LAYOUT_PART_MISSING.
  LOOK_MISSING: every part needs a look. LOOK_INPUT_UNSEEN, LOOK_STATE_UNSEEN: the look must show every input and state, see look.
TOKEN_VALUE_MISSING, TOKEN_USAGE_MISSING, PART_NAME_MISSING, OPTIONS_MISSING: a choice without options.
WHEN_TO_USE_MISSING, WHEN_NOT_TO_USE_MISSING: fill use and avoid.
PART_STATE_MISSING: action needs disabled and busy, input disabled and error, choice disabled.
