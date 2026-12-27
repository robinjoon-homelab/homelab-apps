import contextlib
import datetime
import io
import json
import os
from pathlib import Path
import tempfile
import threading
import unittest
import uuid
from http.server import BaseHTTPRequestHandler, HTTPServer
from unittest.mock import patch

import relay


def new():
    return str(uuid.uuid4())


class FakeAPI(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def do_GET(self):
        assert self.headers["Authorization"] == "Bearer " + "x" * 32
        path, query = self.path.split("?")
        assert query == "agent=mac/inbox"
        data = {}
        if self.command == "POST":
            assert self.headers["Idempotency-Key"]
            data = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        self.server.history.append((path, data))
        code, value = self.server.responses[path]
        self.send_response(code)
        self.end_headers()
        self.wfile.write(json.dumps(value).encode())

    do_POST = do_GET


class RelayTests(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.home = Path(tmp.name)
        self.api = HTTPServer(("127.0.0.1", 0), FakeAPI)
        threading.Thread(target=self.api.serve_forever, kwargs={"poll_interval": .01}, daemon=True).start()
        self.addCleanup(self.api.server_close)
        self.addCleanup(self.api.shutdown)
        self.api.history = []
        self.api.responses = {"/v1/relay/sessions": (200, {}), "/v1/relay/pending": (200, {"items": []})}
        self.sid, self.bot = new(), new()
        self.cfg = dict(team="T1", orca="U0", bot="bot:existing",
                        users={"dot": "U1", "muse": "U2", "pickle": "U3"},
                        relay_sessions=[self.bot],
                        grants=[dict(sid=self.sid, kind="chat", channels=["*", "dot-mac"], public_title="공개")])
        self.config = self.home / "config.json"
        self.config.write_text(json.dumps(self.cfg))
        env = patch.dict(os.environ, {"MAILBOX_RELAY_KEY": "x" * 32, "ORCA_AGENT_SESSION_ID": self.bot,
                                     "MAILBOX_URL": f"http://127.0.0.1:{self.api.server_port}/v1"})
        env.start()
        self.addCleanup(env.stop)
        os.environ.pop("ORCA_TERMINAL_HANDLE", None)
        self.r = relay.Relay(self.home)
        self.addCleanup(self.r.db.close)
        self.wake_chat = new()
        self.chats = {"bot": "existing", "chats": [
            {"id": self.bot, "home": True, "homeOf": "owner", "closed": False, "self": False},
            {"id": self.wake_chat, "home": False, "closed": False, "self": True},
        ]}
        self.events = []
        self.denied = set()
        self.unavailable = set()
        self.read = []
        self.mailbox = []
        self.handle = "orca_session_id:" + self.sid
        mock = patch.object(relay, "cli", side_effect=self.cli)
        mock.start()
        self.addCleanup(mock.stop)
        self.out = io.StringIO()
        capture = contextlib.redirect_stdout(self.out)
        capture.__enter__()
        self.addCleanup(capture.__exit__, None, None, None)
        self.r.sync()
        self.rooms = []
        self.api.responses["/v1/channels"] = (200, self.rooms)
        ref = self.add_room("planning", "C1")
        self.key, self.post = new(), new()
        self.item = dict(id=self.key, channel="planning", kind="request", session_ref=ref,
                         slack_ts="1000000001.000000", slack_thread_ts="1000000001.000000", slack_user="U2",
                         slack_channel="C1", text="비공개 원문", thread_id=self.key, **{"from": "muse"})
        self.wake = "slack:T1:C1:1000000001.000000"
        self.read.append(dict(ref=self.wake, text="<@U0|중계>", app=True))
        self.confirm = f"/v1/relay/{self.key}/delivered"
        self.published = f"/v1/relay/{self.post}/published"
        self.claim = f"/v1/inbox/{self.key}/claim"
        self.api.responses.update({
            "/v1/inbox": (200, {"items": [self.item]}),
            self.claim: (200, dict(id=self.key, channel="planning", claim_token="secret",
                                   expires_at=(datetime.datetime.now(datetime.timezone.utc)
                                               + datetime.timedelta(minutes=45)).isoformat())),
            self.confirm: (200, {}),
            "/v1/relay/pending": (200, {"items": [self.item]}),
            f"/v1/relay/{self.key}/finalize": (200, dict(id=self.post, channel="planning",
                                                       slack_channel="C1", slack_thread_ts="1000000001.000000",
                                                       text="최종본")),
            self.published: (200, {}),
        })

    def cli(self, *args, body="", record=None):
        self.events.append((args, body))
        if args[:2] in getattr(self, "lists", {}):
            return self.lists[args[:2]]
        if args == ("bot", "chats", "--bot", "existing"):
            return self.chats
        if args[:2] == ("agent", "show"):
            place = getattr(self, "agent", dict(orcaSessionId=self.sid, kind="chat", title="비공개 제목", state="working"))
            return dict(orcaSessionId=self.sid, kind="chat", places=[place, place])
        if args[:2] == ("slack", "check"):
            if args[2] in self.unavailable:
                raise TimeoutError()
            return dict(target={"ref": args[2]}, access=dict(member=args[2] not in self.denied, canRead=True, canPost=True))
        if args[:2] == ("slack", "read"):
            return dict(messages=self.read, target={"ref": getattr(self, "resolved", args[2])})
        if args[:2] == ("slack", "post"):
            proof = args[2] + ":1000000002.000000"
            self.read.append(dict(ref=proof, text=body, app=True))
            return dict(target={"ref": proof})
        if args[:2] == ("orchestration", "inbox"):
            return dict(messages=self.mailbox)
        if args[1] == "request-show":
            return dict(state="absent")
        assert args[1] in ("reply", "send")
        message = dict(id=new(), thread_id="thread", body=body, from_handle=self.handle, type="question")
        self.mailbox.append(message)
        return dict(message=message)

    def draft(self, parent=None, text="최종본"):
        with patch.dict(os.environ, ORCA_AGENT_SESSION_ID=self.sid):
            self.r.draft("planning", None if parent else "muse", parent, text)
        return self.mailbox[-1]["body"].split(":")[1]

    def reload_config(self):
        self.config.write_text(json.dumps(self.cfg))
        self.r = relay.Relay(self.home)
        self.addCleanup(self.r.db.close)

    def add_room(self, channel="C2", cid="C2"):
        self.rooms.append(dict(id=channel, name="채널", visibility="group", slack_channel=cid,
                               mention_candidates=["dot", "muse", "pickle"]))
        root = next(s["ref"] for s in self.registered()[-1] if s["channels"] == ["*"])
        return "orca-" + str(uuid.uuid5(uuid.UUID(root[5:]), f"T1:{cid}:U0"))

    def registered(self):
        return [data["sessions"] for path, data in self.api.history if path.endswith("/sessions")]

    def test_one_shared_registration_for_all_rooms(self):
        self.add_room("review", "G2")
        entries = {s["channels"][0]: s for s in self.registered()[-1]}
        self.assertEqual(entries["*"]["bindings"], {"*": "T1:U0"})
        self.assertNotIn("bindings", entries["dot-mac"])
        self.assertNotIn(entries["*"]["ref"], self.out.getvalue())
        self.api.responses["/v1/inbox"] = (200, {"items": []})
        self.r.run("recover", "")
        self.assertEqual(len(self.registered()), 1)

    def test_previous_snapshot_forces_one_registration(self):
        snapshot = self.r.get("grant:snapshot")
        snapshot["schema"] = 2
        self.r.save(snapshot)
        self.api.responses["/v1/inbox"] = (200, {"items": []})
        self.r.run("recover", "")
        self.r.run("recover", "")
        self.assertEqual(len(self.registered()), 2)
        self.assertEqual(self.registered()[-1][0]["bindings"], {"*": "T1:U0"})

    def test_direct_recovery_and_revocation_do_not_need_channel_list(self):
        self.private_request()
        self.cfg["grants"][0]["channels"].remove("*")
        self.reload_config()
        self.api.responses["/v1/channels"] = (503, {})
        self.r.run("recover", "")
        self.assertEqual([s["channels"] for s in self.registered()[-1]], [["dot-mac"]])
        self.assertEqual(self.r.get(self.key)["state"], "waiting")
        self.assertFalse(any(a[0] == "slack" for a, _ in self.events))

    def test_registration_failure_stops_recovery_and_preserves_snapshot(self):
        self.private_request()
        old = self.r.get("grant:snapshot")
        self.cfg["grants"][0]["public_title"] = "다른 제목"
        self.reload_config()
        for status in (401, 403, 503):
            self.api.responses["/v1/relay/sessions"] = (status, {})
            with self.subTest(status=status), self.assertRaises(relay.Hold):
                self.r.run("recover", "")
            self.assertEqual(self.r.get("grant:snapshot"), old)
            self.assertNotIn(self.claim, [path for path, _ in self.api.history])
        self.assertFalse(self.mailbox)

    def test_two_rooms_have_distinct_refs_and_optional_mention(self):
        first = self.draft()
        second_ref = self.add_room()
        self.assertNotEqual(second_ref, self.item["session_ref"])
        with patch.dict(os.environ, ORCA_AGENT_SESSION_ID=self.sid):
            self.r.draft("C2", None, None, "일반 글")
        second = self.mailbox[-1]["body"].split(":")[1]
        self.add_room("review", "C3")
        for key, channel, cid, body in ((first, "planning", "C1", "<@U2> 최종본"),
                                        (second, "C2", "C2", "일반 글")):
            self.api.responses["/v1/relay/outbox"] = (200, dict(id=self.post, channel=channel,
                                                              slack_channel=cid, text=body))
            self.r.run("deliver", key)
        requests = [data for path, data in self.api.history if path.endswith("/outbox")]
        self.assertEqual([(r["channel"], r["session_ref"], r["mention"]) for r in requests],
                         [("planning", self.item["session_ref"], "muse"), ("C2", second_ref, None)])
        self.assertEqual([a[2] for a, _ in self.events if a[1] == "post"], ["slack:T1:C1", "slack:T1:C2"])

    def test_old_waiting_request_keeps_original_destination_after_room_added(self):
        old = "orca-" + new()
        self.r.save(dict(key=f"grant:{self.sid}:planning", sid=self.sid, channel="planning", ref=old))
        self.cfg["previous_channels"] = {"planning": "T1:C1:U0"}
        self.item["session_ref"] = old
        self.unattended()
        self.r.sync()
        registration = self.registered()[-1]
        self.assertEqual(len(registration), 2)
        self.assertEqual(registration[0]["bindings"], {"*": "T1:U0", "T1:C1:U0": old})
        self.start_request()
        job = self.r.get(self.key)
        rule = dict(self.cfg["grants"][0], channels=["planning", "dot-mac"])
        self.r.save(job, scope=self.r.scope, delegation=relay.digest([rule, self.bot]))
        self.add_room()
        self.read_request()
        answer = self.draft(self.key)
        self.add_room("review", "C3")
        self.r.run("finalize", answer)
        self.assertEqual([a[2] for a, _ in self.events if a[1] == "post"], [self.wake])

    def test_second_room_reply_and_cross_channel_ref(self):
        ref = self.add_room()
        self.item.update(channel="C2", slack_channel="C2")
        self.api.responses[self.claim][1]["channel"] = "C2"
        self.api.responses[f"/v1/relay/{self.key}/finalize"][1].update(channel="C2", slack_channel="C2")
        wake = self.wake.replace("C1", "C2")
        self.read[0]["ref"] = wake
        with self.assertRaises(relay.Hold):
            self.r.run("deliver", wake)
        self.assertNotIn(self.claim, [p for p, _ in self.api.history])
        self.item["session_ref"] = ref
        self.r.run("deliver", wake)
        answer = self.draft(self.key)
        with patch.object(relay, "review"):
            self.r.run("finalize", answer)
        self.assertEqual([a[2] for a, _ in self.events if a[1] == "post"], [wake])

    def test_private_slack_channel_wake_and_reply(self):
        ref = self.add_room("review", "G456")
        self.item.update(channel="review", session_ref=ref, slack_channel="G456")
        self.api.responses[self.claim][1]["channel"] = "review"
        self.api.responses[f"/v1/relay/{self.key}/finalize"][1].update(channel="review", slack_channel="G456")
        thread = self.wake.replace("C1", "G456")
        wake = thread.replace(":100", "::100")
        self.read[0]["ref"] = wake
        with patch.dict(os.environ, ORCA_AGENT_SESSION_ID=self.wake_chat):
            self.r.run("deliver", wake)
        answer = self.draft(self.key)
        with patch.object(relay, "review"):
            self.r.run("finalize", answer)
        self.assertEqual([a[2] for a, _ in self.events if a[1] == "post"], [thread])
        self.assertEqual(self.r.get(answer)["state"], "done")

    def test_slack_dm_is_not_a_channel(self):
        self.rooms[0]["slack_channel"] = "D456"
        self.reload_config()
        with self.assertRaises(relay.Hold):
            self.r.route("planning")
        with patch.dict(os.environ, ORCA_AGENT_SESSION_ID=self.wake_chat), self.assertRaises(relay.Hold):
            self.r.run("deliver", self.wake.replace("C1", "D456"))
        self.assertFalse(self.mailbox)

    def test_channel_change_never_redirects_existing_draft(self):
        key = self.draft()
        self.add_room()
        self.rooms[0]["slack_channel"] = "C3"
        self.reload_config()
        with self.assertRaises(relay.Hold):
            self.r.run("deliver", key)
        self.assertFalse(any(path.endswith("/outbox") for path, _ in self.api.history))
        self.rooms[0]["slack_channel"] = "C1"
        self.reload_config()
        self.api.responses["/v1/relay/outbox"] = (200, dict(id=self.post, channel="planning",
                                                          slack_channel="C2", text="<@U2> 최종본"))
        with self.assertRaises(relay.Hold):
            self.r.run("deliver", key)
        self.assertFalse(any(a[1] == "post" for a, _ in self.events))

    def test_unverified_or_undelegated_room_cannot_replace_selected_channel(self):
        key = self.draft()
        self.add_room()
        self.rooms[0]["mention_candidates"] = []
        self.reload_config()
        with self.assertRaises(relay.Hold):
            self.r.run("deliver", key)
        self.rooms[0]["mention_candidates"] = ["muse"]
        self.cfg["grants"][0]["channels"].remove("*")
        self.reload_config()
        with self.assertRaises(relay.Hold):
            self.r.run("deliver", key)
        self.assertFalse(any(path.endswith("/outbox") for path, _ in self.api.history))

    def test_old_direct_request_survives_shared_channel_addition(self):
        self.private_request()
        self.unattended()
        self.r.run("recover", "")
        self.mailbox[0]["from_handle"] = self.cfg["bot"]
        job = self.r.get(self.key)
        self.cfg["previous_channels"] = {"planning": "T1:C1:U0"}
        self.reload_config()
        rule = dict(self.cfg["grants"][0], channels=["planning", "dot-mac"])
        self.r.save(job, scope=self.r.scope, delegation=relay.digest([rule, self.bot]))
        self.add_room()
        self.events.clear()
        self.read_request()
        answer = self.draft(self.key)
        self.r.run("finalize", answer)
        self.assertEqual(self.r.get(self.key)["state"], "done")
        self.assertFalse(any(a[0] == "slack" for a, _ in self.events))

    def test_channel_addition_allows_only_existing_receipt_recovery(self):
        job = self.unknown_post()
        self.add_room()
        self.r.run("deliver", job["key"])
        self.assertEqual(self.r.get(job["key"])["state"], "done")
        self.assertEqual(sum(a[1] == "post" for a, _ in self.events), 1)

    def test_alias_and_id_select_same_room_but_only_joined_apps(self):
        self.rooms[0]["mention_candidates"] = ["muse"]
        with patch.dict(os.environ, ORCA_AGENT_SESSION_ID=self.sid):
            with self.assertRaises(relay.Hold):
                self.r.draft("planning", "dot", None, "요청")
            self.r.draft("C1", "muse", None, "요청")
        job = self.r.get(self.mailbox[-1]["body"].split(":")[1])
        self.assertEqual((job["channel"], job["ref"]), ("planning", self.item["session_ref"]))
        self.rooms[0]["mention_candidates"] = ["dot"]
        with self.assertRaises(relay.Hold):
            self.r.run("deliver", job["key"])
        with self.assertRaises(relay.Hold):
            self.r.run("deliver", self.wake)
        self.assertFalse(any(path.endswith(("/claim", "/outbox")) for path, _ in self.api.history))

    def test_old_ref_follows_physical_room_only(self):
        old = "orca-" + new()
        self.r.save(dict(key=f"grant:{self.sid}:planning", sid=self.sid, channel="planning", ref=old))
        self.cfg["previous_channels"] = {"planning": "T1:C1:U0"}
        self.reload_config()
        self.r.sync()
        self.rooms[0]["slack_channel"] = "C3"
        self.add_room("C1", "C1")
        self.assertEqual(self.r.grant(self.sid, "C1")["ref"], old)
        self.assertNotEqual(self.r.grant(self.sid, "planning")["ref"], old)
        self.item.update(session_ref=old, slack_channel="C3")
        wake = self.wake.replace("C1", "C3")
        self.read[0]["ref"] = wake
        with self.assertRaises(relay.Hold):
            self.r.run("deliver", wake)
        self.assertNotIn(self.claim, [p for p, _ in self.api.history])

    def test_new_room_can_receive_without_sync_or_approval(self):
        self.unattended()
        self.new_room_round_trip()

    def new_room_round_trip(self):
        ref = self.add_room("C987", "C987")
        self.item.update(channel="C987", slack_channel="C987", session_ref=ref)
        wake = self.wake.replace("C1", "C987")
        self.read[0]["ref"] = wake
        self.api.responses[self.claim][1]["channel"] = "C987"
        self.api.responses[f"/v1/relay/{self.key}/finalize"][1].update(channel="C987", slack_channel="C987")
        with patch.dict(os.environ, ORCA_AGENT_SESSION_ID=self.wake_chat):
            self.r.run("deliver", wake)
        self.mailbox[0]["from_handle"] = "orca_session_id:" + self.wake_chat
        self.read_request()
        answer = self.draft(self.key)
        with patch.object(relay, "review") as review:
            self.r.run("finalize", answer)
            review.assert_not_called()
        self.assertEqual(len(self.registered()), 1)
        self.assertEqual([a[2] for a, _ in self.events if a[1] == "post"], [wake])

    def test_room_lookup_failure_does_not_leak_or_claim(self):
        self.api.responses["/v1/channels"] = (503, {})
        with self.assertRaises(relay.Hold):
            self.r.run("deliver", self.wake)
        self.assertNotIn(self.claim, [p for p, _ in self.api.history])
        self.assertFalse(self.mailbox)

    def configure_projects(self):
        self.cfg.update(discover_projects=True, unattended=True, grants=[])
        self.reload_config()
        self.agent = dict(orcaSessionId=self.sid, kind="chat", state="working", title="비공개 제목",
                          repo="서비스", worktreeId="repo::/local/path", lastAssistantMessage="보내면 안 되는 원문")
        self.agents = [self.agent]
        self.lists = {
            ("agent", "list"): dict(agents=self.agents, truncated=False),
            ("worktree", "ps"): dict(worktrees=[]),
            ("worktree", "list"): dict(worktrees=[dict(id="folder:work", repoId="project")]),
            ("repo", "list"): dict(repos=[dict(id="project", displayName="문서", path="/local/project")]),
        }
        self.api.history.clear()
        self.events.clear()

    def discover(self):
        with patch.dict(os.environ, clear=True):
            os.environ.update(MAILBOX_RELAY_KEY="x" * 32, MAILBOX_URL=f"http://127.0.0.1:{self.api.server_port}/v1")
            self.r.run("discover", "")

    def test_discovery_only_registers_project_metadata(self):
        self.configure_projects()
        folder = dict(self.agent, repo=None, worktreeId="folder:work", orcaSessionId=new(), title="편집")
        self.agents.extend([self.agent.copy(), folder,
                            dict(self.agent, orcaSessionId=self.bot, title="Home"),
                            dict(self.agent, orcaSessionId=new(), worktreeId="bot:mailbox", title="봇"),
                            dict(folder, orcaSessionId=new(), worktreeId="folder:personal", title="개인"),
                            dict(self.agent, orcaSessionId=new(), botId="other", title="Slack"),
                            dict(self.agent, orcaSessionId=new(), state="closed", title="종료")])
        self.discover()
        changes = self.r.db.total_changes
        self.discover()
        self.assertEqual(changes, self.r.db.total_changes)
        self.assertEqual([p for p, _ in self.api.history], ["/v1/relay/sessions"])
        self.assertTrue(all(a[:2] in self.lists for a, _ in self.events))
        entries = self.registered()[0]
        self.assertEqual({e["title"] for e in entries}, {"서비스 · 비공개 제목", "문서 · 편집"})
        for secret in (self.sid, folder["orcaSessionId"], "/local/", "보내면 안 되는 원문"):
            self.assertNotIn(secret, json.dumps(entries, ensure_ascii=False))
        self.r.run("sessions", "")
        self.assertEqual(entries, self.registered()[-1])

    def test_project_closure_reappearance_and_duplicate_titles(self):
        self.configure_projects()
        self.agents.append(dict(self.agent, orcaSessionId=new()))
        self.discover()
        entries = self.registered()[-1]
        self.assertEqual(len({x["title"] for x in entries}), 2)
        refs = {x["ref"] for x in entries}
        self.agents.clear()
        self.discover()
        self.assertEqual(self.registered()[-1], [])
        self.agents.append(dict(self.agent, title="/private/path/" + self.sid))
        self.discover()
        entry = self.registered()[-1][0]
        self.assertIn(entry["ref"], refs)
        self.assertEqual(entry["title"], "서비스 · 채팅")

    def test_discovery_shortens_display_only_and_respects_hidden_projects(self):
        self.configure_projects()
        self.lists["repo", "list"]["repos"].append(dict(id="hidden", displayName="숨김", hiddenAt=100))
        self.lists["worktree", "list"]["worktrees"].append(dict(id="tree", hiddenAt=100))
        self.agent["title"] = "가" * 90 + "🔒" * 40
        self.agents.extend([
            dict(self.agent, orcaSessionId=new(), title=self.agent["title"] + "둘"),
            dict(self.agent, orcaSessionId=new(), title="숨길 제목\n다음 줄"),
            dict(self.agent, orcaSessionId=new(), worktreeId="hidden::/tmp/h", title="숨김 저장소"),
            dict(self.agent, orcaSessionId=new(), worktreeId="tree", title="숨김 작업 트리"),
        ])
        self.discover()
        labels = [s["title"] for s in self.registered()[-1]]
        self.assertEqual(len(set(labels)), 3)
        self.assertIn("서비스 · 채팅", labels)
        self.assertEqual(sum("… · chat · " in label for label in labels), 2)
        self.assertTrue(all(len(label.encode("utf-16-le")) <= 256 for label in labels))
        self.assertEqual(self.r.get(f"grant:{self.sid}:*")["title"], self.agent["title"])

    def test_discover_launch_agent_empty_environment_registers_once(self):
        self.configure_projects()
        with patch.dict(os.environ, clear=True), patch.object(relay, "api", return_value={}) as request:
            self.r.run("discover", "")
            self.r.run("discover", "")
            request.assert_called_once()
            self.assertEqual(request.call_args.args[0], "relay/sessions")
            self.agent["title"] = "다시 등록"
            self.r.run("discover", "")
            self.assertEqual(request.call_count, 2)
            self.assertEqual(request.call_args.args[1]["sessions"][0]["title"], "서비스 · 다시 등록")

    def test_discovery_terminal_uses_current_tab_and_live_handle(self):
        self.configure_projects()
        term = dict(worktreeId="w", tabId="tab", leafId="leaf", connected=True,
                    writable=True, orphaned=False, handle="term_private")
        layout = dict(worktreeId="w", root=dict(tabs=[dict(tabId="tab", title="검증")]))
        self.lists["terminal", "list"] = dict(terminals=[term], visualLayouts=[layout])
        self.agent.update(kind="terminal", worktreeId="w", paneKey="tab:leaf", title="실행중인 명령")
        self.discover()
        self.assertEqual(self.registered()[-1][0]["title"], "서비스 · 검증")
        term["connected"] = False
        self.discover()
        self.assertEqual(self.registered()[-1], [])

    def test_native_folder_from_ps_excludes_bots_and_hidden_repositories(self):
        self.configure_projects()
        self.lists["repo", "list"]["repos"].append(dict(id="hidden", hiddenAt=1))
        for key in ("work", "hidden", "bot", "home"):
            tree = "folder:native-" + key
            self.agents.append(dict(self.agent, orcaSessionId=new(), repo=None, worktreeId=tree, title=key))
            self.lists["worktree", "ps"]["worktrees"].append(
                dict(worktreeId=tree, workspaceKind="folder-workspace", repo="폴더", repoId=key,
                     bot="mailbox" if key == "bot" else None, botHome=key == "home", prompt="외부 금지"))
        self.discover()
        self.assertEqual({row["title"] for row in self.registered()[-1]}, {"폴더 · work", "서비스 · 비공개 제목"})
        self.assertNotIn("외부 금지", json.dumps(self.registered(), ensure_ascii=False))

    def test_over_100_sessions_registered_atomically(self):
        self.configure_projects()
        self.agents[:] = [dict(self.agent, title=str(i) + "가" * 70, orcaSessionId=new()) for i in range(120)]
        self.discover()
        self.assertEqual(len(self.registered()), 1)
        self.assertEqual(len(self.registered()[0]), 120)
        self.assertEqual(relay.SESSION_BYTES, 1_048_576)
        with patch.object(relay, "SESSION_BYTES", 16384), self.assertRaises(relay.DiscoveryHold):
            self.discover()
        self.lists["agent", "list"]["truncated"] = True
        self.agents.clear()
        with self.assertRaises(relay.DiscoveryHold):
            self.discover()
        self.assertEqual(len(self.registered()), 1)

    def test_local_discovery_hold_allows_direct_recovery(self):
        self.private_request()
        self.configure_projects()
        self.cfg["grants"] = [dict(sid=self.sid, kind="chat", channels=["dot-mac"])]
        self.reload_config()
        with patch.object(relay, "SESSION_BYTES", 1):
            self.r.run("recover", "")
        self.assertFalse(self.registered())
        self.assertEqual(self.r.get(self.key)["state"], "waiting")
        self.assertIn("기존 서버 목록", self.out.getvalue())

    def reserve_answer(self, unattended=True):
        self.configure_projects()
        self.cfg["unattended"] = unattended
        self.reload_config()
        self.discover()
        self.r.run("deliver", self.wake)
        self.mailbox[0]["from_handle"] = self.cfg["bot"]
        if unattended:
            self.read_request()
        answer = self.draft(self.key)
        with patch.object(relay, "review"), patch.object(self.r, "post"):
            self.r.run("finalize", answer)
        self.assertEqual(self.r.get(answer)["state"], "reserved")
        self.api.responses["/v1/inbox"] = (200, {"items": []})
        return answer

    def test_truncated_list_still_recovers_existing_answer(self):
        answer = self.reserve_answer()
        self.agents.clear()
        self.lists["agent", "list"]["truncated"] = True
        self.r.run("recover", "")
        self.assertEqual(self.r.get(answer)["state"], "done")
        self.assertEqual(len(self.registered()), 1)

    def test_renamed_reserved_answer_uses_current_label_once(self):
        answer = self.reserve_answer()
        self.agent["title"] = "새 이름"
        self.r.run("recover", "")
        self.r.run("recover", "")
        self.assertEqual(self.r.get(answer)["state"], "done")
        self.assertEqual([b for a, b in self.events if a[1] == "post"], ["[서비스 · 새 이름]\n최종본"])

    def test_reserved_answer_disambiguates_duplicate_titles(self):
        answer = self.reserve_answer()
        self.agents.append(dict(self.agent, orcaSessionId=new()))
        self.r.run("recover", "")
        self.assertIn(" · chat · ", self.r.get(answer)["label"])
        self.assertEqual(self.r.get(answer)["state"], "done")

    def test_manual_approval_does_not_allow_relabel(self):
        answer = self.reserve_answer(False)
        self.agent["title"] = "새 이름"
        self.r.run("recover", "")
        self.assertEqual(self.r.get(answer)["state"], "reserved")
        self.assertFalse(any(a[1] == "post" for a, _ in self.events))

    def test_renaming_cannot_change_reserved_text_or_thread(self):
        answer = self.reserve_answer()
        self.agent["title"] = "새 이름"
        job = self.r.get(answer)
        for field, value in (("slack_thread_ts", "1000000003.000000"), ("text", "다른 내용"), ("slack_channel", "C999")):
            with patch.dict(job["reservation"], {field: value}):
                self.r.save(job)
                self.r.run("recover", "")
                self.assertEqual(self.r.get(answer)["state"], "reserved")
        self.assertFalse(any(a[1] == "post" for a, _ in self.events))

    def test_discovered_session_unattended_and_exited_session_blocked(self):
        self.configure_projects()
        self.discover()
        self.new_room_round_trip()
        self.agents.clear()
        with self.assertRaises(relay.Hold):
            self.draft()

    def test_discovery_adopts_previous_waiting_job_and_reuses_receipt(self):
        self.start_request()
        job = self.r.get(self.key)
        self.r.save(dict(key=f"grant:{self.sid}:planning", sid=self.sid, channel="planning",
                         ref=job["ref"], delegation=job["delegation"]))
        self.configure_projects()
        self.cfg.update(previous_channels={"planning": "T1:C1:U0"})
        self.reload_config()
        self.discover()
        self.read_request()
        answer = self.draft(self.key)
        self.r.run("finalize", answer)
        self.assertEqual(self.r.get(self.key)["state"], "done")
        self.assertEqual([a[2] for a, _ in self.events if a[1] == "post"], [self.wake])

    def test_discovery_reconciles_previous_post_without_posting(self):
        job = self.unknown_post()
        self.r.save(dict(key=f"grant:{self.sid}:planning", sid=self.sid, channel="planning", ref=job["ref"]))
        self.configure_projects()
        self.cfg.update(previous_channels={"planning": "T1:C1:U0"})
        self.reload_config()
        self.discover()
        self.r.run("deliver", job["key"])
        self.assertEqual(self.r.get(job["key"])["state"], "done")
        self.assertFalse(any(a[1] == "post" for a, _ in self.events))

    def test_discover_retains_prior_room_and_explicit_direct_only(self):
        self.configure_projects()
        previous = "orca-" + new()
        self.r.save(dict(key=f"grant:{self.sid}:planning", sid=self.sid, channel="planning", ref=previous))
        self.cfg["previous_channels"] = {"planning": "T1:C1:U0"}
        self.cfg["grants"] = [dict(sid=self.sid, kind="chat", channels=["dot-mac"])]
        self.reload_config()
        self.discover()
        entries = self.registered()[-1]
        self.assertEqual(entries[0]["bindings"]["T1:C1:U0"], previous)
        direct = self.r.get(f"grant:{self.sid}:dot-mac")
        self.assertEqual(entries[1]["ref"], direct["ref"])
        self.assertIsNone(direct["delegation"])
        with self.assertRaises(relay.Hold):
            self.r.grant(self.sid, "muse-mac")

    def test_wake_chat_only_receives_slack_and_returns_to_home(self):
        with patch.dict(os.environ, ORCA_AGENT_SESSION_ID=self.wake_chat):
            self.r.run("deliver", self.wake)
            self.assertEqual(self.r.get(self.key)["sender"], self.wake_chat)
            self.assertEqual(len(self.mailbox), 1)
            ref = self.draft(self.key)
            command = next(a for a, b in self.events if b == "mailbox:" + ref)
            self.assertEqual(command[:5], ("orchestration", "send", "--to", "bot:existing", "--chat"))
            self.assertEqual(command[5], self.bot)
            self.assertEqual(command[command.index("--thread-id") + 1], self.r.get(self.key)["thread"])
            for action, value in (("sessions", ""), ("recover", ""), ("finalize", ref),
                                  ("deliver", ref), ("finalize", self.wake)):
                with self.subTest(action=action), self.assertRaises(relay.Hold):
                    self.r.run(action, value)
            self.assertFalse(any(a[1] == "post" for a, _ in self.events))
        with patch.dict(self.mailbox[-1], thread_id="wrong"), self.assertRaises(relay.Hold):
            self.r.run("finalize", ref)
        with patch.object(relay, "review") as review:
            self.r.run("finalize", ref)
        review.assert_called_once()
        self.assertEqual(self.r.get(self.key)["state"], "done")

    def test_wake_chat_rejects_bad_identity_before_api(self):
        owner, current = self.chats["chats"]
        before = list(self.api.history)
        with patch.dict(os.environ, ORCA_AGENT_SESSION_ID=self.wake_chat):
            for target, key, value in ((self.chats, "bot", "another"), (current, "self", False),
                                        (current, "self", 1), (current, "id", new()), (current, "closed", True),
                                        (owner, "id", new()), (owner, "self", True), (owner, "closed", True)):
                with self.subTest(key=key), patch.dict(target, {key: value}), self.assertRaises(relay.Hold):
                    self.r.run("deliver", self.wake)
        self.assertEqual(before, self.api.history)
        self.assertFalse(self.mailbox)

    def test_wake_chat_requires_matching_slack_message(self):
        with patch.dict(os.environ, ORCA_AGENT_SESSION_ID=self.wake_chat), self.assertRaises(relay.Hold):
            self.r.run("deliver", self.wake.replace("T1", "T2"))
        self.assertNotIn(self.claim, [p for p, _ in self.api.history])
        self.assertFalse(self.mailbox)

    def test_home_recovery_updates_only_changed_delegations(self):
        self.api.responses["/v1/inbox"] = (200, {"items": []})
        self.r.run("recover", "")
        self.cfg["grants"][0]["public_title"] = "변경"
        self.config.write_text(json.dumps(self.cfg))
        updated = relay.Relay(self.home)
        self.addCleanup(updated.db.close)
        updated.run("recover", "")
        updated.run("recover", "")
        entries = [body["sessions"] for path, body in self.api.history if path.endswith("/sessions")]
        self.assertEqual(len(entries), 2)
        self.assertEqual(entries[-1][0]["title"], "변경")
        self.assertEqual(entries[0][0]["ref"], entries[-1][0]["ref"])
        self.assertFalse(self.mailbox)

    def unattended(self, enabled=True):
        self.cfg["grants"][0]["unattended"] = enabled
        self.config.write_text(json.dumps(self.cfg))
        self.r = relay.Relay(self.home)
        self.addCleanup(self.r.db.close)

    def start_request(self):
        self.unattended()
        self.r.run("deliver", self.wake)
        self.mailbox[0]["from_handle"] = "orca_session_id:" + self.bot
        self.assertIn("./relay.py read " + self.key, self.mailbox[0]["body"])
        self.assertNotIn(self.item["text"], self.mailbox[0]["body"])

    def read_request(self):
        with patch.dict(os.environ, ORCA_AGENT_SESSION_ID=self.sid):
            self.r.run("read", self.key)

    def test_unattended_round_trip_once(self):
        self.start_request()
        self.read_request()
        data = json.loads(self.out.getvalue().splitlines()[-1])
        self.assertEqual(data, dict(id=self.key, channel="planning", kind="request",
                                    external_text=self.item["text"], **{"from": "muse"}))
        with self.assertRaises(relay.Hold):
            self.read_request()
        ref = self.draft(self.key)
        with self.assertRaises(relay.Hold):
            self.draft(self.key)
        with patch.object(relay, "review") as review:
            self.r.run("finalize", ref)
            self.r.run("finalize", ref)
            review.assert_not_called()
        self.assertEqual([a[2] for a, _ in self.events if a[1] == "post"], [self.wake])
        with self.assertRaises(relay.Hold):
            self.read_request()

    def test_unattended_direct_request(self):
        self.private_request()
        self.unattended()
        self.r.run("recover", "")
        self.mailbox[0]["from_handle"] = self.cfg["bot"]
        self.read_request()
        ref = self.draft(self.key)
        with patch.object(relay, "review") as review:
            self.r.run("finalize", ref)
            review.assert_not_called()
        self.assertEqual(self.r.get(self.key)["state"], "done")
        self.assertFalse(any(a[0] == "slack" for a, _ in self.events))

    def test_unattended_denies_forgery_and_revocation(self):
        self.start_request()
        with self.assertRaises(relay.Hold):
            self.r.run("read", self.key)
        with patch.dict(self.mailbox[0], from_handle="other"), self.assertRaises(relay.Hold):
            self.read_request()
        with self.assertRaises(relay.Hold):
            self.draft(self.key)
        for field, value in (("from", "dot"), ("text", "교체"), ("kind", "result"),
                             ("thread_id", new()), ("channel", "muse-mac"), ("session_ref", "other")):
            with patch.dict(self.item, {field: value}), self.assertRaises(relay.Hold):
                self.read_request()
        job = self.r.get(self.key)
        job["item"]["text"] = "다른 원문"
        self.r.save(job)
        with self.assertRaises(relay.Hold):
            self.read_request()
        self.r.save(job, item=self.item)
        self.read_request()
        for value in ("MAILBOX_RELAY_KEY=secret", "token=hidden", self.item["session_ref"]):
            with self.assertRaises(relay.Hold):
                self.draft(self.key, value)
        ref = self.draft(self.key)
        self.unattended(False)
        with self.assertRaises(relay.Hold):
            self.r.run("finalize", ref)
        self.assertFalse(any(a[1] == "post" for a, _ in self.events))

    def test_unattended_never_applies_retroactively(self):
        self.unattended("true")
        self.r.run("deliver", self.wake)
        self.unattended()
        with self.assertRaises(relay.Hold):
            self.read_request()
        self.assertNotIn("./relay.py read", self.mailbox[0]["body"])
        ref = self.draft(self.key)
        with patch.object(relay, "review") as review:
            self.r.run("finalize", ref)
            review.assert_called_once()

    def test_result_never_starts_work(self):
        self.unattended()
        self.receive_result()
        self.assertNotIn("./relay.py read", self.mailbox[-1]["body"])
        with self.assertRaises(relay.Hold):
            self.read_request()

    def test_final_and_receipt_recovery(self):
        self.api.responses[self.confirm] = (503, {})
        with self.assertRaises(relay.Hold):
            self.r.run("deliver", self.wake)
        self.api.responses[self.confirm] = (200, {})
        self.r.run("recover", "")
        self.assertEqual(len(self.mailbox), 1)
        self.assertEqual(self.r.get(self.key)["state"], "waiting")
        ref = self.draft(self.key)
        self.api.responses[self.published] = (503, {})
        with patch.object(relay, "review") as review, self.assertRaises(relay.Hold):
            self.r.run("finalize", ref)
        review.assert_called_once()
        self.api.responses[self.published] = (200, {})
        self.r.run("recover", "")
        self.r.run("finalize", ref)
        self.assertEqual(self.r.get(self.key)["state"], "done")
        self.assertEqual([a[2] for a, _ in self.events if a[1] == "post"], [self.wake])
        for hidden in ("비공개", "최종본", self.sid, "secret"):
            self.assertNotIn(hidden, self.out.getvalue())
            self.assertNotIn(hidden, self.mailbox[0]["body"])

    def test_reject_mismatches_before_claim(self):
        for key, value in [("slack_user", "U3"), ("slack_channel", "C2"), ("session_ref", "wrong")]:
            with self.subTest(key=key), self.assertRaises(relay.Hold):
                self.r.receive({**self.item, key: value})
        self.read[0]["text"] = "@Orca"
        with self.assertRaises(relay.Hold):
            self.r.run("deliver", self.wake)
        self.assertNotIn(self.claim, [p for p, _ in self.api.history])

    def test_wrong_owner_and_cancel(self):
        self.r.run("deliver", self.wake)
        ref = self.draft(self.key)
        self.mailbox[-1]["from_handle"] = "other"
        with self.assertRaises(relay.Hold):
            self.r.run("finalize", ref)
        self.mailbox[-1]["from_handle"] = self.handle
        with patch.object(relay, "review", side_effect=relay.Hold), self.assertRaises(relay.Hold):
            self.r.run("finalize", ref)
        self.assertFalse(any(a[1] == "post" for a, _ in self.events))

    def test_result_replies_only_to_original_mail(self):
        self.receive_result()

    def receive_result(self):
        ref = self.draft()
        self.api.responses["/v1/relay/outbox"] = (200, dict(id=self.post, channel="planning",
                                                          slack_channel="C1", text="<@U2> 최종본"))
        self.r.run("deliver", ref)
        self.item.update(kind="result", reply_to=self.post)
        self.api.responses[f"/v1/inbox/{self.key}/ack"] = (200, {})
        self.r.run("deliver", self.wake)
        reply = next(a for a, _ in self.events if a[1] == "reply")
        self.assertEqual(reply[3], self.mailbox[0]["id"])
        self.assertEqual(self.r.get(self.key)["state"], "done")

    def test_unconfirmed_mail_never_repeats(self):
        self.r.run("deliver", self.wake)
        self.r.save(self.r.get(self.key), state="mail_unknown", request="lost")
        self.r.run("recover", "")
        self.assertEqual(len(self.mailbox), 1)

    def test_double_colon_wake(self):
        self.read[0]["ref"] = self.wake.replace(":100", "::100")
        with patch.dict(os.environ, ORCA_AGENT_SESSION_ID=self.wake_chat):
            self.r.run("deliver", self.read[0]["ref"])
        self.assertEqual(self.r.get(self.key)["state"], "waiting")

    def unknown_post(self):
        ref = self.draft()
        self.api.responses["/v1/relay/outbox"] = (200, dict(id=self.post, channel="planning",
                                                          slack_channel="C1", text="<@U2> 최종본"))
        self.read.clear()
        with patch.object(self.r, "reconcile", side_effect=relay.Hold), self.assertRaises(relay.Hold):
            self.r.run("deliver", ref)
        self.read[0]["ref"] = "slack:T1:C1::1000000002.000000"
        self.read[0]["text"] += "\n"
        self.read[0]["author"] = "중계"
        return self.r.get(ref)

    def test_root_proof_alias_and_trailing_newline(self):
        job = self.unknown_post()
        self.r.resume(job)
        self.assertEqual(job["ts"], "1000000002.000000")
        self.assertEqual(job["state"], "done")
        self.assertEqual(sum(a[1] == "post" for a, _ in self.events), 1)

    def test_unrelated_or_ambiguous_proof_stays_unknown(self):
        job = self.unknown_post()
        original = self.read[0]
        for wrong in [dict(app=False), dict(userId="U3"), dict(text="다름"),
                      dict(ref="slack:T1:C2::1000000002.000000"), dict(ref="slack:T1:C1::1000000003.000000"),
                      dict(ref="slack:T1:C1:1000000001.000000:1000000002.000000")]:
            with patch.dict(original, wrong), self.assertRaises(relay.Hold):
                self.r.resume(job)
        self.read.append(dict(original, ref=job["proof"]))
        with self.assertRaises(relay.Hold):
            self.r.resume(job)
        self.assertEqual(job["state"], "post_unknown")
        self.assertEqual(sum(a[1] == "post" for a, _ in self.events), 1)

    def post_links(self, source, rendered, read):
        with patch.dict(os.environ, ORCA_AGENT_SESSION_ID=self.sid):
            self.r.draft("planning", None, None, source)
        ref = self.mailbox[-1]["body"].split(":")[1]
        self.api.responses["/v1/relay/outbox"] = (200, dict(id=self.post, channel="planning",
                                                          slack_channel="C1", text=rendered))
        real = self.cli

        def slack(*args, body="", record=None):
            result = real(*args, body=body, record=record)
            if args[:2] == ("slack", "post"):
                self.posted = body
                self.read[-1]["text"] = body.replace(rendered, read)
            return result
        with patch.object(relay, "cli", side_effect=slack):
            self.r.run("deliver", ref)
        return self.r.get(ref)

    def test_links_survive_post_and_receipt(self):
        url = "https://a.test/?x=1&y=2"
        escaped = "https://a.test/?x=1&amp;y=2"
        cases = [
            (f"<{url}|G&마켓>", f"[G&amp;마켓]({url})", f"<{escaped}|G&amp;마켓>"),
            (f"[표]({url}) <끝>", f"[표]({url}) &lt;끝&gt;", f"<{escaped}|표> &lt;끝&gt;"),
            (f"[표]({url}) <끝>", f"[표]({url}) &lt;끝&gt;", f"[표]({url}) <끝>"),
            (url, url, f"<{escaped}>"),
            (f"<{url}>", f"[{escaped}]({url})", f"<{escaped}|{escaped}>"),
            ("[위키](https://a.test/A_(b))", "[위키](https://a.test/A_%28b%29)", "<https://a.test/A_(b)|위키>"),
            ("<https://a.test/1|[공지] 글>", "[[공지] 글](https://a.test/1)", "<https://a.test/1|[공지] 글>"),
            ("&lt;https://a.test/1&gt;", "&amp;lt;https://a.test/1&amp;gt;", "&amp;lt;<https://a.test/1&amp;gt;>"),
            ("https://a.test/한글", "https://a.test/한글", "<https://a.test/%ED%95%9C%EA%B8%80>"),
        ]
        for source, rendered, read in cases:
            with self.subTest(source=source, read=read):
                self.assertEqual(self.post_links(source, rendered, read)["state"], "done")
                self.assertTrue(self.posted.endswith("\n" + rendered))
                self.read.pop()

    def test_changed_link_is_not_confirmed_or_posted(self):
        source = "[표](https://a.test/1)"
        for read in ("<https://a.test/2|표>", "<https://a.test/1|다른 이름>", "표"):
            with self.subTest(read=read), self.assertRaises(relay.Hold):
                self.post_links(source, source, read)
            self.read.pop()
        posts = sum(a[1] == "post" for a, _ in self.events)
        for rendered in ("[표](https://a.test/2)", source + " <@U3>", source + " <!here>"):
            with self.subTest(rendered=rendered), self.assertRaises(relay.Hold):
                self.post_links(source, rendered, rendered)
        self.assertEqual(sum(a[1] == "post" for a, _ in self.events), posts)

    def test_temporary_receipt_requires_direct_resolution(self):
        job = self.unknown_post()
        self.r.save(job, proof="slack:T1:C1::queued-123")
        with self.assertRaises(relay.Hold):
            self.r.resume(job)
        relay.inspect_proof(self.home, job["key"])
        self.assertNotIn("queued-123", self.out.getvalue())
        self.assertIn("empty:opaque", self.out.getvalue())
        with patch.dict(os.environ, ORCA_AGENT_SESSION_ID=self.sid), self.assertRaises(relay.Hold):
            relay.inspect_proof(self.home, "")
        self.resolved = self.read[0]["ref"]
        self.r.resume(job)
        self.assertEqual(job["state"], "done")
        self.assertEqual(sum(a[1] == "post" for a, _ in self.events), 1)
        self.assertEqual(self.events[-1][0][2], job["proof"])

    def test_unknown_post_never_repeats(self):
        ref = self.draft()
        self.api.responses["/v1/relay/outbox"] = (200, dict(id=self.post, channel="planning",
                                                          slack_channel="C1", text="<@U2> 최종본"))
        self.read = []
        with patch.object(self.r, "reconcile", side_effect=relay.Hold), self.assertRaises(relay.Hold):
            self.r.run("deliver", ref)
        self.read.clear()
        self.r.run("recover", "")
        self.assertEqual(self.r.get(ref)["state"], "post_unknown")
        self.assertEqual(sum(a[1] == "post" for a, _ in self.events), 1)

    def test_terminal_tab_title(self):
        place = dict(orcaSessionId=self.sid, kind="terminal", state="done", worktreeId="w", paneKey="tab:leaf")
        term = dict(tabId="tab", leafId="leaf", handle="term_test", title="실행 명령", worktreeId="w",
                    connected=True, writable=True, orphaned=False)
        layout = dict(worktreeId="w", root=dict(tabs=[dict(tabId="tab", title="탭")]))
        with patch.object(relay, "cli", side_effect=[dict(place, places=[place]),
                                                    dict(terminals=[term], visualLayouts=[layout])]):
            found = relay.locate(self.sid)
        self.assertEqual((found["title"], found["target"]), ("탭", "term_test"))

    def private_request(self):
        sessions = next(data["sessions"] for path, data in self.api.history if path.endswith("/sessions"))
        private = next(entry for entry in sessions if entry["channels"] == ["dot-mac"])
        self.assertEqual(private["title"], "비공개")
        self.assertNotIn(private["ref"], self.out.getvalue())
        self.events.clear()
        self.item.update(channel="dot-mac", session_ref=private["ref"], **{"from": "dot"})
        for field in list(self.item):
            if field.startswith("slack_"):
                del self.item[field]
        self.api.responses[self.claim][1]["channel"] = "dot-mac"
        self.api.responses[f"/v1/relay/{self.key}/finalize"] = (
            200, dict(id=self.post, channel="dot-mac", status="LOCAL", text="최종본")
        )

    def test_private_recovery_skips_slack(self):
        self.private_request()
        self.r.run("recover", "")
        self.assertEqual(self.r.get(self.key)["state"], "waiting")
        self.assertIn((self.confirm, dict(claim_token="secret", receipt=self.mailbox[0]["id"])), self.api.history)
        ref = self.draft(self.key)
        with patch.object(relay, "review") as review:
            self.r.run("finalize", ref)
            self.r.run("finalize", ref)
        review.assert_called_once()
        self.assertEqual(self.r.get(self.key)["state"], "done")
        answers = [body for path, body in self.api.history if path.endswith("/finalize")]
        self.assertEqual(answers, [dict(session_ref=self.item["session_ref"], text="최종본")])
        self.assertFalse(any(a[0] == "slack" for a, _ in self.events))
        self.assertFalse(any(p.endswith("/ack") for p, _ in self.api.history))

    def test_private_reassignment_before_first_read(self):
        self.private_request()
        self.sid = new()
        self.cfg["grants"][0]["sid"] = self.sid
        self.config.write_text(json.dumps(self.cfg))
        other = relay.Relay(self.home)
        self.addCleanup(other.db.close)
        other.sync()
        other.run("recover", "")
        self.assertFalse(self.mailbox)
        self.assertNotIn(self.claim, [p for p, _ in self.api.history])

    def test_private_request_without_session_ref_is_held_before_claim_and_on_resume(self):
        self.private_request()
        del self.item["session_ref"]
        self.r.run("recover", "")
        self.assertNotIn(self.claim, [p for p, _ in self.api.history])
        grant = self.r.grant(self.sid, "dot-mac")
        self.r.new(self.key, grant, state="claimed", item=self.item)
        with self.assertRaises(relay.Hold):
            self.r.resume(self.r.get(self.key))
        self.assertFalse(self.mailbox)

    def test_paused_grant_blocks_delivery(self):
        self.cfg["grants"][0]["paused"] = True
        self.config.write_text(json.dumps(self.cfg))
        with self.assertRaises(relay.Hold):
            self.r.run("deliver", self.wake)
        self.assertFalse(self.mailbox)

    def test_recovery_requires_authenticated_relay_access(self):
        for status in (401, 403, 404, 503):
            self.api.history.clear()
            self.api.responses["/v1/relay/pending"] = (status, {})
            with self.subTest(status=status), self.assertRaises(relay.Hold):
                self.r.run("recover", "")
            self.assertEqual(self.api.history, [("/v1/relay/pending", {})])
            self.assertFalse(self.mailbox)

    def test_server_cannot_replace_approved_body(self):
        self.r.run("deliver", self.wake)
        ref = self.draft(self.key)
        self.api.responses[f"/v1/relay/{self.key}/finalize"][1]["text"] = "교체"
        with patch.object(relay, "review"), self.assertRaises(relay.Hold):
            self.r.run("finalize", ref)
        self.assertFalse(any(a[1] == "post" for a, _ in self.events))

    def test_duplicate_wake_and_changed_final(self):
        self.r.run("deliver", self.wake)
        self.r.run("deliver", self.wake)
        self.assertEqual(len(self.mailbox), 1)
        first = self.draft(self.key)
        second = self.draft(self.key, "다른 답")
        with patch.object(relay, "review"):
            self.r.run("finalize", first)
            with self.assertRaises(relay.Hold):
                self.r.run("finalize", second)
        self.assertEqual(sum(a[1] == "post" for a, _ in self.events), 1)


class CLITests(unittest.TestCase):
    def test_stdin_only_and_secret_removed(self):
        with tempfile.TemporaryDirectory() as tmp:
            fake = Path(tmp) / "orca"
            fake.write_text("""#!/usr/bin/python3
import os, sys, json
assert 'MAILBOX_RELAY_KEY' not in os.environ
assert '원문' not in str(sys.argv)
assert sys.stdin.read() == '원문'
print(json.dumps({'ok': True, 'result': {'accepted': True}}))
""")
            fake.chmod(0o700)
            with patch.dict(os.environ, ORCA_CLI_COMMAND=str(fake), MAILBOX_RELAY_KEY="x" * 32):
                result = relay.cli("slack", "post", "slack:T1:C1", "--text-file", "-", body="원문")
            self.assertTrue(result["accepted"])


class CredentialsTests(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        home = Path(temp.name)
        self.key = home / "relay.key"
        self.key.write_text("z" * 32 + "\n")
        self.key.chmod(0o600)
        for mock in (patch.object(relay, "HOME", home), patch.dict(os.environ, clear=True)):
            mock.start()
            self.addCleanup(mock.stop)

    def test_file_key_always_uses_pinned_https(self):
        for url in ("http://127.0.0.1:8080/v1", "https://example.invalid/v1"):
            with patch.dict(os.environ, MAILBOX_URL=url), patch("http.client.HTTPSConnection") as https, \
                    patch("http.client.HTTPConnection") as http:
                response = https.return_value.getresponse.return_value
                response.status = 200
                response.read.return_value = b'{}'
                relay.api("relay/pending")
                http.assert_not_called()
                https.assert_called_once_with("agent-mailbox.homelab.robinjoon.xyz", None, timeout=15)
                args = https.return_value.request.call_args.args
                self.assertEqual(args[1], "/v1/relay/pending?agent=mac/inbox")
                self.assertEqual(args[3]["Authorization"], "Bearer " + "z" * 32)

    def test_env_key_precedes_file(self):
        self.key.unlink()
        with patch.dict(os.environ, MAILBOX_RELAY_KEY="e" * 32, MAILBOX_URL="http://127.0.0.1/v1"):
            self.assertEqual(relay.credentials(), ("http://127.0.0.1/v1", "e" * 32))

    def test_reject_wrong_permissions_owner_and_symlink(self):
        for mode in (0o400, 0o640, 0o644, 0o700):
            self.key.chmod(mode)
            with self.assertRaises(relay.Hold):
                relay.credentials()
        self.key.chmod(0o600)
        with patch("os.getuid", return_value=-1), self.assertRaises(relay.Hold):
            relay.credentials()
        target = self.key.rename(self.key.with_name("other"))
        self.key.symlink_to(target)
        with self.assertRaises(OSError):
            relay.credentials()
