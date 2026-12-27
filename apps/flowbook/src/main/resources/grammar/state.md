# state
A state is its screen with some changes, applied in order. Draw the screen first.
{"state":"list-empty","changes":[{"hide":"rows"},{"after":"title","body":"<notice>No notes yet</notice>"}]}
Writing a state replaces the whole list; [] is not a different look and is rejected. Up to 200 changes.
- {"set":"el","inputs":{"label":"Saving","hint":null},"state":"busy"}: null removes an input the screen gave it
- {"hide":"el"}, {"show":"el"}
- {"replace":"el","body":""}, {"before":"el","body":""}, {"after":"el","body":""}: body is markup, see topic screen
- {"into":"el","slot":"actions","body":""}: at the end of that slot
el names an element of the screen, or one an earlier change added. In bodies go may name the state's own transitions or its screen's.
The write op {"set":"list-empty/el","inputs":{}} changes one element of a state. go works only on elements the state added.

SCREEN_BODY_MISSING: draw the screen first. UNKNOWN_ID: no such element. TOO_MANY_CHANGES: 200.
SAME_AS_SCREEN: it looks the same. Element ids, reasons, transitions, layout parts, spaces around text and invisible characters
  are not visible differences.
All rules of topic screen apply to the result.
Left in screens: the state's own user transitions need a visible element that can be pressed. NO_WAY_TO_END: with what is hidden,
  disabled or busy here, nothing left to press leads to the end; keep a way out. loading and submitting leave by themselves.
