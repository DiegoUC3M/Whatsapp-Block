package com.diegouc3m.whatsappblock

import android.content.Context
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.chip.Chip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class MainActivityScheduleDayShortcutsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val repository = BlockedContactsRepository
    private val name = "Prueba"
    private val firstGroup = ScheduleGroup(setOf(0, 5), listOf(TimeSlot(9, 0, 17, 0)))
    private val secondGroup = ScheduleGroup(setOf(2), listOf(TimeSlot(18, 0, 20, 0)))

    @Before
    fun setUp() {
        repository.clearAll(context)
        repository.addContact(context, name)
        repository.setContactScheduleEnabled(context, name, true)
        repository.setContactScheduleGroups(context, name, listOf(firstGroup, secondGroup))
    }

    @Test
    fun weekdayShortcutAddsOnlyUnassignedWeekdaysAndKeepsExistingDaysAndSlots() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val list = openSchedule(controller.get())
            val firstRow = groupRow(list, 0)
            firstRow.findViewById<Chip>(R.id.chipAddWeekdays).performClick()

            assertEquals(
                listOf(firstGroup.copy(days = setOf(0, 1, 3, 4, 5)), secondGroup),
                repository.getContactScheduleGroups(context, name)
            )
            relayoutGroups(list)
            val updatedRow = groupRow(list, 0)
            assertTrue(updatedRow.findViewById<Chip>(R.id.chipDay1).isChecked)
            assertFalse(updatedRow.findViewById<Chip>(R.id.chipDay2).isEnabled)
            assertFalse(updatedRow.findViewById<Chip>(R.id.chipAddWeekdays).isEnabled)
            assertFalse(groupRow(list, 1).findViewById<Chip>(R.id.chipAddWeekdays).isEnabled)
        }
    }

    @Test
    fun weekendShortcutInSecondGroupKeepsSaturdayAssignedToFirstGroup() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val list = openSchedule(controller.get())
            groupRow(list, 1).findViewById<Chip>(R.id.chipAddWeekend).performClick()

            assertEquals(
                listOf(firstGroup, secondGroup.copy(days = setOf(2, 6))),
                repository.getContactScheduleGroups(context, name)
            )
            relayoutGroups(list)
            val updatedRow = groupRow(list, 1)
            assertTrue(updatedRow.findViewById<Chip>(R.id.chipDay6).isChecked)
            assertFalse(updatedRow.findViewById<Chip>(R.id.chipAddWeekend).isEnabled)
        }
    }

    private fun openSchedule(activity: MainActivity): RecyclerView {
        val list = activity.findViewById<RecyclerView>(R.id.rvContacts)
        layoutContacts(list)
        list.findViewById<View>(R.id.btnExpandSchedule).performClick()
        layoutContacts(list)
        return list
    }

    private fun groupRow(list: RecyclerView, index: Int): View =
        list.findViewById<RecyclerView>(R.id.rvContactGroups)
            .findViewHolderForAdapterPosition(index)!!.itemView

    private fun relayoutGroups(list: RecyclerView) {
        val groups = list.findViewById<RecyclerView>(R.id.rvContactGroups)
        groups.forceLayout()
        groups.measure(
            View.MeasureSpec.makeMeasureSpec(groups.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(groups.height, View.MeasureSpec.EXACTLY)
        )
        groups.layout(groups.left, groups.top, groups.right, groups.bottom)
    }

    private fun layoutContacts(list: RecyclerView) {
        val width = View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY)
        val height = View.MeasureSpec.makeMeasureSpec(2_000, View.MeasureSpec.EXACTLY)
        list.measure(width, height)
        list.layout(0, 0, 480, 2_000)
    }
}
