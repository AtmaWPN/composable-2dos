package com.atmaweapon.composable2dos

import com.lightningkite.services.data.EmailAddress
import com.lightningkite.services.data.*
import com.lightningkite.services.database.HasId
import kotlinx.datetime.*
import kotlinx.serialization.Serializable
import kotlin.time.Clock
import kotlin.time.Clock.System.now
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.uuid.Uuid


@Serializable
enum class AppPlatform {
    iOS,
    Android,
    Web,
    Desktop,
    ;

    companion object
}

@GenerateDataClassPaths
@Serializable
data class AppRelease(
    override val _id: Uuid = Uuid.random(),
    val version: String,
    val platform: AppPlatform,
    val releaseDate: LocalDate = Clock.System.todayIn(TimeZone.currentSystemDefault()),
    val requiredUpdate: Boolean,
) : HasId<Uuid>

@Serializable
@GenerateDataClassPaths
data class FcmToken(
    @MaxLength(160, 142) override val _id: String,
    @Index @References(User::class) val user: Uuid,
    val active: Boolean = true,
    val created: Instant = Clock.System.now(),
    val lastRegisteredAt: Instant = created,
    val userAgent: String? = null,
) : HasId<String>

@Serializable
@GenerateDataClassPaths
data class User(
    override val _id: Uuid = Uuid.random(),
    val email: EmailAddress,
    val name: String = "No Name Specified",
    val role: UserRole = UserRole.User,
) : HasId<Uuid>

@Serializable
enum class UserRole {
    NoOne,
    User,
    Admin,
    Developer,
    Root
}

@Serializable
@GenerateDataClassPaths
data class TaskSet(
    override val _id: Uuid = Uuid.random(),
    @References(User::class) val user: Uuid,
    val title: String,
    val createdAt: Instant = now(),
    val config: TaskSetConfig = TaskSetConfig(),
    val color: String? = null,
    val description: String? = null,
) : HasId<Uuid>

@Serializable
enum class TaskSetFeatures {
    UNIQUE_TASK_TITLES,
    ADD_FROM_TEMPLATES,
    HIDE_PREVIEW,
    SHOW_RESET, // display "reset tasks" button on task set for marking all tasks incomplete
}

@Serializable
@GenerateDataClassPaths
data class TaskSetConfig(
    val featureFlags: Set<TaskSetFeatures> = emptySet(),

    val completedTaskLifetime: Duration? = 7.days, // null => unlimited lifetime
    val color: String? = null,
    val description: String? = null,
    @MultipleReferences(TaskSet::class) val templateSets: Set<Uuid>? = null,
)

@Serializable
@GenerateDataClassPaths
data class Task(
    override val _id: Uuid = Uuid.random(),
    @References(User::class) val user: Uuid,
    @References(TaskSet::class) val taskSet: Uuid,
    val title: String,
    val createdAt: Instant = now(),
    val completedAt: Instant? = null,

    // Optional Features
    val recurredCount: Int? = null,
) : HasId<Uuid>
