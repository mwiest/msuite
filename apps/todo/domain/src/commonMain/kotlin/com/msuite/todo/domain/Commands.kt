package com.msuite.todo.domain

import com.msuite.core.model.CellKey
import com.msuite.core.model.CoreFields
import com.msuite.core.model.FieldId
import com.msuite.core.model.FractionalIndex
import com.msuite.core.model.Value
import com.msuite.core.model.ValueCodec
import com.msuite.core.sync.Replica
import kotlinx.datetime.LocalDate
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.uuid.Uuid

/** List edits, each one [Replica.write]. [random] is the position jitter (decision 0004), [newId] makes record IDs. */
class ListCommands(
    private val replica: Replica,
    private val random: Random = Random.Default,
    private val newId: () -> Uuid = Uuid::random,
) {
    /**
     * Creates "My Tasks" with [title] (the device language, decision 0055) unless the record has
     * any cell, e.g. from a sync or a delete elsewhere. Returns whether it wrote.
     */
    suspend fun createMyTasksIfMissing(title: String): Boolean {
        if (replica.cells(TodoIds.MY_TASKS).isNotEmpty()) return false
        replica.write(TodoIds.MY_TASKS, newList(title))
        return true
    }

    /** Appends a list at the end. */
    suspend fun create(title: String): Uuid = newId().also { replica.write(it, newList(title)) }

    suspend fun rename(id: Uuid, title: String) =
        replica.edit(id, TodoTypes.LIST, TodoFields.TITLE to Value.Text(title))

    /** Writes only the tombstone; the list's tasks are hidden at read time (decision 0032). */
    suspend fun delete(id: Uuid) {
        require(id != TodoIds.MY_TASKS) { "My Tasks can't be deleted" }
        replica.edit(id, TodoTypes.LIST, CoreFields.DELETED to Value.Bool(true))
    }

    /** Moves the list to [toIndex] in the order shown. */
    suspend fun move(id: Uuid, toIndex: Int) {
        replica.requireType(id, TodoTypes.LIST)
        val others = state().lists.filter { it.id != id }.map { it.position }
        replica.write(id, TodoFields.POSITION to Value.Text(positionAt(others, toIndex, random)))
    }

    private suspend fun newList(title: String): List<Pair<FieldId, Value?>> = listOf(
        CoreFields.TYPE to Value.Int64(TodoTypes.LIST),
        TodoFields.TITLE to Value.Text(title),
        TodoFields.POSITION to Value.Text(positionAt(state().lists.map { it.position }, Int.MAX_VALUE, random)),
    )

    private suspend fun state() = projectTodos(replica.cells())
}

/**
 * Task edits, each one [Replica.write]. [random] is the position jitter (decision 0004), [newId] makes record IDs,
 * [clock] dates completions.
 */
