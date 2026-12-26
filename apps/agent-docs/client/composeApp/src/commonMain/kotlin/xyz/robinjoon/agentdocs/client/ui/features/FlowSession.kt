package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.runtime.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.editor.flow.*
import xyz.robinjoon.agentdocs.client.ui.AppState
import xyz.robinjoon.agentdocs.client.ui.document.DocumentMeta

internal data class FlowFocus(
    val scope: FlowScope,
    val target: JsonObject? = null,
    val multiple: Set<JsonObject> = emptySet(),
)
private data class Snapshot(val blocks: FlowBlocks, val focus: FlowFocus)

internal class FlowSession(
    val app: AppState,
    initial: FlowDocument,
    val templates: JsonObject,
    val coroutine: CoroutineScope,
    edit: Boolean,
    private val query: String = "",
    val catalogs: JsonObject = JsonObject(emptyMap()),
) {
    var document by mutableStateOf(initial)
        private set
    private var original = if (initial.legacy) initial.blocks.legacyView(templates) else initial.blocks
    var blocks by mutableStateOf(original)
        private set
    private val linked = query.takeIf { it.startsWith("flow") }?.let { original.flowLocation(it) }
    var focus by mutableStateOf(linked?.let { FlowFocus(it.scope, it.target) }
        ?: FlowFocus(FlowScope(original.models("screen").first().design.flowId)))
        private set
    val scope get() = focus.scope
    val screens get() = blocks.models("screen")
    val screen get() = screens.first { it.design.flowId == scope.screen }
    val states get() = blocks.models("state").filter { it.design.str("screen") == scope.screen }
    val state get() = states.firstOrNull { it.design.flowId == scope.state }
    val annotations by derivedStateOf { scope.annotations(blocks) }
    val activeAnnotations by derivedStateOf {
        val visible = scene().root?.flatten()?.mapTo(mutableSetOf()) { it.target }.orEmpty()
        annotations.filter { (target, block) -> block.design.str("enabled") != "false" && target in visible }
    }
    var highlighted by mutableStateOf<JsonObject?>(null)
    var dragOffset by mutableStateOf(androidx.compose.ui.geometry.Offset.Zero)
    val selected get() = focus.target?.let { annotations[it] }
    val anchor get() = selected ?: state ?: screen
    val dirty get() = original != blocks
    var editing by mutableStateOf(edit && document.editable)
    var preview by mutableStateOf("")
    var error by mutableStateOf("")
    var saving by mutableStateOf(false)
    var conflict by mutableStateOf(false)
        private set
    var revoked by mutableStateOf(false)
        private set
    private var changed = false
    var panel by mutableStateOf(true)
    var comments by mutableStateOf(false)
    var details by mutableStateOf(emptyList<FlowThread>())
    val threads get() = details.map { it.thread }
    var historical by mutableStateOf<FlowSession?>(null)
    var historicalRevision by mutableStateOf(0L)
    private val drafts = mutableStateMapOf<Pair<String, String?>, String>()
    private val commentKey get() = anchor.flowId to state?.flowId
    var draft: String
        get() = drafts[commentKey].orEmpty()
        set(value) { drafts[commentKey] = value }

    fun here() = details.filter {
        it.thread.blockId == anchor.flowId && (it.viewedState == null || it.viewedState == state?.flowId)
    }.map { it.thread }
    var busy by mutableStateOf(false)

    private val uploads = mutableMapOf<String, ByteArray>()
    private val saveLock = Mutex()
    private val undo = mutableStateListOf<Snapshot>()
    private val redo = mutableStateListOf<Snapshot>()
    private val back = mutableStateListOf<FlowFocus>()
    private val forward = mutableStateListOf<FlowFocus>()
    val canBack get() = back.isNotEmpty()
    val canForward get() = forward.isNotEmpty()
    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()

    private val rendered by derivedStateOf { FlowScene(blocks.themed(scope, templates, catalogs, preview), scope) }
    fun scene() = rendered

    fun run(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        coroutine.launch {
            try {
                error = ""
                action()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                error = failure.message ?: "요청에 실패했습니다."
            } finally {
                busy = false
            }
        }
    }

    fun go(next: FlowFocus) {
        if (focus == next) return
        back.add(focus)
        forward.clear()
        focus = next
        highlighted = null
        panel = true
        comments = false
    }

    var multiMode by mutableStateOf(false)
    var shift = false
    var alt = false

    fun selectMany(targets: Set<JsonObject>) {
        focus = if (targets.size > 1) FlowFocus(scope, multiple = targets) else FlowFocus(scope, targets.firstOrNull())
        comments = false
        panel = true
    }

    fun select(target: JsonObject?) {
        if (editing && (multiMode || shift) && target != null) {
            val current = focus.multiple + listOfNotNull(focus.target)
            selectMany(if (target in current) current - target else current + target)
            return
        }
        if (editing && target != null) {
            val layers = scene().root?.flatten().orEmpty()
            val group = layers.firstOrNull { it.target == target }?.node?.str("group").orEmpty()
            if (group.isNotBlank()) {
                selectMany(layers.filter { it.node.str("group") == group }.map { it.target }.toSet())
                return
            }
        }
        focus = FlowFocus(scope, target)
        panel = true
        comments = false
    }

    fun travel(previous: Boolean) {
        val from = if (previous) back else forward
        val to = if (previous) forward else back
        while (from.isNotEmpty()) {
            val next = from.removeAt(from.lastIndex)
            if (screens.any { it.design.flowId == next.scope.screen }) {
                to.add(focus)
                focus = next
                return
            }
        }
    }

    fun follow(action: JsonObject?): Boolean {
        val dest = action?.obj("to") ?: return false
        val next = FlowScope(dest.str("screen"), dest.str("state"))
        if (next == scope || screens.none { it.design.flowId == next.screen }) return false
        if (next.state.isNotEmpty() && blocks.models("state").none {
                it.design.flowId == next.state && it.design.str("screen") == next.screen
            }) return false
        go(FlowFocus(next))
        return true
    }

    fun change(next: FlowBlocks, where: FlowFocus = focus) {
        if (!editing || conflict || !document.editable || next == blocks) return
        if (undo.size >= 80) undo.removeAt(0)
        undo.add(Snapshot(blocks, focus))
        redo.clear()
        blocks = next
        focus = where
    }

    fun history(previous: Boolean) {
        val from = if (previous) undo else redo
        val to = if (previous) redo else undo
        if (from.isEmpty() || !editing) return
        to.add(Snapshot(blocks, focus))
        val snapshot = from.removeAt(from.lastIndex)
        blocks = snapshot.blocks
        focus = snapshot.focus
    }

    fun setMode(edit: Boolean, theme: String = "") = run {
        if (conflict || (edit && editing)) return@run
        if (!edit && !save()) return@run
        if (document.legacy) {
            val next = if (edit || theme.isNotEmpty()) app.store.previewFlow(document) else document.blocks.legacyView(templates)
            val storage = screen.flowId
            val nextScreen = next.models("screen").firstOrNull { it.flowId == storage } ?: next.models("screen").first()
            original = next
            blocks = next
            focus = FlowFocus(FlowScope(nextScreen.design.flowId))
            undo.clear()
            redo.clear()
        }
        multiMode = false
        if (!edit && focus.multiple.isNotEmpty()) select(null)
        preview = theme
        editing = edit && document.editable
    }

    /** Keeps the picture too, since the server hands an image out only once a saved document contains it. */
    suspend fun uploadImage(file: NativeFile): String =
        app.store.flowImage(document, file.name, file.mediaType, file.bytes).also { uploads[it] = file.bytes }

    suspend fun imageBytes(asset: String) = uploads[asset] ?: app.store.mediaBytes(document.id, asset)

    /**
     * Saves the header fields that [next] changes from [opened], what the user saw. It waits for any save or move and
     * leaves the other fields as they then are. Fails without sending anything when one of those fields was changed
     * elsewhere since, or when the body before it could not be saved.
     */
    suspend fun updateHeader(opened: DocumentMeta, next: DocumentMeta) {
        check(save()) { error.ifEmpty { "본문을 저장하지 못해 문서 정보도 저장하지 않았습니다." } }
        saveLock.withLock {
            val base = document.version
            try {
                sendHeader(opened, next)
            } catch (stale: ClientConflict) {
                // 다른 곳에서 바뀐 것을 아직 몰랐다. 최신 문서를 읽고 겹치지 않으면 그 위에 다시 보낸다.
                adopt(app.store.openFlow(document.id))
                if (document.version == base) throw stale
                sendHeader(opened, next)
            }
            changed = true
        }
        app.refreshDocuments(document.space)
    }

    private suspend fun sendHeader(opened: DocumentMeta, next: DocumentMeta) {
        val overlaps = next.overlaps(DocumentMeta.of(document.header), opened)
        check(overlaps.isEmpty()) {
            "다른 곳에서 먼저 바뀐 항목이 있어 저장하지 않았습니다. 지금 값: ${overlaps.joinToString()}. 다시 열어 바꿔 주세요."
        }
        document = app.store.updateFlowHeader(document, next.applyTo(document.header, opened))
    }

    /**
     * Runs a tree move of this document, or of one above it. No save goes out meanwhile, so input typed during the
     * move is saved on the version the move left. Null without moving when the input before it could not be saved.
     */
    suspend fun moveInTree(move: suspend () -> FlowDocument): FlowDocument? {
        if (!save()) return null
        return saveLock.withLock {
            val moved = move()
            if (moved.id == document.id) {
                adopt(moved)
                // 다른 곳에서 바뀐 본문과 충돌했으면 옛 버전에 머문다. 그때는 확정할 것이 없다.
                if (document == moved) changed = true
            } else try {
                adopt(app.store.openFlow(document.id))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // 이동은 이미 끝났다. 새 버전은 뒤따르는 변경 알림에서 다시 읽는다.
            }
            moved
        }
    }

    suspend fun closeRevision(): Boolean {
        if (!save()) return false
        if (changed && document.editable) {
            try {
                app.store.finalizeDocument(document.header)
                changed = false
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                error = failure.message ?: "버전을 확정하지 못했습니다."
                return false
            }
        }
        return true
    }

    suspend fun observe() {
        try {
            app.store.documentEvents(document.id).collect { event ->
                saveLock.withLock {
                    when (event.type) {
                        "revoked", "permission" -> {
                            revoked = event.type == "revoked"
                            document = document.copy(permission = event.permission ?: "read")
                            if (!document.editable) editing = false
                            if (revoked) error = "문서 접근 권한이 사라졌습니다."
                        }
                        "invalidate" -> refresh()
                    }
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            error = failure.message ?: "문서 변경을 확인하지 못했습니다."
        }
    }

    fun reloadLatest() = run {
        saveLock.withLock {
            val current = app.store.openFlow(document.id)
            val next = if (current.legacy) current.blocks.legacyView(templates) else current.blocks
            val storage = screen.flowId
            val destination = next.models("screen").firstOrNull { it.flowId == storage } ?: next.models("screen").first()
            document = current
            original = next
            blocks = next
            focus = FlowFocus(FlowScope(destination.design.flowId))
            undo.clear()
            redo.clear()
            back.clear()
            forward.clear()
            editing = false
            preview = ""
            changed = false
            conflict = false
        }
        details = app.store.flowThreads(document)
    }

    private suspend fun refresh() {
        adopt(app.store.openFlow(document.id))
        details = app.store.flowThreads(document)
    }

    /** Takes over a newer version from the server. A changed body or a lost right to edit stops editing and a draft here. */
    private fun adopt(current: FlowDocument) {
        if (current.version <= document.version) return
        if (current.blocks == document.blocks && current.editable) {
            // 경로나 제목만 바뀌었다. 초안은 그대로 두고 다음 저장의 기준 버전만 옮긴다.
            document = current
        } else if (dirty || editing) {
            conflict = true
            editing = false
            error = "문서가 변경됐습니다. 초안을 보존하고 최신 내용을 확인하세요."
        } else {
            val storage = screen.flowId
            val next = if (current.legacy) current.blocks.legacyView(templates) else current.blocks
            document = current
            original = next
            blocks = next
            val destination = screens.firstOrNull { it.flowId == storage } ?: screens.first()
            focus = FlowFocus(FlowScope(destination.design.flowId))
            undo.clear()
            redo.clear()
        }
    }

    suspend fun save(): Boolean = saveLock.withLock {
        if (!dirty) return@withLock true
        if (conflict || revoked) return@withLock false
        saving = true
        val sent = blocks
        try {
            val saved = app.store.saveFlow(document, sent)
            changed = true
            document = saved
            original = saved.blocks
            if (blocks == sent) blocks = saved.blocks
            error = ""
            !dirty
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: ClientConflict) {
            conflict = true
            editing = false
            error = failure.message.orEmpty()
            false
        } catch (failure: Exception) {
            error = failure.message ?: "저장하지 못했습니다."
            false
        } finally {
            saving = false
        }
    }

    fun loadThreads(initial: Boolean = false) = run {
        if (initial && query.startsWith("flow") && linked == null) error = "이 화면, 상태 또는 요소를 찾을 수 없습니다."
        details = app.store.flowThreads(document)
        if (initial && query.startsWith("thread=")) {
            val item = details.firstOrNull { it.thread.id == query.substringAfter('=') }
            if (item == null) error = "댓글을 찾을 수 없습니다." else {
                openAnchor(item)
                comments = true
            }
        }
    }

    fun openHistorical(info: FlowThread) = run {
        val revision = info.revision ?: return@run
        val past = app.store.flowRevision(document, revision)
        val viewer = FlowSession(app, document.copy(blocks = past, permission = "read"), templates, coroutine, false, catalogs = catalogs)
        viewer.openAnchor(info)
        historicalRevision = revision
        historical = viewer
    }

    fun openAnchor(info: FlowThread) {
        val block = blocks.firstOrNull { it.flowId == info.thread.blockId }?.design ?: return
        val screen = if (block.kind == "screen") block.flowId else block.str("screen")
        if (screens.none { it.design.flowId == screen }) return
        val context = blocks.firstOrNull { it.flowId == info.viewedState }?.design?.flowId
        val state = if (block.kind == "state") block.flowId else block.str("state", context.orEmpty())
        val target = block["target"] as? JsonObject
        go(FlowFocus(FlowScope(screen, state), target))
    }

    fun post() = run {
        val block = anchor
        val key = commentKey
        val message = draft
        val viewedState = state?.flowId?.takeIf { block.design.kind == "annotation" && block.design.str("state").isEmpty() }
        if (!save()) return@run
        app.store.flowComment(document, block.flowId, viewedState, message)
        if (drafts[key] == message) drafts.remove(key)
        details = app.store.flowThreads(document)
    }
}
