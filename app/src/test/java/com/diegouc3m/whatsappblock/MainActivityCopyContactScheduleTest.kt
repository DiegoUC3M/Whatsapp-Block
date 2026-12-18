package com.diegouc3m.whatsappblock

import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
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
class MainActivityCopyContactScheduleTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val repository = BlockedContactsRepository
    private val target = "Destino"
    private val source = "Origen"
    private val sourceGroups = listOf(
        ScheduleGroup(setOf(0, 2), listOf(TimeSlot(22, 0, 7, 0))),
        ScheduleGroup(setOf(6), emptyList())
    )
    private val originalGroups = listOf(ScheduleGroup(setOf(1), listOf(TimeSlot(9, 0, 12, 0))))

    @Before
    fun setUp() {
        repository.clearAll(context)
        repository.addContact(context, target)
        repository.setContactScheduleEnabled(context, target, true)
        repository.addContact(context, source)
    }

    @Test
    fun copyingWithoutExistingGroupsAppliesImmediatelyAndRefreshesTheRule() {
        repository.setContactScheduleGroups(context, source, sourceGroups)
        repository.addContact(context, "Vacío")

        withExpandedTarget { activity, row ->
            val summary = row.findViewById<TextView>(R.id.tvRuleSummary)
            assertTrue(summary.text.contains(context.getString(R.string.rule_summary_permanent)))

            val picker = openPicker(row)
            assertEquals(1, picker.listView.adapter.count)
            assertEquals(source, picker.listView.adapter.getItem(0))
            selectSource(picker)

            assertFalse(picker.isShowing)
            assertSame(picker, ShadowDialog.getLatestDialog())
            assertEquals(sourceGroups, savedGroups())
            assertTrue(summary.text.contains(context.getString(R.string.rule_summary_scheduled)))
            assertEquals(
                sourceGroups.size,
                row.findViewById<RecyclerView>(R.id.rvContactGroups).adapter!!.itemCount
            )
            assertSnackbar(activity, R.string.copy_contact_schedule_success)
        }
    }

    @Test
    fun replacingExistingGroupsRequiresConfirmationAndCancelDoesNotModifyThem() {
        repository.setContactScheduleGroups(context, source, sourceGroups)
        repository.setContactScheduleGroups(context, target, originalGroups)

        withExpandedTarget { activity, row ->
            val picker = openPicker(row)
            assertEquals(1, picker.listView.adapter.count)
            assertEquals(source, picker.listView.adapter.getItem(0))
            selectSource(picker)
            val cancel = latestDialogWithTitle(R.string.replace_schedule_title)
            assertEquals(
                context.getString(R.string.copy_contact_schedule_replace, source),
                cancel.findViewById<TextView>(android.R.id.message)!!.text.toString()
            )
            assertEquals(originalGroups, savedGroups())
            cancel.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(cancel.isShowing)
            assertEquals(originalGroups, savedGroups())

            selectSource(openPicker(row))
            val confirm = latestDialogWithTitle(R.string.replace_schedule_title)
            confirm.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()

            assertFalse(confirm.isShowing)
            assertEquals(sourceGroups, savedGroups())
            assertSnackbar(activity, R.string.copy_contact_schedule_success)
        }
    }

    @Test
    fun noOtherConfiguredSchedulesShowsAnExplanation() {
        repository.setContactScheduleGroups(context, target, originalGroups)
        repository.addContactScheduleGroup(context, source)

        withExpandedTarget { activity, row ->
            val previousDialog = ShadowDialog.getLatestDialog()
            row.findViewById<View>(R.id.btnCopyContactSchedule).performClick()
            shadowOf(Looper.getMainLooper()).idle()

            assertSame(previousDialog, ShadowDialog.getLatestDialog())
            assertEquals(originalGroups, savedGroups())
            assertSnackbar(activity, R.string.copy_contact_schedule_no_sources)
        }
    }

    @Test
    fun removedSourceDoesNotOverwriteDestinationAfterConfirmation() {
        repository.setContactScheduleGroups(context, source, sourceGroups)
        repository.setContactScheduleGroups(context, target, originalGroups)

        withExpandedTarget { activity, row ->
            selectSource(openPicker(row))
            val confirm = latestDialogWithTitle(R.string.replace_schedule_title)
            repository.removeContact(context, source)
            confirm.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()

            assertEquals(originalGroups, savedGroups())
            assertSnackbar(activity, R.string.copy_contact_schedule_error)
        }
    }

    private fun openPicker(row: View): AlertDialog {
        val button = row.findViewById<View>(R.id.btnCopyContactSchedule)
        assertTrue(button.isShown)
        button.performClick()
        return latestDialogWithTitle(R.string.btn_copy_contact_schedule)
    }

    private fun latestDialogWithTitle(title: Int): AlertDialog {
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertTrue(dialog.isShowing)
        assertEquals(context.getString(title), dialog.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)!!.text.toString())
        return dialog
    }

    private fun selectSource(picker: AlertDialog) {
        val choices = picker.listView
        choices.performItemClick(null, 0, choices.adapter.getItemId(0))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun assertSnackbar(activity: MainActivity, message: Int) {
        val snackbar = activity.findViewById<TextView>(com.google.android.material.R.id.snackbar_text)
        assertEquals(context.getString(message), snackbar.text.toString())
    }

    private fun savedGroups() = repository.getContactScheduleGroups(context, target)

    private fun withExpandedTarget(check: (MainActivity, View) -> Unit) {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val list = activity.findViewById<RecyclerView>(R.id.rvContacts)
            val width = View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY)
            val height = View.MeasureSpec.makeMeasureSpec(1_000, View.MeasureSpec.EXACTLY)
            fun layoutContacts() {
                list.measure(width, height)
                list.layout(0, 0, 480, 1_000)
            }
            layoutContacts()
            list.getChildAt(0).findViewById<View>(R.id.btnExpandSchedule).performClick()
            layoutContacts()
            check(activity, list.getChildAt(0))
        }
    }
}