class TaskCommands(
    private val replica: Replica,
    private val random: Random = Random.Default,
    private val newId: () -> Uuid = Uuid::random,
    private val clock: Clock = Clock.System,
) {
    /** Creates a task at the top of the live list [listId]; details left at their defaults aren't written. */
    suspend fun create(
        listId: Uuid,
        title: String,
        notes: String = "",
        due: LocalDate? = null,
        starred: Boolean = false,
    ): Uuid {
        val state = projectTodos(replica.cells())
        require(state.lists.any { it.id == listId }) { "list $listId isn't live" }
        val position = positionAt(state.tasks(listId).map { it.position }, 0, random)
        val fields = buildList {
            add(CoreFields.TYPE to Value.Int64(TodoTypes.TASK))
            add(TodoFields.LIST to Value.Ref(listId))
            add(TodoFields.TITLE to Value.Text(title))
            add(TodoFields.POSITION to Value.Text(position))
            if (notes.isNotEmpty()) add(TodoFields.NOTES to Value.Text(notes))
            due?.let { add(TodoFields.DUE to Value.Date(it)) }
            if (starred) add(TodoFields.STARRED to Value.Bool(true))
        }
        return newId().also { replica.write(it, fields) }
    }

    suspend fun setTitle(id: Uuid, title: String) = replica.edit(
        id,
        TodoTypes.TASK,
        TodoFields.TITLE to Value.Text(title),
    )

    suspend fun setNotes(id: Uuid, notes: String) = replica.edit(
        id,
        TodoTypes.TASK,
        TodoFields.NOTES to Value.Text(notes),
    )

    /** `null` clears the due date. */
    suspend fun setDue(id: Uuid, due: LocalDate?) = replica.edit(
        id,
        TodoTypes.TASK,
        TodoFields.DUE to due?.let(Value::Date),
    )

    suspend fun setStarred(id: Uuid, starred: Boolean) = replica.edit(
        id,
        TodoTypes.TASK,
        TodoFields.STARRED to Value.Bool(starred),
    )

    suspend fun setDone(id: Uuid, done: Boolean) = replica.edit(
        id,
        TodoTypes.TASK,
        TodoFields.DONE_AT to if (done) Value.Int64(clock.now().toEpochMilliseconds()) else null,
    )

    /**
     * Turns each legacy `DONE = true` without a done time into `DONE_AT` = the done cell's HLC time, and clears the
     * flag, so it runs once per task (decision 0088). Every device derives the same value. Returns how many it wrote.
     */
    suspend fun migrateDone(): Int {
        val legacy = replica.cells().groupBy { it.key.recordId }.mapNotNull { (id, cells) ->
            val flag = cells.find { it.key.fieldId == TodoFields.DONE } ?: return@mapNotNull null
            val dated = cells.any { it.key.fieldId == TodoFields.DONE_AT && ValueCodec.decode(it.value) != null }
            if (ValueCodec.decode(flag.value) !=
                Value.Bool(true)
            ) {
                null
            } else {
                id to flag.stamp.hlc.pt.takeUnless { dated }
            }
        }
        legacy.forEach { (id, pt) ->
            replica.write(
                id,
                listOfNotNull<Pair<FieldId, Value?>>(
                    TodoFields.DONE to null,
                    pt?.let {
                        TodoFields.DONE_AT to
                            Value.Int64(it)
                    },
                ),
            )
        }
        return legacy.size
    }

    suspend fun delete(id: Uuid) = replica.edit(id, TodoTypes.TASK, CoreFields.DELETED to Value.Bool(true))

    /** Moves the visible task to [toIndex] among its list's tasks with the same done state, in the order shown. */
    suspend fun move(id: Uuid, toIndex: Int) {
        replica.requireType(id, TodoTypes.TASK)
        val state = projectTodos(replica.cells())
        val task =
            requireNotNull(state.lists.flatMap { state.tasks(it.id) }.find { it.id == id }) { "task $id is hidden" }
        // Open and done tasks are sorted apart, so only one group is in position order.
        val others = state.tasks(task.listId).filter { it.id != id && it.done == task.done }.map { it.position }
        replica.write(id, TodoFields.POSITION to Value.Text(positionAt(others, toIndex, random)))
    }
}

private suspend fun Replica.write(id: Uuid, vararg fields: Pair<FieldId, Value?>) = write(id, fields.asList())

/** Writes [fields] to an existing record of [type], hidden or not; any other ID is a caller bug. */
private suspend fun Replica.edit(id: Uuid, type: Long, vararg fields: Pair<FieldId, Value?>) {
    requireType(id, type)
    write(id, fields.asList())
}

private suspend fun Replica.requireType(id: Uuid, type: Long) {
    val typeCell = cells(id).find { it.key.fieldId == CoreFields.TYPE }
    require(typeCell != null && ValueCodec.decode(typeCell.value) == Value.Int64(type)) { "$id isn't of type $type" }
}

private suspend fun Replica.write(id: Uuid, fields: List<Pair<FieldId, Value?>>) {
    write(fields.associate { (field, value) -> CellKey(id, field) to ValueCodec.encode(value) })
}

/** A key that sorts at [index] among [positions] (sorted, without the item being placed). */
private fun positionAt(positions: List<String>, index: Int, random: Random): String {
    val at = index.coerceIn(0, positions.size)
    val before = positions.getOrNull(at - 1)
    val after = positions.getOrNull(at)
    // Equal neighbours (concurrent inserts into one gap) leave no room between them: go after both.
    return if (before != null && after != null && before >= after) {
        FractionalIndex.keyBetween(after, null, random)
    } else {
        FractionalIndex.keyBetween(before, after, random)
    }
}
