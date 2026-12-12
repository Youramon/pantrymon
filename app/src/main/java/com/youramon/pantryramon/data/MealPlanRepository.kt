package com.youramon.pantryramon.data

import androidx.room.withTransaction
import com.youramon.pantryramon.data.db.MealPlanDao
import com.youramon.pantryramon.data.db.MealPlanSlotEntity
import com.youramon.pantryramon.data.db.PantryDatabase
import com.youramon.pantryramon.model.MealPlanSlot
import com.youramon.pantryramon.model.MealSlotMode
import com.youramon.pantryramon.model.WeeklyPlanTemplate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.LocalDate
import java.time.format.DateTimeFormatter

interface MealPlanDataSource {
    fun observeRange(startDateIso: String, endDateIso: String): Flow<List<MealPlanSlot>>
    suspend fun getRange(startDateIso: String, endDateIso: String): List<MealPlanSlot>
    suspend fun getAll(): List<MealPlanSlot>
    suspend fun getById(id: String): MealPlanSlot?
    suspend fun upsert(slot: MealPlanSlot)
    suspend fun upsertAll(slots: List<MealPlanSlot>)
    suspend fun deleteById(id: String)
    suspend fun deleteRange(startDateIso: String, endDateIso: String)
    suspend fun replaceAll(slots: List<MealPlanSlot>)
}

class RoomMealPlanDataSource(
    private val db: PantryDatabase,
    private val dao: MealPlanDao = db.mealPlanDao()
) : MealPlanDataSource {
    private val mutex = Mutex()

    override fun observeRange(startDateIso: String, endDateIso: String): Flow<List<MealPlanSlot>> =
        dao.observeRange(startDateIso, endDateIso).map { list ->
            list.map { it.toModel() }.sortedWith(compareBy<MealPlanSlot> { it.dateIso }.thenBy { it.slotType.sortOrder })
        }

    override suspend fun getRange(startDateIso: String, endDateIso: String): List<MealPlanSlot> =
        dao.getRange(startDateIso, endDateIso)
            .map { it.toModel() }
            .sortedWith(compareBy<MealPlanSlot> { it.dateIso }.thenBy { it.slotType.sortOrder })

    override suspend fun getAll(): List<MealPlanSlot> =
        dao.getAll().map { it.toModel() }

    override suspend fun getById(id: String): MealPlanSlot? =
        dao.getById(id)?.toModel()

    override suspend fun upsert(slot: MealPlanSlot) {
        mutex.withLock {
            dao.upsert(MealPlanSlotEntity.fromModel(slot))
        }
    }

    override suspend fun upsertAll(slots: List<MealPlanSlot>) {
        if (slots.isEmpty()) return
        mutex.withLock {
            dao.upsertAll(slots.map(MealPlanSlotEntity::fromModel))
        }
    }

    override suspend fun deleteById(id: String) {
        mutex.withLock {
            dao.deleteById(id)
        }
    }

    override suspend fun deleteRange(startDateIso: String, endDateIso: String) {
        mutex.withLock {
            dao.deleteRange(startDateIso, endDateIso)
        }
    }

    override suspend fun replaceAll(slots: List<MealPlanSlot>) {
        mutex.withLock {
            db.withTransaction {
                dao.clearAll()
                if (slots.isNotEmpty()) {
                    dao.upsertAll(slots.map(MealPlanSlotEntity::fromModel))
                }
            }
        }
    }
}

class MealPlanRepository(
    private val source: MealPlanDataSource,
    private val clock: Clock = Clock.systemDefaultZone()
) {
    fun observeWeek(weekStart: LocalDate): Flow<List<MealPlanSlot>> {
        val (startIso, endIso) = weekBounds(weekStart)
        return source.observeRange(startIso, endIso)
    }

    suspend fun getWeek(weekStart: LocalDate): List<MealPlanSlot> {
        val (startIso, endIso) = weekBounds(weekStart)
        return source.getRange(startIso, endIso)
    }

    suspend fun getById(id: String): MealPlanSlot? = source.getById(id)

    suspend fun snapshot(): List<MealPlanSlot> = source.getAll()

    suspend fun upsertSlot(slot: MealPlanSlot) {
        source.upsert(slot.copy(updatedAtEpochMs = clock.instant().toEpochMilli()))
    }

    suspend fun upsertSlots(slots: List<MealPlanSlot>) {
        val now = clock.instant().toEpochMilli()
        source.upsertAll(slots.map { it.copy(updatedAtEpochMs = now) })
    }

    suspend fun deleteSlot(id: String) {
        source.deleteById(id)
    }

    suspend fun clearWeek(weekStart: LocalDate) {
        val (startIso, endIso) = weekBounds(weekStart)
        source.deleteRange(startIso, endIso)
    }

    suspend fun applyTemplate(
        weekStart: LocalDate,
        template: WeeklyPlanTemplate,
        overwriteExisting: Boolean = false
    ): List<MealPlanSlot> {
        val existingById = if (overwriteExisting) {
            clearWeek(weekStart)
            emptyMap()
        } else {
            getWeek(weekStart).associateBy { it.id }
        }

        val now = clock.instant().toEpochMilli()
        val toInsert = mutableListOf<MealPlanSlot>()
        for (offset in 0L..6L) {
            val day = weekStart.plusDays(offset)
            val dateIso = day.format(DateTimeFormatter.ISO_LOCAL_DATE)
            val configured = template.slotsFor(day.dayOfWeek.value)
            for (slotType in configured) {
                val id = MealPlanSlot.slotId(dateIso, slotType)
                if (!existingById.containsKey(id)) {
                    toInsert += MealPlanSlot(
                        id = id,
                        dateIso = dateIso,
                        slotType = slotType,
                        mode = MealSlotMode.AI_GENERATE,
                        servings = 1.0,
                        updatedAtEpochMs = now
                    )
                }
            }
        }
        if (toInsert.isNotEmpty()) {
            source.upsertAll(toInsert)
        }
        return getWeek(weekStart)
    }

    suspend fun restoreAll(slots: List<MealPlanSlot>) {
        source.replaceAll(slots)
    }

    private fun weekBounds(weekStart: LocalDate): Pair<String, String> =
        weekStart.format(DateTimeFormatter.ISO_LOCAL_DATE) to
            weekStart.plusDays(6).format(DateTimeFormatter.ISO_LOCAL_DATE)
}
