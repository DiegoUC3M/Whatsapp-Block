package com.diegouc3m.whatsappblock

import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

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

    @Test
    fun confirmingMoveTransfersOnlyTheSelectedDayAndPreservesBothGroupsSlots() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val list = openSchedule(controller.get())
            val confirmation = selectDayToMove(list, groupIndex = 1, choice = 1)

            assertEquals(listOf(firstGroup, secondGroup), repository.getContactScheduleGroups(context, name))
            confirmation.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()

            assertEquals(
                listOf(firstGroup.copy(days = setOf(0)), secondGroup.copy(days = setOf(2, 5))),
                repository.getContactScheduleGroups(context, name)
            )
            relayoutGroups(list)
            assertFalse(groupRow(list, 0).findViewById<Chip>(R.id.chipDay5).isChecked)
            assertTrue(groupRow(list, 1).findViewById<Chip>(R.id.chipDay5).isChecked)
        }
    }

    @Test
    fun cancelingMoveToAllDayGroupLeavesTheScheduleUnchanged() {
        val allDayGroup = secondGroup.copy(slots = emptyList())
        repository.setContactScheduleGroups(context, name, listOf(firstGroup, allDayGroup))
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val list = openSchedule(controller.get())
            val confirmation = selectDayToMove(list, groupIndex = 1, choice = 0)
            val message = confirmation.findViewById<TextView>(android.R.id.message)
            assertEquals(context.getString(R.string.move_schedule_day_all_day_message, "lunes"), message?.text)

            confirmation.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()

            assertFalse(confirmation.isShowing)
            assertEquals(listOf(firstGroup, allDayGroup), repository.getContactScheduleGroups(context, name))
        }
    }

    @Test
    fun moveActionOnlyAppearsWhenAnotherGroupHasAssignedDays() {
        repository.setContactScheduleGroups(context, name, listOf(firstGroup, secondGroup.copy(days = emptySet())))
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val list = openSchedule(controller.get())
            assertEquals(View.GONE, groupRow(list, 0).findViewById<Chip>(R.id.chipMoveDay).visibility)
            assertEquals(View.VISIBLE, groupRow(list, 1).findViewById<Chip>(R.id.chipMoveDay).visibility)
        }
    }

    @Test
    fun copyActionOnlyAppearsWhenAnotherGroupHasSlots() {
        repository.setContactScheduleGroups(context, name, listOf(firstGroup, secondGroup.copy(slots = emptyList())))
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val list = openSchedule(controller.get())
            assertEquals(View.GONE, groupRow(list, 0).findViewById<View>(R.id.btnCopyGroupSlots).visibility)
            assertEquals(View.VISIBLE, groupRow(list, 1).findViewById<View>(R.id.btnCopyGroupSlots).visibility)
        }
    }

    @Test
    fun choosingCopySourceMergesOnlyItsSlotsAndRefreshesTarget() {
        val target = secondGroup.copy(slots = emptyList())
        val otherSource = ScheduleGroup(emptySet(), listOf(TimeSlot(14, 0, 16, 0), TimeSlot(7, 0, 9, 0)))
        repository.setContactScheduleGroups(context, name, listOf(firstGroup, target, otherSource))
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val list = openSchedule(controller.get())
            assertEquals(View.VISIBLE, groupRow(list, 1).findViewById<View>(R.id.tvGroupAllDay).visibility)

            val dialog = openCopySlotsPicker(list, groupIndex = 1)
            val choices = dialog.listView
            assertEquals(
                listOf("lunes, sábado\n09:00 – 17:00", "Sin días asignados\n07:00 – 09:00, 14:00 – 16:00"),
                (0 until choices.count).map { choices.adapter.getItem(it) }
            )
            choices.performItemClick(null, 1, choices.adapter.getItemId(1))
            shadowOf(Looper.getMainLooper()).idle()

            assertFalse(dialog.isShowing)
            assertEquals(
                listOf(firstGroup, target.copy(slots = otherSource.slots.reversed()), otherSource),
                repository.getContactScheduleGroups(context, name)
            )
            relayoutGroups(list)
            assertEquals(View.GONE, groupRow(list, 1).findViewById<View>(R.id.tvGroupAllDay).visibility)
        }
    }

    @Test
    fun cancelingCopyLeavesGroupsUnchanged() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val list = openSchedule(controller.get())
            val dialog = openCopySlotsPicker(list, groupIndex = 1)
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()

            assertFalse(dialog.isShowing)
            assertEquals(listOf(firstGroup, secondGroup), repository.getContactScheduleGroups(context, name))
        }
    }

    private fun openCopySlotsPicker(list: RecyclerView, groupIndex: Int): AlertDialog {
        groupRow(list, groupIndex).findViewById<View>(R.id.btnCopyGroupSlots).performClick()
        return ShadowDialog.getLatestDialog() as AlertDialog
    }

    private fun selectDayToMove(list: RecyclerView, groupIndex: Int, choice: Int): AlertDialog {
        groupRow(list, groupIndex).findViewById<Chip>(R.id.chipMoveDay).performClick()
        val picker = ShadowDialog.getLatestDialog() as AlertDialog
        val days = picker.listView
        assertEquals(listOf("lunes", "sábado"), (0 until days.count).map { days.adapter.getItem(it) })
        days.performItemClick(null, choice, days.adapter.getItemId(choice))
        return ShadowDialog.getLatestDialog() as AlertDialog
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
