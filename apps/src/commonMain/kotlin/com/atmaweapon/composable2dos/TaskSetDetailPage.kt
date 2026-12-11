package com.atmaweapon.composable2dos

import com.atmaweapon.composable2dos.sdk.currentSession
import com.atmaweapon.composable2dos.sdk.currentSessionNotNull
import com.lightningkite.kiteui.Routable
import com.lightningkite.kiteui.models.Edges
import com.lightningkite.kiteui.models.Icon
import com.lightningkite.kiteui.models.rem
import com.lightningkite.kiteui.navigation.Page
import com.lightningkite.kiteui.navigation.pageNavigator
import com.lightningkite.kiteui.reactive.Action
import com.lightningkite.kiteui.views.*
import com.lightningkite.kiteui.views.direct.*
import com.lightningkite.kiteui.views.l2.RecyclerViewPlacerVerticalGrid
import com.lightningkite.kiteui.views.l2.children
import com.lightningkite.kiteui.views.l2.dialog
import com.lightningkite.kiteui.views.l2.icon
import com.lightningkite.reactive.context.invoke
import com.lightningkite.reactive.context.reactive
import com.lightningkite.reactive.core.Reactive
import com.lightningkite.reactive.core.mutableRemember
import com.lightningkite.reactive.core.remember
import com.lightningkite.reactive.extensions.withWrite
import com.lightningkite.serialization.lensPath
import com.lightningkite.services.database.*
import com.lightningkite.services.database.optics.notNull
import kotlinx.coroutines.launch
import kotlin.time.Clock.System.now
import kotlin.time.Duration.Companion.days
import kotlin.uuid.Uuid


@Routable("/task-set/{id}")
class TaskSetDetailPage(val id: Uuid) : Page {
    val taskSet = remember {
        currentSessionNotNull().taskSets[id]()
            ?: throw Exception()
    }

    override val title: Reactive<String> get() = taskSet.lensPath { it.title }

    val sevenDaysAgo = now() - 7.days
    val tasks = remember {
        currentSessionNotNull().tasks.query(Query(
            condition {
                (it.taskSet eq id) and (it.completedAt eq null)
            },
            orderBy = sort {
                it.createdAt.descending()
            },
        ))() + currentSessionNotNull().tasks.query(Query(
            condition {
                (it.taskSet eq id) and (it.completedAt neq null) and (it.completedAt.notNull gte sevenDaysAgo)
            },
            orderBy = sort {
                it.completedAt.notNull.descending()
            },
        ))()
    }

    override fun ElementWriter.CanAddTheme.render() {

        reactive {
            if (currentSession() == null)
                pageNavigator.reset(LandingPage())
        }

        col {
            val description = remember {
                taskSet().description?.takeIf { it.isNotBlank() }
                    ?: taskSet().config.description?.takeIf { it.isNotBlank() }
            }
            shownWhen { description() != null }.col {
                sizeConstraints(maxHeight = 8.rem).scrolling.col {
                    text {
                        paddingByEdge = Edges(0.5.rem, 0.5.rem)
                        ::content { description() ?: "" }
                    }
                }
            }

            expanding.recyclerView {
                paddingByEdge = Edges(0.5.rem, 0.rem)
                placer = RecyclerViewPlacerVerticalGrid(1)

                children(
                    items = tasks,
                    id = { it._id },
                    render = { task ->
                        row {
                            val completed = mutableRemember {
                                task().completedAt != null
                            }

                            centeredVertically.checkbox {
                                // Write through to the server only when the user toggles the box
                                // (and only if the underlying value actually changed), instead of
                                // watching for changes with a reactiveSuspending block.
                                checked bind completed.withWrite { newValue ->
                                    if ((task().completedAt != null) != newValue) {
                                        currentSessionNotNull().tasks[task()._id].modify(
                                            if (newValue) modification { it.completedAt assign now() }
                                            else modification { it.completedAt assign null }
                                        )
                                    }
                                }
                            }
                            expanding.row {
                                centeredVertically.shownWhen { completed() }.strikethrough.text {
                                    ::content { task().title }
                                }
                                centeredVertically.shownWhen { !completed() }.text {
                                    ::content { task().title }
                                }
                                expanding.space()
                            }
                            centeredVertically.sizeConstraints(aspectRatio = 1.0).danger.button {
                                centered.icon(Icon.delete, "Delete task")
                                onClick {
                                    confirmDanger("Confirm Deletion?", "", "Delete") {
                                        currentSessionNotNull().tasks[task()._id].delete()
                                    }
                                }
                            }
                        }
                    }
                )
            }

            shownWhen {
                taskSet().config.featureFlags.contains(TaskSetFeatures.SHOW_RESET)
            }.danger.button {
                centered.text("Reset All Tasks")
                onClick {
                    launch {
                        val session = currentSessionNotNull()
                        val completedCondition = condition<Task> {
                            (it.taskSet eq id) and (it.user eq session.userId) and (it.completedAt neq null)
                        }
                        val completedCount = session.api.task.count(completedCondition)
                        if (completedCount == 0) return@launch

                        suspend fun resetAllTasks() {
                            session.tasks.bulkModify(
                                MassModification(
                                    condition = completedCondition,
                                    modification = modification { it.completedAt assign null }
                                )
                            )
                        }

                        if (completedCount > 10) {
                            confirmDanger(
                                "Reset all tasks?",
                                "This will mark $completedCount completed tasks as incomplete.",
                                "Reset"
                            ) {
                                resetAllTasks()
                            }
                        } else {
                            resetAllTasks()
                        }
                    }
                }
            }

            important.button {
                centered.text("Create New Task")
                ::action {
                    Action("Create New Task") {
                        dialog { close ->
                            val taskName = mutableRemember { "" }
                            val saveAction = Action("Save") {
                                val session = currentSessionNotNull()
                                val title = taskName()
                                val existing = if (taskSet().config.featureFlags.contains(TaskSetFeatures.UNIQUE_TASK_TITLES)) {
                                    session.tasks.query(
                                        Query(
                                            condition = condition {
                                                (it.taskSet eq id) and
                                                    (it.user eq session.userId) and
                                                    (it.title eq title)
                                            },
                                            orderBy = sort { it.createdAt.descending() },
                                            limit = 1,
                                        )
                                    )().firstOrNull()
                                } else null

                                if (existing != null) {
                                    session.tasks[existing._id].modify(
                                        modification {
                                            it.completedAt assign null
                                            it.recurredCount assign ((existing.recurredCount ?: 0) + 1)
                                        }
                                    )
                                } else {
                                    session.tasks.add(
                                        Task(
                                            title = title,
                                            user = session.userId,
                                            taskSet = id,
                                            createdAt = now()
                                        )
                                    )
                                }
                                close()
                            }
                            col { sizeConstraints(minWidth = 20.rem).col {
                                textInput {
                                    content bind taskName
                                    hint = "Task title"
                                    requestFocus()
                                    action = saveAction
                                }
                                row {
                                    button {
                                        centered.text("Cancel")
                                        ::action { Action("Cancel") { close() } }
                                    }
                                    important.button {
                                        centered.text("Save")
                                        action = saveAction
                                    }
                                }
                            }
                            }
                        }
                    }
                }
            }
        }
    }
}
