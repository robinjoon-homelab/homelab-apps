package xyz.robinjoon.agentdocs.client.editor

/**
 * One body block, the unit the editor receives and emits.
 *
 * Contract with the screen that hosts `DocumentEditor`:
 * - [text] is the block's whole JSON object as the REST API sends it, without `hash`, for example
 *   `{"id":"a1b2c3d4e5","type":"heading","level":2,"text":"제목"}`. [id] and [type] repeat the object's
 *   fields so callers can key and filter without parsing.
 * - The editor keeps every field it does not understand and every block type it cannot edit
 *   (flow, design, unknown future types), so passing server objects through unchanged is what
 *   preserves unsupported data. A block the user did not touch comes back with the same [text].
 * - New blocks get a fresh 10 character `[a-z0-9]` id. Changing a block's kind keeps its id, and
 *   table edits keep row and column ids.
 * - The host saves. Drop empty paragraph, heading, quote and callout blocks only in the save payload,
 *   never in the list passed back as `blocks`, or the block the user is typing into disappears.
 * - Pass the list from `onChange` back as `blocks`. Lists the editor emitted recently are ignored;
 *   any other list (remote change, conflict choice, restore) replaces the content and clears undo.
 * - If [text] is not a JSON object it is read as the plain inline text of a [type] block.
 */
data class EditorBlock(val id: String, val type: String, val text: String)
