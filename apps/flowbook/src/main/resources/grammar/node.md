# node
The flow graph. Bodies can be saved only when it has nothing left. stage is computed: design -> screens -> complete.
{"node":{"id":"list","kind":"screen","content":"list","name":"Notes","purpose":"find and open a note","needs":["list","action"],
 "go":[{"id":"create","to":"form","label":"New note"},{"id":"load","to":"list-loading","by":"system"}]}}
Writing a node replaces all of it. Also {"drop":"id"}, {"use_kit":"latest"} or a released number, {"frame":"phone"} (default desktop).
ids: lowercase letters, digits, hyphens, up to 100. A transition id is unique in the whole flow. name is required.
kind: start | screen | state | decision | process | external | end
- screen: content list | detail | form | none (default none); frame phone | tablet | desktop overrides the flow's.
- state: of = its screen; state loading | empty | failed | input_error | submitting | submit_failed | other.
- needs: roles the kit must have. skip: {"RULE":"reason"} for rules marked (skip).
go: id, to, label, and when they differ from the default
- by: user | system | time | external. Default user on screens and states, but system on loading and submitting and elsewhere.
- result: next (default) | success | failure | none | denied | cancelled | otherwise. when: the condition in words.
- open: page (default) | in_place | sheet | popup | close | new_window. From a sheet or popup, in_place to another screen that is
  not one of its own states closes it and switches to that screen.
A button that works only after typing, like Save: give its transition to the state where it is enabled, not to the screen where it
is disabled. A disabled button connects nothing.

Always rejected: INVALID_ID. DUPLICATE_ID: used twice, or written and overwritten in one request. UNKNOWN_ID. NAME_MISSING.
STATE_WITHOUT_SCREEN: of is not a screen. TRANSITION_FROM_END.
TOO_LONG: names and labels 100, purpose, when and reasons 500. TOO_MANY_NODES: 500.
Left in design:
START_MISSING. END_MISSING. KIT_MISSING: use_kit a released version. ROLE_MISSING: the kit has no part with a needed role.
UNREACHABLE: no path from start. NO_WAY_TO_END: no path to end. Only the node where the path breaks is listed; values is how many
  more are cut off with it. loading and submitting must leave by their own transitions; other states may also use their screen's.
TARGET_MISSING: to does not exist. USER_TRANSITION_WITHOUT_SCREEN: only screens and states have something to press.
decision: TOO_FEW_BRANCHES: needs otherwise plus another. OTHERWISE_MISSING. OTHERWISE_REPEATED: exactly one.
process: SUCCESS_MISSING. FAILURE_MISSING (skip).
list needs states: LOADING_STATE_MISSING, EMPTY_STATE_MISSING, FAILED_STATE_MISSING (skip). detail: loading, failed.
form: INPUT_ERROR_STATE_MISSING, SUBMITTING_STATE_MISSING, SUBMIT_FAILED_STATE_MISSING (skip).
CLOSE_MISSING (skip): a screen opened as sheet or popup needs a user transition with open close. Every screen behind a decision
  opened that way counts, because the graph cannot tell which branch leaves the popup. Skip it for a branch that goes to a full
  page, like signing in.
Left in screens, once every body is drawn: see topics screen and state.
