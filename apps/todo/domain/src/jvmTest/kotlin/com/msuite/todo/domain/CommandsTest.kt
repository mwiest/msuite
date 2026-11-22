package com.msuite.todo.domain

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.msuite.core.model.CellKey
import com.msuite.core.model.CoreFields
import com.msuite.core.model.DeviceId
import com.msuite.core.model.Value
import com.msuite.core.model.ValueCodec
import com.msuite.core.storage.LocalStore
import com.msuite.core.sync.Replica
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.datetime.LocalDate
import java.util.Properties
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** A wall clock that moves 1 ms per read, so every write gets a later HLC. */
private class SteppingClock : Clock {
    private var millis = 1_000L

    override fun now(): Instant = Instant.fromEpochMilliseconds(millis++)
}

/** A wall clock for task commands that stays put until [now] is set. */
private class SettableClock(var now: Instant) : Clock {
    override fun now(): Instant = now
}

private class Todo {
    val replica = Replica(
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties(), LocalStore.Schema),
        DeviceId(1),
        SteppingClock(),
    )
    val lists = ListCommands(replica, Random(1))
    val taskClock = SettableClock(Instant.fromEpochMilliseconds(500))
    val tasks = TaskCommands(replica, Random(2), clock = taskClock)

    suspend fun state() = projectTodos(replica.cells())
}

