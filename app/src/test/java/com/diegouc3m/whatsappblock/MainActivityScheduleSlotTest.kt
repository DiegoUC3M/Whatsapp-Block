package com.diegouc3m.whatsappblock

import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.TimePicker
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
class MainActivityScheduleSlotTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val repository = BlockedContactsRepository
    private val name = "Prueba"
    private val originalSlot = TimeSlot(9, 15, 17, 30)
    private val originalGroup = ScheduleGroup(setOf(0), listOf(originalSlot))

    @Before
    fun setUp() {
        repository.clearAll(context)
        repository.addContact(context, name)
        repository.setContactScheduleEnabled(context, name, true)
        repository.setContactScheduleGroups(context, name, listOf(originalGroup))
    }

    @Test
    fun cancelDiscardsBothEndpointEdits() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val dialog = openEditor(controller.get())
            val start = dialog.findViewById<TimePicker>(R.id.slotStartTime)!!
            val end = dialog.findViewById<TimePicker>(R.id.slotEndTime)!!
            assertEquals(9, start.hour)
            assertEquals(15, start.minute)
            assertEquals(17, end.hour)
            assertEquals(30, end.minute)

            start.hour = 18
            end.hour = 22
            assertEquals(listOf(originalGroup), repository.getContactScheduleGroups(context, name))
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(dialog.isShowing)
            assertEquals(listOf(originalGroup), repository.getContactScheduleGroups(context, name))
        }
    }

    @Test
    fun savePersistsBothTimesOfAnOvernightIntervalTogether() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val dialog = openEditor(controller.get())
            dialog.findViewById<TimePicker>(R.id.slotStartTime)!!.apply {
                hour = 22
                minute = 45
            }
            dialog.findViewById<TimePicker>(R.id.slotEndTime)!!.apply {
                hour = 6
                minute = 10
            }
            assertEquals(listOf(originalGroup), repository.getContactScheduleGroups(context, name))

            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(dialog.isShowing)
            val expectedGroup = originalGroup.copy(slots = listOf(TimeSlot(22, 45, 6, 10)))
            assertEquals(listOf(expectedGroup), repository.getContactScheduleGroups(context, name))
        }
    }

    @Test
    fun cancelAddingSlotLeavesGroupWithoutSlots() {
        val allDayGroup = originalGroup.copy(slots = emptyList())
        repository.setContactScheduleGroups(context, name, listOf(allDayGroup))

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val dialog = openAddPicker(controller.get())
            dialog.findViewById<TimePicker>(R.id.slotStartTime)!!.hour = 9
            dialog.findViewById<TimePicker>(R.id.slotEndTime)!!.hour = 17
            assertEquals(listOf(allDayGroup), repository.getContactScheduleGroups(context, name))

            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(dialog.isShowing)
            assertEquals(listOf(allDayGroup), repository.getContactScheduleGroups(context, name))
        }
    }

    @Test
    fun saveAddingSlotAppendsOneOvernightInterval() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val dialog = openAddPicker(controller.get())
            dialog.findViewById<TimePicker>(R.id.slotStartTime)!!.apply {
                hour = 22
                minute = 45
            }
            dialog.findViewById<TimePicker>(R.id.slotEndTime)!!.apply {
                hour = 6
                minute = 10
            }
            assertEquals(listOf(originalGroup), repository.getContactScheduleGroups(context, name))

            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(dialog.isShowing)
            val expectedGroup = originalGroup.copy(slots = originalGroup.slots + TimeSlot(22, 45, 6, 10))
            assertEquals(listOf(expectedGroup), repository.getContactScheduleGroups(context, name))
        }
    }

    private fun openAddPicker(activity: MainActivity): AlertDialog {
        val list = layoutContacts(activity)
        list.findViewById<View>(R.id.btnExpandSchedule).performClick()
        layoutContacts(activity).findViewById<View>(R.id.btnAddGroupSlot).performClick()
        return ShadowDialog.getLatestDialog() as AlertDialog
    }

    private fun openEditor(activity: MainActivity): AlertDialog {
        val list = layoutContacts(activity)
        list.findViewById<View>(R.id.btnExpandSchedule).performClick()
        layoutContacts(activity).findViewById<View>(R.id.btnEditSlot).performClick()
        return ShadowDialog.getLatestDialog() as AlertDialog
    }

    private fun layoutContacts(activity: MainActivity): RecyclerView {
        val list = activity.findViewById<RecyclerView>(R.id.rvContacts)
        val width = View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY)
        val height = View.MeasureSpec.makeMeasureSpec(1_000, View.MeasureSpec.EXACTLY)
        list.measure(width, height)
        list.layout(0, 0, 480, 1_000)
        return list
    }
}
