# node
{"id":"list","kind":"screen","content":"list","name":"Notes","purpose":"find and open a note","needs":["list","action"],
 "go":[{"id":"create","to":"form","label":"New note"},{"id":"load","to":"list-loading","by":"system"}]}
ids: lowercase letters, digits, hyphens. A transition id is unique in the whole flow. Writing a node replaces all of it.

kind: start | screen | state | decision | process | external | end
- screen: content list | detail | form | none (default none); frame phone | tablet | desktop overrides the flow's.
- state: of = its screen; state loading | empty | failed | input_error | submitting | submit_failed | other.
- needs: roles the kit must have. skip: {"RULE":"reason"} for rules marked (skip).
go: id, to, label, and when they differ from the default
- by: user | system | time | external. Default user on screens and states, system elsewhere.
- result: next (default) | success | failure | none | denied | cancelled | otherwise. when: the condition in words.
- open: page (default) | in_place | sheet | popup | close | new_window.
Flow ops: {"node":{}}, {"drop":"id"}, {"use_kit":"latest"}, {"frame":"phone"}. The default frame is desktop.
stage is computed: design -> screens -> complete. Bodies can be saved only when design has nothing left.

Always rejected: INVALID_ID; DUPLICATE_ID; UNKNOWN_ID; STATE_WITHOUT_SCREEN: of is not a screen; TRANSITION_FROM_END.
Left in design:
START_MISSING, END_MISSING, KIT_MISSING: use_kit a released version, ROLE_MISSING: the kit has no part with a needed role.
UNREACHABLE: no path from start. NO_WAY_TO_END: no path to end. loading and submitting must leave by their own transitions;
  other states may also use their screen's. TARGET_MISSING: to does not exist.
USER_TRANSITION_WITHOUT_SCREEN: only screens and states have something to press.
decision: TOO_FEW_BRANCHES: needs otherwise plus another. OTHERWISE_MISSING. OTHERWISE_REPEATED: exactly one.
process: SUCCESS_MISSING. FAILURE_MISSING (skip).
list needs states: LOADING_STATE_MISSING, EMPTY_STATE_MISSING, FAILED_STATE_MISSING (skip). detail: loading, failed.
form: INPUT_ERROR_STATE_MISSING, SUBMITTING_STATE_MISSING, SUBMIT_FAILED_STATE_MISSING (skip).
CLOSE_MISSING (skip): a screen opened as sheet or popup needs a user transition with open close.
Left in screens: BODY_MISSING. TRANSITION_NOT_CONNECTED: a user transition has no visible element in its own node's body.
USER_ACTION_MISSING (skip): nothing visible to press; not asked of loading and submitting.
