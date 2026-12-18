package com.diegouc3m.whatsappblock

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class BlockedContactsRepositoryScheduleCopyTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val repository = BlockedContactsRepository
    private val name = "Prueba"
    private val early = TimeSlot(6, 30, 7, 0)
    private val shared = TimeSlot(9, 30, 10, 0)
    private val sameStart = TimeSlot(9, 30, 10, 30)
    private val overnight = TimeSlot(23, 0, 2, 0)
    private val source = ScheduleGroup(setOf(0, 2), listOf(overnight, shared, early, early, sameStart))
    private val target = ScheduleGroup(setOf(5), listOf(shared, overnight))
    private val empty = ScheduleGroup(setOf(6), emptyList())
    private val groups = listOf(source, target, empty)

    @Before
    fun setUp() {
        repository.clearAll(context)
        repository.addContact(context, name)
        repository.setContactScheduleGroups(context, name, groups)
    }

    @Test
    fun copyMergesUniqueSlotsByStartTimeAndPreservesDaysAndSource() {
        repository.copyContactScheduleGroupSlots(context, name, sourceIndex = 0, targetIndex = 1)

        assertEquals(
            listOf(source, target.copy(slots = listOf(early, shared, sameStart, overnight)), empty),
            repository.getContactScheduleGroups(context, name)
        )
    }

    @Test
    fun invalidOrIdenticalGroupIndicesDoNotChangeGroups() {
        for ((sourceIndex, targetIndex) in listOf(-1 to 1, 0 to groups.size, 0 to 0)) {
            repository.copyContactScheduleGroupSlots(context, name, sourceIndex, targetIndex)
            assertEquals(groups, repository.getContactScheduleGroups(context, name))
        }
    }

    @Test
    fun emptySourceDoesNotChangeGroups() {
        repository.copyContactScheduleGroupSlots(context, name, sourceIndex = 2, targetIndex = 1)

        assertEquals(groups, repository.getContactScheduleGroups(context, name))
    }

    @Test
    fun copyToAnotherChatNormalizesSlotsAndOnlyChangesDestinationGroups() {
        val destination = "Destino"
        repository.addContact(context, destination)
        repository.setContactBlockingEnabled(context, destination, false)
        repository.setContactBlockMode(context, destination, BlockMode.QUOTA)
        repository.setContactQuotaMinutes(context, destination, 17)
        repository.addContactQuotaUsage(context, destination, 3_000L)
        repository.pauseContactFor(context, destination, 60_000L)
        val pausedUntil = repository.getContactPausedUntil(context, destination)

        assertTrue(repository.copyContactSchedule(context, name, destination))

        assertEquals(
            listOf(source.copy(slots = listOf(early, shared, sameStart, overnight)), target, empty),
            repository.getContactScheduleGroups(context, destination)
        )
        assertEquals(groups, repository.getContactScheduleGroups(context, name))
        assertFalse(repository.isContactBlockingEnabled(context, destination))
        assertFalse(repository.isContactScheduleEnabled(context, destination))
        assertEquals(pausedUntil, repository.getContactPausedUntil(context, destination))
        assertEquals(BlockMode.QUOTA, repository.getContactBlockMode(context, destination))
        assertEquals(17, repository.getContactQuotaMinutes(context, destination))
        assertEquals(3_000L, repository.getContactDailyUsedMs(context, destination))
    }

    @Test
    fun invalidOrUnconfiguredSourceAndMissingDestinationDoNotChangeSavedGroups() {
        val destination = "Destino"
        val draft = "Borrador"
        repository.addContact(context, destination)
        repository.addContact(context, draft)
        repository.setContactScheduleGroups(context, destination, listOf(target))

        assertFalse(repository.copyContactSchedule(context, name, name))
        assertFalse(repository.copyContactSchedule(context, "No existe", name))
        assertFalse(repository.copyContactSchedule(context, name, "No existe"))
        assertFalse(repository.copyContactSchedule(context, draft, destination))
        repository.setContactScheduleGroups(context, draft, listOf(ScheduleGroup(emptySet(), listOf(early))))
        assertFalse(repository.copyContactSchedule(context, draft, destination))
        assertEquals(listOf(name), repository.getScheduleCopySources(context, destination))
        assertEquals(listOf(target), repository.getContactScheduleGroups(context, destination))
        assertEquals(groups, repository.getContactScheduleGroups(context, name))
        assertTrue(repository.getContactScheduleGroups(context, "No existe").isEmpty())
    }
}
