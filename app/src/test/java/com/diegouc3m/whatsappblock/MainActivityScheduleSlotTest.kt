package com.diegouc3m.whatsappblock

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.NumberPicker
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.descendants
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.diegouc3m.whatsappblock.ui.ScheduleTimePicker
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
    fun showsFullDayDurationWhenAddingTheDefaultSlot() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val dialog = openAddPicker(controller.get())
            assertEquals("Duración del bloqueo: 24 h", durationText(dialog))
        }
    }

    @Test
    fun overlapAdvisoryUpdatesWhileEditingAndDoesNotPreventSaving() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val dialog = openAddPicker(controller.get())
            val advisory = dialog.findViewById<TextView>(R.id.tvSlotOverlap)!!
            val start = dialog.findViewById<ScheduleTimePicker>(R.id.slotStartTime)!!
            val hours = start.descendants.filterIsInstance<NumberPicker>().single { it.maxValue == 23 }
                .descendants.filterIsInstance<EditText>().single()

            assertEquals(View.VISIBLE, advisory.visibility)
            assertEquals(context.getString(R.string.slot_overlap_hint), advisory.text.toString())
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(hours.requestFocus())
            hours.setText("18")
            hours.clearFocus()
            assertEquals(View.GONE, advisory.visibility)
            assertTrue(hours.requestFocus())
            hours.setText("16")
            hours.clearFocus()
            assertEquals(View.VISIBLE, advisory.visibility)

            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(dialog.isShowing)
            val expectedGroup = originalGroup.copy(slots = originalGroup.slots + TimeSlot(16, 0, 23, 59))
            assertEquals(listOf(expectedGroup), repository.getContactScheduleGroups(context, name))
        }
    }

    @Test
    fun previewsInclusiveDurationWhenChangingAnEndpointToOvernight() {
        val sameMinute = TimeSlot(22, 45, 22, 45)
        val group = originalGroup.copy(slots = listOf(sameMinute))
        repository.setContactScheduleGroups(context, name, listOf(group))

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val dialog = openEditor(controller.get())
            assertEquals("Duración del bloqueo: 1 min", durationText(dialog))
            val end = dialog.findViewById<ScheduleTimePicker>(R.id.slotEndTime)!!
            shadowOf(Looper.getMainLooper()).idle()
            end.descendants.filterIsInstance<EditText>().first { it.text.toString() == "22" }.apply {
                assertTrue(requestFocus())
                setText("06")
                clearFocus()
            }

            assertEquals("Duración del bloqueo: 8 h 01 min", durationText(dialog))
            assertEquals(listOf(group), repository.getContactScheduleGroups(context, name))
        }
    }

    @Test
    fun cancelDiscardsBothEndpointEdits() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val dialog = openEditor(controller.get())
            assertOvernightHint(dialog)
            val start = dialog.findViewById<ScheduleTimePicker>(R.id.slotStartTime)!!
            val end = dialog.findViewById<ScheduleTimePicker>(R.id.slotEndTime)!!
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
            dialog.findViewById<ScheduleTimePicker>(R.id.slotStartTime)!!.apply {
                hour = 22
                minute = 45
            }
            dialog.findViewById<ScheduleTimePicker>(R.id.slotEndTime)!!.apply {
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
    fun displaysSlotsByStartTimeAndEditsTheSelectedSlotWithoutReorderingStorage() {
        val overnight = TimeSlot(22, 45, 6, 10)
        val laterMorning = TimeSlot(9, 45, 10, 30)
        val unsortedGroup = originalGroup.copy(slots = listOf(overnight, laterMorning, originalSlot))
        repository.setContactScheduleGroups(context, name, listOf(unsortedGroup))

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val slots = openSlots(controller.get())
            assertEquals(
                listOf(originalSlot, laterMorning, overnight).map {
                    context.getString(R.string.slot_time_range, it.startHour, it.startMinute, it.endHour, it.endMinute)
                },
                (0..2).map { slotRow(slots, it).findViewById<Button>(R.id.btnEditSlot).text.toString() }
            )
            assertEquals(listOf(unsortedGroup), repository.getContactScheduleGroups(context, name))

            slotRow(slots, 0).findViewById<View>(R.id.btnEditSlot).performClick()
            val dialog = ShadowDialog.getLatestDialog() as AlertDialog
            dialog.findViewById<ScheduleTimePicker>(R.id.slotStartTime)!!.apply {
                assertEquals(9, hour)
                assertEquals(15, minute)
                minute = 55
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            val expected = unsortedGroup.copy(slots = listOf(overnight, laterMorning, originalSlot.copy(startMinute = 55)))
            assertEquals(listOf(expected), repository.getContactScheduleGroups(context, name))
        }
    }

    @Test
    fun labelsOnlySlotsThatEndOnTheFollowingDay() {
        val equalEndpoints = TimeSlot(12, 0, 12, 0)
        val overnight = TimeSlot(22, 45, 6, 10)
        repository.setContactScheduleGroups(
            context, name, listOf(originalGroup.copy(slots = listOf(originalSlot, equalEndpoints, overnight)))
        )

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val slots = openSlots(controller.get())
            assertEquals(View.GONE, slotRow(slots, 0).findViewById<TextView>(R.id.tvSlotOvernight).visibility)
            assertEquals(View.GONE, slotRow(slots, 1).findViewById<TextView>(R.id.tvSlotOvernight).visibility)
            val label = slotRow(slots, 2).findViewById<TextView>(R.id.tvSlotOvernight)
            assertEquals(View.VISIBLE, label.visibility)
            assertEquals(context.getString(R.string.slot_overnight_label), label.text.toString())
        }
    }

    @Test
    fun deletesTheSelectedSlotWhenDisplayOrderDiffersFromStorageOrder() {
        val overnight = TimeSlot(22, 45, 6, 10)
        val unsortedGroup = originalGroup.copy(slots = listOf(overnight, originalSlot))
        repository.setContactScheduleGroups(context, name, listOf(unsortedGroup))

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val slots = openSlots(controller.get())
            slotRow(slots, 0).findViewById<View>(R.id.btnDeleteSlot).performClick()
            assertEquals(
                listOf(unsortedGroup.copy(slots = listOf(overnight))),
                repository.getContactScheduleGroups(context, name)
            )
        }
    }

    @Test
    fun cancelAddingSlotLeavesGroupWithoutSlots() {
        val allDayGroup = originalGroup.copy(slots = emptyList())
        repository.setContactScheduleGroups(context, name, listOf(allDayGroup))

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val dialog = openAddPicker(controller.get())
            assertOvernightHint(dialog)
            dialog.findViewById<ScheduleTimePicker>(R.id.slotStartTime)!!.hour = 9
            dialog.findViewById<ScheduleTimePicker>(R.id.slotEndTime)!!.hour = 17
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
            dialog.findViewById<ScheduleTimePicker>(R.id.slotStartTime)!!.apply {
                hour = 22
                minute = 45
            }
            dialog.findViewById<ScheduleTimePicker>(R.id.slotEndTime)!!.apply {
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

    @Test
    fun typingZeroOverFiftyNineMinutesKeepsTheSelectedEndHour() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val dialog = openAddPicker(controller.get())
            val end = dialog.findViewById<ScheduleTimePicker>(R.id.slotEndTime)!!
            end.hour = 17
            typeZeroMinutes(end)
            assertTrue(dialog.findViewById<ViewGroup>(R.id.slotStartTime)!!
                .descendants.filterIsInstance<EditText>().first().requestFocus())

            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            val expectedGroup = originalGroup.copy(slots = originalGroup.slots + TimeSlot(0, 0, 17, 0))
            assertEquals(listOf(expectedGroup), repository.getContactScheduleGroups(context, name))
        }
    }

    @Test
    fun saveCommitsTypedMinutesInTheFocusedFieldWhenEditing() {
        val group = originalGroup.copy(slots = listOf(originalSlot.copy(endMinute = 59)))
        repository.setContactScheduleGroups(context, name, listOf(group))

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val dialog = openEditor(controller.get())
            typeZeroMinutes(dialog.findViewById<ScheduleTimePicker>(R.id.slotEndTime)!!)

            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            val expectedGroup = originalGroup.copy(slots = listOf(originalSlot.copy(endMinute = 0)))
            assertEquals(listOf(expectedGroup), repository.getContactScheduleGroups(context, name))
        }
    }

    private fun typeZeroMinutes(picker: ViewGroup) {
        shadowOf(Looper.getMainLooper()).idle()
        picker.descendants.filterIsInstance<EditText>().first { it.text.toString() == "59" }.apply {
            assertTrue(requestFocus())
            assertTrue(isFocused)
            setText("00")
            assertEquals("00", text.toString())
        }
    }

    @Test
    fun hourWheelStaysBeforeMinuteWheelInRtlDialog() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val dialog = openAddPicker(controller.get())
            val picker = dialog.findViewById<ScheduleTimePicker>(R.id.slotStartTime)!!
            val parent = picker.parent as View
            parent.layoutDirection = View.LAYOUT_DIRECTION_RTL
            picker.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
            picker.layout(0, 0, picker.measuredWidth, picker.measuredHeight)

            val wheels = picker.descendants.filterIsInstance<NumberPicker>().toList()
            val hourWheel = wheels.single { it.maxValue == 23 }
            val minuteWheel = wheels.single { it.maxValue == 59 }
            assertEquals(View.LAYOUT_DIRECTION_RTL, parent.layoutDirection)
            assertTrue("Hours must be left of minutes", hourWheel.left < minuteWheel.left)
        }
    }

    private fun openSlots(activity: MainActivity): RecyclerView {
        val list = layoutContacts(activity)
        list.findViewById<View>(R.id.btnExpandSchedule).performClick()
        return layoutContacts(activity).findViewById(R.id.rvGroupSlots)
    }

    private fun slotRow(slots: RecyclerView, index: Int): View =
        slots.findViewHolderForAdapterPosition(index)!!.itemView

    private fun durationText(dialog: AlertDialog): String =
        dialog.findViewById<TextView>(R.id.tvSlotDuration)!!.text.toString()

    private fun assertOvernightHint(dialog: AlertDialog) {
        val hint = dialog.findViewById<TextView>(R.id.tvSlotOvernightHint)!!
        assertEquals(View.VISIBLE, hint.visibility)
        assertEquals(context.getString(R.string.slot_overnight_hint), hint.text.toString())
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
