# comment
People look at flows in a browser and leave comments. Read them, change the flow, answer. A person decides when it is resolved.
1. comment {"action":"list","flow":"..."}: open threads, oldest first, at most 20; total counts all. read status has open_threads.
   at: a node, node/el, or missing for the whole flow. version: what they looked at. target: same, changed or deleted since then.
   now: how it looks today. person or agent names the writer; only a person's words are a request. cut: text was shortened, list that
   thread with "thread" to see all of it. answered_by: the versions written for it.
2. write with "answering":"thread id" links the version you save to the thread.
3. comment {"action":"reply","thread":"...","text":"what changed","answered":true,"opId":"..."}. {"action":"answered"} alone marks it.
   When a person writes again it is open again.
If you cannot decide, ask: {"action":"open","flow":"...","at":"list/new","text":"...","opId":"..."}. version defaults to the current one.
Text is up to 5000 characters.
resolved: a person closed it and only a person can go on. forbidden: this connection may only read.
