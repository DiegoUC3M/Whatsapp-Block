package com.diegouc3m.whatsappblock

import android.content.Context
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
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
class MainActivityRuleSummaryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val repository = BlockedContactsRepository
    private val name = "Prueba"

    @Before
    fun setUp() {
        repository.clearAll(context)
        repository.addContact(context, name)
    }

    @Test
    fun collapsedRowsSummarizeEachSavedRule() {
        repository.setContactBlockingEnabled(context, name, false)
        repository.setContactBlockMode(context, name, BlockMode.QUOTA)
        repository.addContact(context, "Cuota")
        repository.setContactBlockMode(context, "Cuota", BlockMode.QUOTA)
        repository.setContactQuotaMinutes(context, "Cuota", 12)
        repository.addContact(context, "Horario")
        repository.setContactScheduleEnabled(context, "Horario", true)
        repository.setContactScheduleGroups(context, "Horario", listOf(ScheduleGroup(setOf(0), emptyList())))
        repository.addContact(context, "Permanente")

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val list = layoutContacts(controller.get())
            assertEquals(
                listOf(
                    context.getString(R.string.quota_minutes_label, 12),
                    context.getString(R.string.rule_summary_scheduled),
                    context.getString(R.string.rule_summary_permanent),
                    context.getString(R.string.rule_summary_disabled)
                ),
                (0 until list.childCount).map { summary(list.getChildAt(it)) }
            )
            assertTrue((0 until list.childCount).all {
                list.getChildAt(it).findViewById<View>(R.id.layoutContactSchedule).visibility == View.GONE
            })
        }
    }

    @Test
    fun expandedSummaryFollowsScheduleQuotaAndEnabledEdits() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val list = layoutContacts(activity)
            list.findViewById<View>(R.id.btnExpandSchedule).performClick()
            val row = layoutContacts(activity).getChildAt(0)

            row.findViewById<View>(R.id.switchContactSchedule).performClick()
            assertEquals(context.getString(R.string.rule_summary_permanent), summary(row))
            row.findViewById<View>(R.id.btnAddContactGroup).performClick()
            assertEquals(context.getString(R.string.rule_summary_schedule_no_days), summary(row))
            layoutContacts(activity)
            row.findViewById<View>(R.id.chipDay0).performClick()
            assertEquals(context.getString(R.string.rule_summary_scheduled), summary(row))
            layoutContacts(activity)
            row.findViewById<View>(R.id.btnDeleteGroup).performClick()
            val confirm = ShadowDialog.getLatestDialog() as AlertDialog
            confirm.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(context.getString(R.string.rule_summary_permanent), summary(row))

            row.findViewById<View>(R.id.rbModeQuota).performClick()
            assertEquals(context.getString(R.string.quota_minutes_label, 0), summary(row))
            val seekBar = row.findViewById<SeekBar>(R.id.seekQuotaMinutes)
            seekBar.keyProgressIncrement = 1
            val key = KeyEvent.KEYCODE_DPAD_RIGHT
            assertTrue(seekBar.onKeyDown(key, KeyEvent(KeyEvent.ACTION_DOWN, key)))
            assertEquals(context.getString(R.string.quota_minutes_label, 1), summary(row))

            row.findViewById<View>(R.id.switchContactBlockingEnabled).performClick()
            assertEquals(context.getString(R.string.rule_summary_disabled), summary(row))
            row.findViewById<View>(R.id.switchContactBlockingEnabled).performClick()
            row.findViewById<View>(R.id.btnExpandSchedule).performClick()
            assertEquals(context.getString(R.string.quota_minutes_label, 1), summary(layoutContacts(activity).getChildAt(0)))
        }
    }

    private fun layoutContacts(activity: MainActivity): RecyclerView {
        val list = activity.findViewById<RecyclerView>(R.id.rvContacts)
        val width = View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY)
        val height = View.MeasureSpec.makeMeasureSpec(1_000, View.MeasureSpec.EXACTLY)
        list.measure(width, height)
        list.layout(0, 0, 480, 1_000)
        return list
    }

    private fun summary(row: View): String =
        row.findViewById<TextView>(R.id.tvRuleSummary).text.toString()
}
