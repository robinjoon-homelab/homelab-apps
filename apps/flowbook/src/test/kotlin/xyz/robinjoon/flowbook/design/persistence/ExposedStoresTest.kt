package xyz.robinjoon.flowbook.design.persistence

import homelab.testing.postgres.MigratedPostgresDatabase
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import xyz.robinjoon.flowbook.design.adapter.outbound.look.AllowListLookVerifier
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.ExposedFlowListStore
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.ExposedFlowRepository
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.ExposedKitRepository
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.ExposedOperationStore
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.ExposedReleaseStore
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.ExposedSpaceRepository
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.FlowsTable
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.OperationsTable
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.SpacesTable
import xyz.robinjoon.flowbook.design.application.model.FlowListQuery
import xyz.robinjoon.flowbook.design.application.model.Progress
import xyz.robinjoon.flowbook.design.application.model.Receipt
import xyz.robinjoon.flowbook.design.application.model.RequestMark
import xyz.robinjoon.flowbook.design.application.model.Requester
import xyz.robinjoon.flowbook.design.application.model.Revision
import xyz.robinjoon.flowbook.design.application.service.WriteJournal
import xyz.robinjoon.flowbook.design.application.service.progress
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.PartState
import xyz.robinjoon.flowbook.design.domain.TakenException
import xyz.robinjoon.flowbook.design.domain.accepted
import xyz.robinjoon.flowbook.design.domain.flow.Flow
import xyz.robinjoon.flowbook.design.domain.flow.FlowChange
import xyz.robinjoon.flowbook.design.domain.flow.FlowContent
import xyz.robinjoon.flowbook.design.domain.flow.FlowId
import xyz.robinjoon.flowbook.design.domain.flow.FlowLabel
import xyz.robinjoon.flowbook.design.domain.flow.FlowSnapshot
import xyz.robinjoon.flowbook.design.domain.flow.Stage
import xyz.robinjoon.flowbook.design.domain.flow.catalog
import xyz.robinjoon.flowbook.design.domain.flow.exemption
import xyz.robinjoon.flowbook.design.domain.flow.graph.Frame
import xyz.robinjoon.flowbook.design.domain.flow.graph.GapRule
import xyz.robinjoon.flowbook.design.domain.flow.graph.Node
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeKind
import xyz.robinjoon.flowbook.design.domain.flow.graph.ScreenContent
import xyz.robinjoon.flowbook.design.domain.flow.graph.StateKind
import xyz.robinjoon.flowbook.design.domain.flow.label
import xyz.robinjoon.flowbook.design.domain.flow.node
import xyz.robinjoon.flowbook.design.domain.flow.screen.Display
import xyz.robinjoon.flowbook.design.domain.flow.screen.Edit
import xyz.robinjoon.flowbook.design.domain.flow.screen.ElementId
import xyz.robinjoon.flowbook.design.domain.flow.screen.Position
import xyz.robinjoon.flowbook.design.domain.flow.screen.ScreenBody
import xyz.robinjoon.flowbook.design.domain.flow.screen.ScreenRule
import xyz.robinjoon.flowbook.design.domain.flow.screen.StateBody
import xyz.robinjoon.flowbook.design.domain.flow.space
import xyz.robinjoon.flowbook.design.domain.kit.Kit
import xyz.robinjoon.flowbook.design.domain.kit.KitChange
import xyz.robinjoon.flowbook.design.domain.kit.Release
import xyz.robinjoon.flowbook.design.domain.space.GitRemote
import xyz.robinjoon.flowbook.design.domain.space.Space
import xyz.robinjoon.flowbook.design.example.NotesFlow
import xyz.robinjoon.flowbook.design.example.NotesKit
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class ExposedStoresTest {
    private val database = MigratedPostgresDatabase()
    private val spaces = ExposedSpaceRepository()
    private val kits = ExposedKitRepository()
    private val releases = ExposedReleaseStore(2)
    private val flows = ExposedFlowRepository(releases)
    private val revision = Revision("이유", "owner", "claude-code", Instant.parse("2026-12-27T00:00:00Z"))
    private val published =
        Kit
            .start(space)
            .change(NotesKit.changes, AllowListLookVerifier()::verify)
            .accepted()
            .publish(AllowListLookVerifier()::unseen)
            .accepted()
    private val label = FlowLabel("메모", "notes")

    @AfterEach
    fun close() = database.close()

    @Test
    fun `스페이스와 디자인 시스템 초안을 그대로 되살린다`() {
        val saved = Space.create(space, "메모", "notes").link(GitRemote.of("git@github.com:org/repo.git"))
        prepare(saved)

        database.inTransaction {
            assertThat(spaces.findBySlug("notes")?.remotes).isEqualTo(saved.remotes)
            assertThat(spaces.findAll(setOf(space)).map { it.name }).containsExactly("메모")
            assertThat(spaces.findAll(emptySet())).isEmpty()
            val kit = kits.lock(space)
            assertThat(kit?.draft).isEqualTo(published.kit.draft)
            assertThat(listOf(kit?.revision, kit?.released)).containsExactly(1, 1)
            assertThat(releases.find(space, 1)).isEqualTo(published.release)
            assertThat(releases.find(space, 2)).isNull()
        }
        assertThatThrownBy {
            database.inTransaction {
                spaces.add(
                    Space.create(saved.id, "또", "notes"),
                )
            }
        }.isInstanceOf(TakenException::class.java)
    }

    @Test
    fun `메모 앱의 노드와 본문을 그대로 되살린다`() {
        prepare()
        val changes =
            listOf(FlowChange.UseKit(published.release.catalog(space))) + NotesFlow.nodes.map(FlowChange::PutNode) + NotesFlow.bodies
        val flow = newFlow(label).change(changes).accepted()

        database.inTransaction { flows.add(flow, revision) }

        val restored = database.inTransaction { flows.find(flow.id) }
        assertThat(restored?.content).isEqualTo(flow.content)
        assertThat(restored?.stage).isEqualTo(Stage.COMPLETE)
        assertThat(listOf(restored?.label, restored?.version, restored?.space)).containsExactly(label, 1, space)
    }

    @Test
    fun `드물게 쓰는 값도 잃지 않는다`() {
        prepare()
        val skips = mapOf(GapRule.EMPTY_STATE_MISSING to "기본 항목이 있다")
        val phone = node("a", NodeKind.Screen(ScreenContent.LIST, Frame.PHONE)).copy(skips = skips)
        val odd = label("odd", visible = false).copy(display = Display(PartState.ERROR, repeated = true, visible = false))
        val edits =
            listOf(
                Edit.Change(
                    ElementId("odd"),
                    mapOf("flag" to InputValue.Flag(false), "image" to InputValue.Image("asset-1")),
                    PartState.BUSY,
                ),
                Edit.Show(ElementId("odd")),
                Edit.Insert(ElementId("odd"), Position.Before, listOf(label("one"), exemption("two").copy(visible = false))),
                Edit.Insert(ElementId("odd"), Position.Into("content"), listOf(label("three"))),
            )
        val bodies = mapOf(NodeId("a") to ScreenBody(listOf(odd)), NodeId("s") to StateBody(edits))
        val content = FlowContent(nodes = listOf(phone, state()), bodies = bodies, frame = Frame.TABLET)
        val flow = Flow.restore(FlowSnapshot(FlowId(UUID.randomUUID()), space, label, content, 3, Instant.EPOCH))

        database.inTransaction { flows.add(flow, revision) }

        val restored = database.inTransaction { flows.find(flow.id) }
        assertThat(restored?.content).isEqualTo(flow.content)
        assertThat(restored?.trashedAt).isEqualTo(Instant.EPOCH)
    }

    @Test
    fun `저장할 때마다 그때의 본문이 버전으로 남고 이름만 바꾸면 남지 않는다`() {
        prepare()
        val first = newFlow(label).change(listOf(FlowChange.PutNode(node("start", NodeKind.Start)))).accepted()
        val second = first.change(listOf(FlowChange.PutNode(node("end", NodeKind.End)))).accepted()
        database.inTransaction { flows.add(first, revision) }
        database.inTransaction { flows.save(second, revision) }
        database.inTransaction { flows.relabel(second.relabel(FlowLabel("새 이름", "moved"))) }

        database.inTransaction {
            assertThat(flows.contentAt(first.id, 1)).isEqualTo(first.content)
            assertThat(flows.contentAt(first.id, 2)).isEqualTo(second.content)
            assertThat(flows.contentAt(first.id, 3)).isNull()
            assertThat(flows.find(first.id)?.label).isEqualTo(FlowLabel("새 이름", "moved"))
        }
    }

    @Test
    fun `경로는 휴지통 밖에서만 겹칠 수 없다`() {
        prepare()
        val first = newFlow(label).change(emptyList()).accepted()
        database.inTransaction { flows.add(first, revision) }

        assertThatThrownBy { database.inTransaction { flows.add(newFlow(label).change(emptyList()).accepted(), revision) } }
            .isInstanceOf(TakenException::class.java)
        database.inTransaction { flows.relabel(first.trash(Instant.EPOCH)) }
        database.inTransaction { flows.add(newFlow(label).change(emptyList()).accepted(), revision) }
    }

    @Test
    fun `발행이 취소되면 같은 번호로 다시 발행한 내용을 읽는다`() {
        prepare()
        val (cancelled, real) =
            listOf("#fff", "#eee").map { value ->
                published.kit
                    .change(
                        listOf(
                            KitChange.PutToken(
                                published.kit.draft.tokens[0]
                                    .copy(value = value),
                            ),
                        ),
                    ) { emptyList() }
                    .accepted()
                    .publish { emptyList() }
                    .accepted()
                    .release
            }
        assertThat(cancelled.version).isEqualTo(2)
        runCatching {
            database.inTransaction {
                releases.add(space, cancelled, revision)
                error("취소")
            }
        }
        assertThat(database.inTransaction { releases.find(space, 2) }).isNull()
        database.inTransaction { releases.add(space, real, revision) }

        assertThat(database.inTransaction { releases.find(space, 2) }).isEqualTo(real).isNotEqualTo(cancelled)
        assertThat(database.inTransaction { releases.find(space, 1) }).isEqualTo(Release(1, published.release.design))
    }

    @Test
    fun `지금 규칙에 어긋난 이름과 경로와 주소도 읽고 고칠 수 있다`() {
        prepare(Space.create(space, "메모", "notes"))
        val flow = Flow.start(FlowId(UUID.randomUUID()), space, label)
        database.inTransaction {
            flows.add(flow, revision)
            FlowsTable.update({ FlowsTable.id eq flow.id.value }) {
                it[path] = "옛 규칙/Main"
                it[title] = "가".repeat(300)
            }
            SpacesTable.update({ SpacesTable.id eq space.value }) {
                it[name] = "나".repeat(300)
                it[remotes] = listOf("옛 주소")
            }
        }

        database.inTransaction {
            val stored = requireNotNull(flows.find(flow.id))
            assertThat(ExposedFlowListStore().list(FlowListQuery(setOf(space), null, false, null, 10)).map { it.label.path })
                .containsExactly("옛 규칙/Main")
            flows.relabel(stored.relabel(stored.label.moved("new/main")))
            val kept = requireNotNull(spaces.lock(space))
            assertThat(kept.link(GitRemote.of("git@github.com:org/new.git")).remotes.map { it.value })
                .containsExactly("옛 주소", "github.com/org/new")
            spaces.save(kept.rename("새 이름"))
        }
        database.inTransaction {
            assertThat(flows.find(flow.id)?.label?.path).isEqualTo("new/main")
            assertThat(spaces.find(space)?.name).isEqualTo("새 이름")
        }
    }

    @Test
    fun `7일이 지난 재전송 기록은 새 저장을 처리할 때 100개까지만 치운다`() {
        val operations = ExposedOperationStore()
        val now = Instant.parse("2026-12-27T00:00:00Z")
        val journal = WriteJournal(operations, Clock.fixed(now, ZoneOffset.UTC))
        val requester = Requester("owner", "codex", commenter = true, editor = true, spaces = null, connection = UUID.randomUUID())
        val week = Duration.ofDays(7)
        database.inTransaction {
            for (index in 1..130) {
                operations.claim(
                    requester.key,
                    RequestMark("old-$index", "f"),
                    now - week - Duration.ofSeconds(index.toLong()),
                )
            }
            operations.claim(requester.key, RequestMark("recent", "f"), now - week)
            operations.complete(requester.key, RequestMark("recent", "f"), Receipt(space))
        }

        fun left() = database.inTransaction { OperationsTable.selectAll().map { it[OperationsTable.opId] } }
        database.inTransaction { journal.once(requester, RequestMark("new-1", "f")) { Receipt(space) } }

        assertThat(left()).hasSize(32).contains("recent", "new-1", "old-1", "old-30").doesNotContain("old-31", "old-130")
        // 다시 보낸 요청은 저장하지 않으므로 치우지도 않는다.
        database.inTransaction { journal.once(requester, RequestMark("recent", "f")) { error("다시 저장하면 안 된다") } }
        assertThat(left()).hasSize(32)
        database.inTransaction { journal.once(requester, RequestMark("new-2", "f")) { Receipt(space) } }
        assertThat(left()).containsExactlyInAnyOrder("recent", "new-1", "new-2")
    }

    @Test
    fun `끝낸 요청의 결과를 그대로 돌려주고 요청자가 다르면 따로 센다`() {
        val operations = ExposedOperationStore()
        val mark = RequestMark("op", "f")
        val warning = Finding(ScreenRule.EXEMPTION_REPEATED, listOf("a", "sign"), listOf("a", "b"))
        val receipt =
            Receipt(
                space,
                UUID.randomUUID(),
                3,
                2,
                Progress(Stage.SCREENS, mapOf("BODY_MISSING" to 4), listOf(warning), listOf(NodeId("a-empty"))),
            )

        database.inTransaction {
            assertThat(operations.claim("agent:1", mark, Instant.EPOCH)).isNull()
            operations.complete("agent:1", mark, receipt)
        }

        database.inTransaction {
            val done = operations.claim("agent:1", mark.copy(fingerprint = "other"), Instant.EPOCH)
            assertThat(done?.fingerprint).isEqualTo("f")
            assertThat(done?.receipt?.copy(progress = null)).isEqualTo(receipt.copy(progress = null))
            assertThat(done?.receipt?.progress?.left).isEqualTo(mapOf("BODY_MISSING" to 4))
            val restored =
                done
                    ?.receipt
                    ?.progress
                    ?.warnings
                    ?.single()
            assertThat(
                listOf(restored?.rule?.name, restored?.target, restored?.values),
            ).containsExactly(warning.rule.name, warning.target, warning.values)
            assertThat(operations.claim("agent:2", mark, Instant.EPOCH)).isNull()
        }
    }

    private fun prepare(saved: Space = Space.create(space, "메모", "notes")) {
        database.inTransaction {
            spaces.add(saved)
            kits.add(published.kit)
            releases.add(space, published.release, revision)
        }
    }

    private fun newFlow(label: FlowLabel) = Flow.start(FlowId(UUID.randomUUID()), space, label)

    private fun state(): Node = node("s", NodeKind.State(NodeId("a"), StateKind.FAILED))
}
