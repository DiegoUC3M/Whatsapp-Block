package com.diegouc3m.whatsappblock

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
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
}
