package com.diegouc3m.whatsappblock

import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
class MainActivityScheduleDeletionTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val repository = BlockedContactsRepository
    private val name = "Prueba"
    private val slot = TimeSlot(9, 15, 17, 30)
    private val group = ScheduleGroup(setOf(0), listOf(slot))

    @Before
    fun setUp() {
        repository.clearAll(context)
        repository.addContact(context, name)
        repository.setContactScheduleEnabled(context, name, true)
    }

    @Test
    fun deletingOnlySlotWithSelectedDaysWarnsThatTheGroupWillBlockAllDay() {
        withSchedule(group) { activity ->
            assertEquals(View.GONE, layoutContacts(activity).findViewById<View>(R.id.tvGroupAllDay).visibility)
            verifyConfirmation(activity, R.id.btnDeleteSlot, R.string.delete_last_slot_message, listOf(group))

            assertEquals(listOf(group.copy(slots = emptyList())), savedGroups())
            val allDay = layoutContacts(activity).findViewById<TextView>(R.id.tvGroupAllDay)
            assertEquals(View.VISIBLE, allDay.visibility)
            assertEquals(context.getString(R.string.group_all_day), allDay.text.toString())
        }
    }

    @Test
    fun deletingOneOfMultipleSlotsDoesNotPrompt() {
        val remaining = TimeSlot(18, 0, 19, 0)
        withSchedule(group.copy(slots = listOf(slot, remaining))) { activity ->
            delete(activity, R.id.btnDeleteSlot)

            assertNull(ShadowDialog.getLatestDialog())
            assertEquals(listOf(group.copy(slots = listOf(remaining))), savedGroups())
        }
    }

    @Test
    fun deletingOnlySlotWithoutSelectedDaysDoesNotPromptOrShowAllDay() {
        val noDays = group.copy(days = emptySet())
        withSchedule(noDays) { activity ->
            delete(activity, R.id.btnDeleteSlot)

            assertNull(ShadowDialog.getLatestDialog())
            assertEquals(listOf(noDays.copy(slots = emptyList())), savedGroups())
            val list = layoutContacts(activity)
            assertEquals(View.GONE, list.findViewById<View>(R.id.tvGroupAllDay).visibility)
            assertEquals(
                context.getString(
                    R.string.rule_summary_with_state,
                    context.getString(R.string.rule_summary_schedule_no_days),
                    context.getString(R.string.rule_state_allowed_now)
                ),
                list.findViewById<TextView>(R.id.tvRuleSummary).text.toString()
            )
        }
    }

    @Test
    fun deletingLastGroupWarnsThatBlockingWillBecomePermanent() {
        withSchedule(group) { activity ->
            verifyConfirmation(activity, R.id.btnDeleteGroup, R.string.delete_last_group_message, listOf(group))

            assertTrue(savedGroups().isEmpty())
            assertEquals(
                context.getString(
                    R.string.rule_summary_with_state,
                    context.getString(R.string.rule_summary_permanent),
                    context.getString(R.string.rule_state_blocked_now)
                ),
                layoutContacts(activity).findViewById<TextView>(R.id.tvRuleSummary).text.toString()
            )
        }
    }

    @Test
    fun deletingOneOfMultipleGroupsDoesNotPrompt() {
        val remaining = group.copy(days = setOf(1))
        withSchedule(group, remaining) { activity ->
            delete(activity, R.id.btnDeleteGroup)

            assertNull(ShadowDialog.getLatestDialog())
            assertEquals(listOf(remaining), savedGroups())
        }
    }

    private fun withSchedule(vararg groups: ScheduleGroup, check: (MainActivity) -> Unit) {
        repository.setContactScheduleGroups(context, name, groups.toList())
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            layoutContacts(activity).findViewById<View>(R.id.btnExpandSchedule).performClick()
            check(activity)
        }
    }

    private fun verifyConfirmation(
        activity: MainActivity,
        buttonId: Int,
        @StringRes message: Int,
        originalGroups: List<ScheduleGroup>
    ) {
        delete(activity, buttonId)
        val cancel = ShadowDialog.getLatestDialog() as AlertDialog
        assertTrue(cancel.isShowing)
        assertEquals(context.getString(message), cancel.findViewById<TextView>(android.R.id.message)!!.text.toString())
        assertEquals(originalGroups, savedGroups())
        cancel.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(cancel.isShowing)
        assertEquals(originalGroups, savedGroups())

        delete(activity, buttonId)
        val confirm = ShadowDialog.getLatestDialog() as AlertDialog
        assertTrue(confirm.isShowing)
        confirm.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(confirm.isShowing)
    }

    private fun delete(activity: MainActivity, buttonId: Int) {
        layoutContacts(activity).findViewById<View>(buttonId).performClick()
    }

    private fun savedGroups() = repository.getContactScheduleGroups(context, name)

    private fun layoutContacts(activity: MainActivity): RecyclerView {
        val list = activity.findViewById<RecyclerView>(R.id.rvContacts)
        val width = View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY)
        val height = View.MeasureSpec.makeMeasureSpec(1_000, View.MeasureSpec.EXACTLY)
        list.measure(width, height)
        list.layout(0, 0, 480, 1_000)
        return list
    }
}
