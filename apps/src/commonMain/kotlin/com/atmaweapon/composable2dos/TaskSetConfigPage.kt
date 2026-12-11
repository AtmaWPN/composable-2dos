package com.atmaweapon.composable2dos

import com.atmaweapon.composable2dos.sdk.currentSession
import com.atmaweapon.composable2dos.sdk.currentSessionNotNull
import com.lightningkite.kiteui.Routable
import com.lightningkite.kiteui.models.Color
import com.lightningkite.kiteui.models.Icon
import com.lightningkite.kiteui.models.KeyboardHints
import com.lightningkite.kiteui.models.rem
import com.lightningkite.kiteui.navigation.Page
import com.lightningkite.kiteui.navigation.pageNavigator
import com.lightningkite.kiteui.reactive.Action
import com.lightningkite.kiteui.views.*
import com.lightningkite.kiteui.views.direct.*
import com.lightningkite.kiteui.views.l2.dialog
import com.lightningkite.kiteui.views.l2.icon
import com.lightningkite.reactive.context.*
import com.lightningkite.reactive.core.*
import com.lightningkite.reactive.extensions.*
import com.lightningkite.services.database.*
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.uuid.Uuid

@Routable("/task-set/{id}/config")
class TaskSetConfigPage(val id: Uuid) : Page {
    val taskSet = remember {
        currentSessionNotNull().taskSets[id]()
            ?: throw Exception()
    }

    override val title: Reactive<String> get() = Constant("Task Set Settings")

    override fun ElementWriter.CanAddTheme.render() {
        reactive {
            if (currentSession() == null)
                pageNavigator.reset(LandingPage())
        }

        // Create a backing signal that saves to server when modified
        val configBacking = mutableRemember { taskSet().config }
            .withWrite { newConfig ->
                currentSessionNotNull().taskSets[id].modify(modification { it.config assign newConfig })
            }

        // Draft for the entire TaskSetConfig. The draft is the single source of truth for the
        // form: its buffer follows the published (server-backed) value until the user edits,
        // so we deliberately do NOT force-sync it from taskSet() here — doing so would wipe
        // in-progress edits whenever a server update arrives (see the Draft docs).
        val configDraft = Draft(configBacking)

        col {
            // TaskSetConfig Settings Section using Draft
            h6("Configuration")

            card.col {
                text("Color")

                val defaultColor = OkhsvColor(0.6f, 0.8f, 0.85f).toRGB()
                val savedColor = remember {
                    taskSet().color?.let { Color.fromHexString(it) } ?: defaultColor
                }.withWrite { newColor ->
                    currentSessionNotNull().taskSets[id].modify(modification { it.color assign newColor.toAlphalessWeb() })
                }
                val colorDraft = Draft(savedColor)

                okhsvColorPicker(colorDraft)

                important.button {
                    centered.text("Save color")
                    onClick { colorDraft.publish() }
                }

                danger.button {
                    centered.text("Remove color")
                    ::enabled { taskSet().color != null }
                    onClick {
                        launch {
                            currentSessionNotNull().taskSets[id].modify(
                                modification { it.color assign null }
                            )
                        }
                    }
                }
            }

            sizeConstraints(minHeight = 8.rem).fieldTheme.textArea {
                content bind remember { configDraft().description ?: "" }
                    .withWrite { newDesc ->
                        val currentConfig = configDraft.awaitOnce()
                        configDraft.valueSet(currentConfig.copy(description = newDesc.takeIf { it.isNotBlank() }))
                    }
                hint = "Description (optional)"
                keyboardHints = KeyboardHints.paragraph
            }

            space()

            // Completed Task Lifetime (Duration) - Custom field with preset options
            text("Keep completed tasks for:")
            row {
                val durationOptions = listOf(
                    1.hours to "1 hour",
                    1.days to "1 day",
                    7.days to "7 days",
                    30.days to "30 days",
                    90.days to "90 days",
                    365.days to "1 year"
                )

                expanding.fieldTheme.select {
                    bind(
                        edits = remember { configDraft().completedTaskLifetime }
                            .withWrite { newLifetime ->
                                val currentConfig = configDraft.awaitOnce()
                                configDraft.valueSet(currentConfig.copy(completedTaskLifetime = newLifetime))
                            },
                        data = Constant(durationOptions.map { it.first }),
                        render = { value ->
                            durationOptions.find { it.first == value }?.second ?: value.toString()
                        }
                    )
                }
            }

            space()

            // Feature Flags (Set<TaskSetFeatures>)
            text("Features:")
            col {
                // Lens for feature flags
                val featuresLens: MutableReactive<Set<TaskSetFeatures>> = remember { configDraft().featureFlags }
                    .withWrite { newFlags ->
                        val currentConfig = configDraft.awaitOnce()
                        configDraft.valueSet(currentConfig.copy(featureFlags = newFlags))
                    }

                row {
                    checkbox {
                        checked bind featuresLens.contains(TaskSetFeatures.UNIQUE_TASK_TITLES)
                    }
                    space()
                    text("Require unique task titles")
                }

                row {
                    checkbox {
                        checked bind featuresLens.contains(TaskSetFeatures.ADD_FROM_TEMPLATES)
                    }
                    space()
                    text("Allow adding from templates")
                }

                row {
                    checkbox {
                        checked bind featuresLens.contains(TaskSetFeatures.HIDE_PREVIEW)
                    }
                    space()
                    text("Hide task preview on dashboard")
                }

                row {
                    checkbox {
                        checked bind featuresLens.contains(TaskSetFeatures.SHOW_RESET)
                    }
                    space()
                    text("Reset all tasks button")
                }
            }

            expanding.space()

            // Save Config Button - publishes the draft
            important.button {
                centered.text("Save Configuration")
                onClick {
                    launch {
                        configDraft.publish()
                    }
                }
            }
        }
    }
}
