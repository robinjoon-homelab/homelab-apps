package xyz.robinjoon.agentdocs.client.ui.document

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import xyz.robinjoon.agentdocs.client.ClientConflict
import xyz.robinjoon.agentdocs.client.ClientDocument
import xyz.robinjoon.agentdocs.client.DataInputTime
import xyz.robinjoon.agentdocs.client.editor.EditorBlock

/** Title, path, status, tags and assignee: the fields the document header edits. */
data class DocumentMeta(
    val title: String,
    val path: String,
    val status: String,
    val tags: List<String>,
    val assignee: String? = null,
) {
    companion object {
        fun of(document: ClientDocument) =
            DocumentMeta(document.summary.title, document.summary.path, document.status, document.tags, document.assignee)
    }
}

sealed interface SaveState {
    /** Everything the user typed is on the server. */
    data object Saved : SaveState

    /** Input waits for the pause before it is sent. */
    data object Pending : SaveState

    data object Saving : SaveState

    /** The last save failed; the input stays here until a retry succeeds. */
    data class Failed(val message: String) : SaveState

    /** Both sides changed the same blocks or order; the user chooses per block before saving again. */
    data class Conflict(val merge: BlockMerge, val current: ClientDocument) : SaveState
}

/**
 * Save session of one open document, following the web editor session: input is sent about a second after
 * typing stops, one request at a time with pending input coalesced to the latest, a stale base (409) is
 * merged three ways against the current server body, and unresolved overlaps wait for the user.
 *
 * [blocks] is the list the editor shows. It is replaced only by merges, conflict choices and remote refreshes,
 * never by a save response, so the block the user is typing into is never swapped out.
 */
