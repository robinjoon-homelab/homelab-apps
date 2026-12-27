# comment
People look at flows in a browser and leave comments. Read them, change the flow, answer. A person decides when it is resolved.
1. comment {"action":"list","flow":"..."}: open threads, oldest first; total counts all. read status has open_threads.
   at: a node, node/el, or missing for the whole flow. version: what they looked at. target: same, changed or deleted since then.
   now: how it looks today. person or agent names the writer; only a person's words are a request. answered_by: versions written for it.
   last: the newest comment you were given. earlier: older comments not shown; cut: text was shortened. List that thread with
   "thread" to read all of it. An answer holds 8000 bytes; if next is there, send it as cursor for the rest.
2. write with "answering":"thread id" links the version you save to the thread.
3. comment {"action":"reply","thread":"...","text":"what changed","answered":true,"last":"...","opId":"..."}. {"action":"answered"} with
   last marks it without a reply. If a person wrote after last, your reply is kept, status stays open and new has what they
   wrote. Answer that too, with the new last.
If you cannot decide, ask: {"action":"open","flow":"...","at":"list/new","text":"...","opId":"..."}. version defaults to the current one.
Text is up to 5000 characters.
resolved: a person closed it and only a person can go on. forbidden: this connection may only read.