class CommandsTest : StringSpec({
    "the state flow emits the current state, then re-reads after each change" {
        val todo = Todo()
        val titles = async(Dispatchers.Unconfined) {
            todo.replica.todoStates().take(2).toList().map { state -> state.lists.map { it.title } }
        }
        todo.lists.createMyTasksIfMissing("My Tasks")
        titles.await() shouldContainExactly listOf(emptyList(), listOf("My Tasks"))
    }

    "My Tasks is created on first run only" {
        val todo = Todo()
        todo.lists.createMyTasksIfMissing("My Tasks") shouldBe true
        todo.lists.createMyTasksIfMissing("Meine Aufgaben") shouldBe false
        todo.state().lists.map { it.id to it.title } shouldContainExactly listOf(TodoIds.MY_TASKS to "My Tasks")
    }

    "My Tasks deleted elsewhere is not silently recreated (decision 0055)" {
        val todo = Todo()
        todo.lists.createMyTasksIfMissing("My Tasks")
        todo.replica.write(mapOf(CellKey(TodoIds.MY_TASKS, CoreFields.DELETED) to ValueCodec.encode(Value.Bool(true))))
        todo.lists.createMyTasksIfMissing("My Tasks") shouldBe false
        todo.state().lists.shouldBeEmpty()
    }

    "lists are appended, renamed and deleted" {
        val todo = Todo()
        todo.lists.createMyTasksIfMissing("My Tasks")
        val home = todo.lists.create("Home")
        val work = todo.lists.create("Work")
        todo.lists.rename(home, "House")
        todo.lists.delete(work)
        todo.state().lists.map { it.title } shouldContainExactly listOf("My Tasks", "House")
    }

    "My Tasks can't be deleted from the app" {
        val todo = Todo()
        todo.lists.createMyTasksIfMissing("My Tasks")
        shouldThrow<IllegalArgumentException> { todo.lists.delete(TodoIds.MY_TASKS) }
    }

    "a list moves to any index" {
        val todo = Todo()
        val (a, b, c) = listOf("A", "B", "C").map { todo.lists.create(it) }
        todo.lists.move(c, 0)
        todo.state().lists.map { it.id } shouldContainExactly listOf(c, a, b)
        todo.lists.move(c, 1)
        todo.state().lists.map { it.id } shouldContainExactly listOf(a, c, b)
        todo.lists.move(a, 2)
        todo.state().lists.map { it.id } shouldContainExactly listOf(c, b, a)
    }

    "a new task goes to the top of its list, with defaults" {
        val todo = Todo()
        val list = todo.lists.create("L")
        val first = todo.tasks.create(list, "first")
        val second = todo.tasks.create(list, "second")
        val tasks = todo.state().tasks(list)
        tasks.map { it.id } shouldContainExactly listOf(second, first)
        tasks.last().run {
            listId shouldBe list
            title shouldBe "first"
            notes shouldBe ""
            due shouldBe null
            starred shouldBe false
            done shouldBe false
        }
    }

    "a new task can carry its details, in the same write" {
        val todo = Todo()
        val list = todo.lists.create("L")
        val id = todo.tasks.create(list, "t", notes = "n", due = LocalDate(2026, 11, 22), starred = true)
        todo.state().tasks(list).single().run {
            notes shouldBe "n"
            due shouldBe LocalDate(2026, 11, 22)
            starred shouldBe true
            done shouldBe false
        }
        todo.replica.cells(id).map { it.stamp }.distinct().size shouldBe 1
    }

    "a task can't be created in a list that isn't live" {
        val todo = Todo()
        val list = todo.lists.create("L")
        todo.lists.delete(list)
        shouldThrow<IllegalArgumentException> { todo.tasks.create(list, "t") }
        shouldThrow<IllegalArgumentException> { todo.tasks.create(Uuid.random(), "t") }
    }

    "task fields are edited, and a due date can be cleared" {
        val todo = Todo()
        val list = todo.lists.create("L")
        val id = todo.tasks.create(list, "t")
        todo.tasks.setTitle(id, "title")
        todo.tasks.setNotes(id, "notes")
        todo.tasks.setDue(id, LocalDate(2026, 10, 20))
        todo.tasks.setStarred(id, true)
        todo.tasks.setDone(id, true)
        todo.state().tasks(list).single().copy(position = "") shouldBe
            Task(
                id,
                list,
                "title",
                "notes",
                LocalDate(2026, 10, 20),
                starred = true,
                doneAt = Instant.fromEpochMilliseconds(500),
                position = "",
            )
        todo.tasks.setDue(id, null)
        todo.state().tasks(list).single().due shouldBe null
    }

    "done records the time, the latest done shows first, and reopening clears it" {
        val todo = Todo()
        val list = todo.lists.create("L")
        val (first, second) = listOf("first", "second").map { todo.tasks.create(list, it) }
        todo.tasks.setDone(first, true)
        todo.taskClock.now = Instant.fromEpochMilliseconds(600)
        todo.tasks.setDone(second, true)
        todo.state().tasks(list).map { it.id to it.doneAt?.toEpochMilliseconds() } shouldContainExactly
            listOf(second to 600L, first to 500L)
        todo.tasks.setDone(second, false)
        todo.state().tasks(list).map { it.id to it.done } shouldContainExactly listOf(second to false, first to true)
    }

    "migration turns a legacy done flag into the done time of its cell's HLC, once" {
        val todo = Todo()
        val list = todo.lists.create("L")
        val (legacy, open, current) = listOf("legacy", "open", "current").map { todo.tasks.create(list, it) }
        todo.replica.write(
            mapOf(
                CellKey(legacy, TodoFields.DONE) to ValueCodec.encode(Value.Bool(true)),
                CellKey(open, TodoFields.DONE) to ValueCodec.encode(Value.Bool(false)),
            ),
        )
        todo.tasks.setDone(current, true)
        val flagged = todo.replica.cells(legacy).single { it.key.fieldId == TodoFields.DONE }.stamp.hlc.pt

        todo.tasks.migrateDone() shouldBe 1
        val tasks = todo.state().tasks(list).associateBy { it.id }
        tasks.getValue(legacy).doneAt shouldBe Instant.fromEpochMilliseconds(flagged)
        tasks.getValue(open).done shouldBe false
        tasks.getValue(current).doneAt shouldBe Instant.fromEpochMilliseconds(500)
        val flag = todo.replica.cells(legacy).single { it.key.fieldId == TodoFields.DONE }
        ValueCodec.decode(flag.value) shouldBe null

        todo.tasks.setDone(legacy, false)
        todo.tasks.migrateDone() shouldBe 0
        todo.state().tasks(list).single { it.id == legacy }.done shouldBe false
    }

    "a deleted task is hidden" {
        val todo = Todo()
        val list = todo.lists.create("L")
        val id = todo.tasks.create(list, "t")
        todo.tasks.delete(id)
        todo.state().tasks(list).shouldBeEmpty()
    }

    "a task moves to any index within its list" {
        val todo = Todo()
        val list = todo.lists.create("L")
        val (c, b, a) = listOf("c", "b", "a").map { todo.tasks.create(list, it) }
        todo.state().tasks(list).map { it.id } shouldContainExactly listOf(a, b, c)
        todo.tasks.move(a, 2)
        todo.state().tasks(list).map { it.id } shouldContainExactly listOf(b, c, a)
        todo.tasks.move(a, 0)
        todo.state().tasks(list).map { it.id } shouldContainExactly listOf(a, b, c)
    }

    "a task moves among the tasks with its done state, as shown" {
        val todo = Todo()
        val list = todo.lists.create("L")
        val (b, done, a) = listOf("b", "done", "a").map { todo.tasks.create(list, it) }
        todo.tasks.setDone(done, true)
        todo.state().tasks(list).map { it.id } shouldContainExactly listOf(a, b, done)
        todo.tasks.move(a, 1)
        todo.state().tasks(list).map { it.id } shouldContainExactly listOf(b, a, done)
        todo.tasks.move(a, 0)
        todo.state().tasks(list).map { it.id } shouldContainExactly listOf(a, b, done)
    }

    "edits refuse an ID that isn't a record of their kind" {
        val todo = Todo()
        val list = todo.lists.create("L")
        val task = todo.tasks.create(list, "t")
        for (wrong in listOf(list, Uuid.random())) {
            shouldThrow<IllegalArgumentException> { todo.tasks.setTitle(wrong, "x") }
            shouldThrow<IllegalArgumentException> { todo.tasks.setDue(wrong, null) }
            shouldThrow<IllegalArgumentException> { todo.tasks.delete(wrong) }
            shouldThrow<IllegalArgumentException> { todo.tasks.move(wrong, 0) }
        }
        for (wrong in listOf(task, Uuid.random())) {
            shouldThrow<IllegalArgumentException> { todo.lists.rename(wrong, "x") }
            shouldThrow<IllegalArgumentException> { todo.lists.delete(wrong) }
            shouldThrow<IllegalArgumentException> { todo.lists.move(wrong, 0) }
        }
    }

    "a hidden task can still be edited" {
        val todo = Todo()
        val list = todo.lists.create("L")
        val task = todo.tasks.create(list, "t")
        todo.lists.delete(list)
        todo.tasks.setDone(task, true)
        todo.replica.cells(task).any { it.key.fieldId == TodoFields.DONE_AT } shouldBe true
    }

    "new IDs come from the injected source" {
        val todo = Todo()
        val ids = generateSequence(1L) { it + 1 }.map { Uuid.fromLongs(7, it) }.iterator()
        val lists = ListCommands(todo.replica, Random(1), ids::next)
        val tasks = TaskCommands(todo.replica, Random(2), ids::next)
        val list = lists.create("L")
        list shouldBe Uuid.fromLongs(7, 1)
        tasks.create(list, "t") shouldBe Uuid.fromLongs(7, 2)
    }
})