class DocumentSession(
    initial: ClientDocument,
    private val scope: CoroutineScope,
    private val save: suspend (ClientDocument) -> ClientDocument,
    private val load: suspend (String) -> ClientDocument,
    private val debounceMillis: Long = 1_000,
) {
    /** Last document the server confirmed; its version is the base of the next save. */
    var base by mutableStateOf(initial)
        private set
    var blocks by mutableStateOf(initial.blocks)
        private set
    var meta by mutableStateOf(DocumentMeta.of(initial))
        private set
    var state by mutableStateOf<SaveState>(SaveState.Saved)
        private set

    /** Set when a merge took the server's value for a header field the user had changed too. */
    var notice by mutableStateOf<String?>(null)

    /** Input times for the data owner's edit statistics; sent along with saves and closed on leave. */
    val inputTime = DataInputTime()

    private var dirty = false
    private var debounceJob: Job? = null
    private var saveJob: Job? = null

    /**
     * "unauthenticated" or "not_found" once the server takes the document away from this viewer. Every read and
     * write stops for good, like the web's access revocation, while the editor keeps the input on screen.
     */
    var revoked by mutableStateOf<String?>(null)
        private set

    /** True while a permission change is checked against the latest document; nothing is saved meanwhile. */
    var resuming by mutableStateOf(false)
        private set

    /** Why that check failed; saving stays stopped until [recheckAccess] succeeds. */
    var recoveryError by mutableStateOf<String?>(null)
        private set

    val id: String get() = base.id
    val writable: Boolean get() = base.canEdit && revoked == null && !resuming && recoveryError == null
    val hasUnsaved: Boolean get() = state != SaveState.Saved

    fun edit(next: List<EditorBlock>) {
        if (next != blocks) inputTime.mark()
        blocks = next
        markDirty(debounceMillis)
    }

    fun editMeta(next: DocumentMeta) {
        if (next == meta) return
        inputTime.mark()
        meta = next
        markDirty(0)
    }

    /** Sends pending input now, for "다시 저장" and before actions that need the saved body. */
    fun saveNow() {
        debounceJob?.cancel()
        if (dirty) startSave()
    }

    /** Saves pending input and waits; true when nothing is left unsaved. */
    suspend fun flush(): Boolean {
        saveNow()
        saveJob?.join()
        return state == SaveState.Saved
    }

    /** Applies the user's per-block choices. Conflicts that changed meanwhile ask again. */
    fun resolve(choices: Map<String, Side>, order: Side?) {
        val conflict = state as? SaveState.Conflict ?: return
        val current = conflict.current
        val merge = mergeBlocks(base.blocks, blocks, current.blocks)
        val unanswered = merge.conflicts.any { it.id !in choices } || (merge.orderConflict && order == null)
        if (unanswered) {
            state = SaveState.Conflict(merge, current)
            return
        }
        adopt(current, merge.apply(choices, order ?: merge.defaultOrder))
        dirty = true
        state = SaveState.Pending
        startSave()
    }

    /**
     * Reads the server body again, the stand-in for the web's change events. Without local input the editor
     * takes it as is; with input it merges like a stale save. Returns false when the read failed.
     */
    suspend fun refresh(): Boolean {
        if (revoked != null) return false
        if (saveJob?.isActive == true) saveJob?.join()
        val current = try {
            load(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return false
        }
        if (revoked != null) return false
        applyRemote(current)
        return true
    }

    /** Closes every write path at once; pending input stays in [blocks] and [meta] for copying. */
    fun revoke(reason: String) {
        if (revoked != null) return
        revoked = reason
        resuming = false
        debounceJob?.cancel()
    }

    /**
     * A permission change from the server, handled like the web: stop saving right away, read the document
     * again and save pending input only if the latest document still allows editing.
     */
    suspend fun recheckAccess() {
        if (revoked != null) return
        resuming = true
        recoveryError = null
        debounceJob?.cancel()
        if (saveJob?.isActive == true) saveJob?.join()
        val current = try {
            load(id)
        } catch (e: CancellationException) {
            resuming = false
            throw e
        } catch (e: Exception) {
            resuming = false
            recoveryError = e.message?.takeIf { it.isNotBlank() } ?: "권한을 확인하지 못했습니다."
            return
        }
        resuming = false
        if (revoked != null) return
        applyRemote(current)
        if (dirty && writable && state !is SaveState.Conflict) startSave()
    }

    private fun applyRemote(current: ClientDocument) {
        if (current.version == base.version && current.permission == base.permission) return
        if (!dirty && state == SaveState.Saved) {
            base = current
            blocks = current.blocks
            meta = DocumentMeta.of(current)
            return
        }
        if (state is SaveState.Conflict) {
            state = SaveState.Conflict(mergeBlocks(base.blocks, blocks, current.blocks), current)
            return
        }
        mergeWith(current)
        if (state !is SaveState.Conflict) startSave()
    }

    private fun markDirty(wait: Long) {
        dirty = true
        if (state is SaveState.Conflict) return
        state = SaveState.Pending
        debounceJob?.cancel()
        debounceJob = scope.launch {
            if (wait > 0) delay(wait)
            startSave()
        }
    }

    private fun startSave() {
        if (saveJob?.isActive == true || state is SaveState.Conflict) return
        saveJob = scope.launch { runSaves() }
    }

    private suspend fun runSaves() {
        var staleRetries = 0
        while (dirty) {
            if (!writable) {
                // Revoked or paused: the input stays pending and the access banner offers a copy.
                state = if (base.canEdit) SaveState.Pending
                else SaveState.Failed("편집 권한이 없어 저장하지 않았습니다. 입력을 복사해 보관하세요.")
                return
            }
            dirty = false
            val sentBlocks = blocks
            val sentMeta = meta
            state = SaveState.Saving
            try {
                base = inputTime.save(base.withDraft(sentBlocks, sentMeta), save)
            } catch (e: CancellationException) {
                dirty = true
                throw e
            } catch (e: ClientConflict) {
                dirty = true
                if (++staleRetries > 3) {
                    state = SaveState.Failed("문서가 계속 바뀌고 있어 저장하지 못했습니다. 잠시 뒤 다시 저장하세요.")
                    return
                }
                val current = try {
                    load(id)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    state = SaveState.Failed("최신 문서를 불러오지 못했습니다. ${e.message.orEmpty()}".trim())
                    return
                }
                mergeWith(current)
                if (state is SaveState.Conflict) return
            } catch (e: Exception) {
                dirty = true
                state = SaveState.Failed(e.message?.takeIf { it.isNotBlank() } ?: "저장하지 못했습니다.")
                return
            }
        }
        state = SaveState.Saved
    }

    /** Merges local input with [current]; no suspension inside, so input typed meanwhile is included. */
    private fun mergeWith(current: ClientDocument) {
        val merge = mergeBlocks(base.blocks, blocks, current.blocks)
        if (!merge.clean) {
            state = SaveState.Conflict(merge, current)
            return
        }
        adopt(current, merge.apply())
        dirty = true
        state = SaveState.Pending
    }

    private fun adopt(current: ClientDocument, merged: List<EditorBlock>) {
        val baseMeta = DocumentMeta.of(base)
        val theirs = DocumentMeta.of(current)
        val (nextMeta, overridden) = mergeMeta(baseMeta, meta, theirs)
        notice = if (overridden) "다른 곳에서 함께 바꾼 문서 정보는 현재 값으로 맞췄습니다." else notice
        base = current
        meta = nextMeta
        // Keep the editor's own list when nothing changed so it keeps the cursor and undo history.
        val unchanged = merged.size == blocks.size && merged.zip(blocks).all { (a, b) -> a.id == b.id && sameContent(a, b) }
        if (!unchanged) blocks = merged
    }
}

/** Field-wise merge of the header: a field changed only locally keeps the local value. */
internal fun mergeMeta(base: DocumentMeta, mine: DocumentMeta, theirs: DocumentMeta): Pair<DocumentMeta, Boolean> {
    var overridden = false
    fun <T> pick(b: T, m: T, t: T): T = when {
        m == b -> t
        t == b || t == m -> m
        else -> {
            overridden = true
            t
        }
    }
    val merged = DocumentMeta(
        title = pick(base.title, mine.title, theirs.title),
        path = pick(base.path, mine.path, theirs.path),
        status = pick(base.status, mine.status, theirs.status),
        tags = pick(base.tags, mine.tags, theirs.tags),
        assignee = pick(base.assignee, mine.assignee, theirs.assignee),
    )
    return merged to overridden
}

private fun ClientDocument.withDraft(blocks: List<EditorBlock>, meta: DocumentMeta) = copy(
    summary = summary.copy(title = meta.title, path = meta.path),
    blocks = blocks,
    status = meta.status,
    tags = meta.tags,
    assignee = meta.assignee,
)
