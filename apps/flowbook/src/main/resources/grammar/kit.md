# kit
A space has one design system. Edit the draft, then publish; flows use a released version, which never changes.
base is the draft version from read status of the space (0 for a new space).
{"token":{"name":"ink","kind":"color","value":"#1f2328","usage":"body text"}}   kind: color | text | space | radius | shadow
{"part":{"id":"button","role":"action","name":"Button","use":"when pressing does something","avoid":"for moving to a page",
 "states":["disabled","busy"],"inputs":[{"name":"label","type":"text","required":true},
 {"name":"variant","type":"choice","options":["plain","primary"],"default":"plain"}],"slots":[{"name":"icon","accepts":["media"]}]}}
{"drop":{"part":"button"}}, {"drop":{"token":"ink"}}, {"publish":true}: releases the draft after all other ops
role: action, link, input, choice, navigation (pressable), heading, body, media, list, table, form, dialog, alert, chart, group,
  layout. input type: text | flag | choice | image. accepts: roles or "any". states: disabled | error | busy | selected.
Writing a part or token replaces all of it.

Always rejected: INVALID_ID: part, input and slot names use lowercase letters, digits, hyphens. DUPLICATE_ID. UNKNOWN_ID.
RESERVED_NAME: parts exception, slot; inputs el, go, stay, state, repeat, hidden. DEFAULT_MISMATCH: values are what it takes.
To publish: TOKEN_MISSING: at least one color, text, space and radius. PART_MISSING. LAYOUT_PART_MISSING.
TOKEN_VALUE_MISSING, TOKEN_USAGE_MISSING, PART_NAME_MISSING, OPTIONS_MISSING: a choice without options.
WHEN_TO_USE_MISSING, WHEN_NOT_TO_USE_MISSING: fill use and avoid.
PART_STATE_MISSING: action needs disabled and busy, input disabled and error, choice disabled.
