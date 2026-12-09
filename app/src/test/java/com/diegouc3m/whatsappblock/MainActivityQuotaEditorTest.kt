package com.diegouc3m.whatsappblock

import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.EditText
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.textfield.TextInputLayout
import java.util.concurrent.TimeUnit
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
class MainActivityQuotaEditorTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val repository = BlockedContactsRepository
    private val name = "Prueba"
    private val originalQuota = 12

    @Before
    fun setUp() {
        repository.clearAll(context)
        repository.addContact(context, name)
        repository.setContactBlockMode(context, name, BlockMode.QUOTA)
        repository.setContactQuotaMinutes(context, name, originalQuota)
    }

    @Test
    fun savingAnExactQuotaUpdatesTheSliderAndBothLabels() = withExpandedRule { row ->
        val dialog = openEditor(row)
        assertEquals(originalQuota.toString(), input(dialog).text.toString())
        input(dialog).setText("17")
        save(dialog)

        assertFalse(dialog.isShowing)
        assertQuota(row, 17)
        val reopened = openEditor(row)
        assertEquals("17", input(reopened).text.toString())
        reopened.dismiss()
    }

    @Test
    fun remainingQuotaRefreshesAsUsageAccumulatesAndStopsAtZero() {
        repository.addContactQuotaUsage(context, name, 90_500L)
        withExpandedRule { row ->
            assertRemaining(row, 10, 30)

            repository.addContactQuotaUsage(context, name, 629_000L)
            shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
            assertRemaining(row, 0, 1)

            repository.addContactQuotaUsage(context, name, 2_000L)
            shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
            assertRemaining(row, 0, 0)
        }
    }

    @Test
    fun savingAnExactQuotaImmediatelyRefreshesRemainingTime() {
        repository.addContactQuotaUsage(context, name, 90_000L)
        withExpandedRule { row ->
            assertRemaining(row, 10, 30)

            val dialog = openEditor(row)
            input(dialog).setText("3")
            save(dialog)
            assertRemaining(row, 1, 30)
        }
    }

    @Test
    fun invalidValuesKeepTheDialogOpenAndCancelLeavesQuotaUnchanged() = withExpandedRule { row ->
        val dialog = openEditor(row)
        val field = dialog.findViewById<TextInputLayout>(R.id.quotaMinutesInput)!!
        val message = context.getString(R.string.error_quota_range, repository.QUOTA_MAX_MINUTES)
        for (invalid in listOf("", "51")) {
            input(dialog).setText(invalid)
            save(dialog)
            assertTrue(dialog.isShowing)
            assertEquals(message, field.error?.toString())
            assertQuota(row, originalQuota)
        }
        input(dialog).setText("17")
        assertNull(field.error)
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(dialog.isShowing)
        assertQuota(row, originalQuota)
    }

    @Test
    fun bothQuotaBoundsCanBeSaved() = withExpandedRule { row ->
        for (bound in listOf(0, repository.QUOTA_MAX_MINUTES)) {
            val dialog = openEditor(row)
            input(dialog).setText(bound.toString())
            save(dialog)
            assertFalse(dialog.isShowing)
            assertQuota(row, bound)
        }
    }

    private fun withExpandedRule(assertions: (View) -> Unit) {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val list = controller.get().findViewById<RecyclerView>(R.id.rvContacts)
            layoutContacts(list)
            list.findViewById<View>(R.id.btnExpandSchedule).performClick()
            layoutContacts(list)
            assertions(list.getChildAt(0))
        }
    }

    private fun layoutContacts(list: RecyclerView) {
        val width = View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY)
        val height = View.MeasureSpec.makeMeasureSpec(1_000, View.MeasureSpec.EXACTLY)
        list.measure(width, height)
        list.layout(0, 0, 480, 1_000)
    }

    private fun openEditor(row: View): AlertDialog {
        row.findViewById<View>(R.id.btnEditQuota).performClick()
        return ShadowDialog.getLatestDialog() as AlertDialog
    }

    private fun input(dialog: AlertDialog): EditText =
        dialog.findViewById<EditText>(R.id.etQuotaMinutes)!!

    private fun save(dialog: AlertDialog) {
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
    }

    private fun assertRemaining(row: View, minutes: Int, seconds: Int) {
        assertEquals(
            context.getString(R.string.quota_remaining_label, minutes, seconds),
            row.findViewById<TextView>(R.id.tvQuotaRemaining).text.toString()
        )
    }

    private fun assertQuota(row: View, minutes: Int) {
        assertEquals(minutes, repository.getContactQuotaMinutes(context, name))
        assertEquals(minutes, row.findViewById<SeekBar>(R.id.seekQuotaMinutes).progress)
        val label = context.getString(R.string.quota_minutes_label, minutes)
        assertEquals(label, row.findViewById<TextView>(R.id.tvQuotaMinutes).text.toString())
        val state = if (minutes == 0) R.string.rule_state_blocked_now else R.string.rule_state_allowed_now
        assertEquals(
            context.getString(R.string.rule_summary_with_state, label, context.getString(state)),
            row.findViewById<TextView>(R.id.tvRuleSummary).text.toString()
        )
    }
}
