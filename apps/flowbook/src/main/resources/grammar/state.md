# state
{"state":"list-empty","changes":[{"hide":"rows"},{"after":"title","body":"<notice>No notes yet</notice>"}]}
A state is its screen with these changes, in order. Writing a state replaces the whole list. Draw the screen first.
- {"set":"el","inputs":{},"state":"busy"}: change some inputs or the part state
- {"hide":"el"}, {"show":"el"}
- {"replace":"el","body":""}, {"before":"el","body":""}, {"after":"el","body":""}
- {"into":"el","slot":"actions","body":""}: at the end of that slot
In bodies go may name the state's own transitions or its screen's. The write op set also reaches elements the state added;
for elements from the screen it changes inputs and state only, not go.

SCREEN_BODY_MISSING: draw the screen first. UNKNOWN_ID: the screen has no such element.
SAME_AS_SCREEN: it looks the same. Element ids, reasons, transitions and layout parts are not visible differences.
All screen rules apply to the result.
