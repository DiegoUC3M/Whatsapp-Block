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
class MainActivitySchedulePresetsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val repository = BlockedContactsRepository
    private val name = "Prueba"

    @Before
    fun setUp() {
        repository.clearAll(context)
        repository.addContact(context, name)
        repository.setContactScheduleEnabled(context, name, true)
    }

    @Test
    fun choosingAPresetWithoutGroupsAppliesImmediatelyAndUpdatesSummary() {
        withExpandedRule { row ->
            val summary = row.findViewById<TextView>(R.id.tvRuleSummary)
            assertTrue(summary.text.contains(context.getString(R.string.rule_summary_permanent)))

            val picker = openPicker(row)
            val labels = picker.listView.adapter
            assertEquals(
                listOf(
                    "Horario laboral\nLunes a viernes · 09:00 – 18:00",
                    "Descanso nocturno\nTodos los días · 22:00 – 07:00",
                    "Mañanas de estudio\nLunes a viernes · 08:00 – 14:00",
                    "Solo fin de semana\nBloqueo todo el día de lunes a viernes"
                ),
                (0 until labels.count).map { labels.getItem(it).toString() }
            )

            picker.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(savedGroups().isEmpty())

            val reopenedPicker = openPicker(row)
            selectPreset(reopenedPicker, SchedulePreset.WORK_HOURS)

            assertFalse(reopenedPicker.isShowing)
            assertSame(reopenedPicker, ShadowDialog.getLatestDialog())
            assertEquals(SchedulePreset.WORK_HOURS.toScheduleGroups(), savedGroups())
            assertTrue(summary.text.contains(context.getString(R.string.rule_summary_scheduled)))
        }
    }

    @Test
    fun replacingExistingGroupsRequiresConfirmationAndCancelKeepsThem() {
        val originalGroups = listOf(
            ScheduleGroup(setOf(0, 1), listOf(TimeSlot(10, 30, 12, 0))),
            ScheduleGroup(setOf(3), listOf(TimeSlot(14, 0, 16, 0)))
        )
        repository.setContactScheduleGroups(context, name, originalGroups)
        withExpandedRule { row ->
            val preset = SchedulePreset.WEEKDAYS_ALL_DAY
            selectPreset(openPicker(row), preset)
            val cancel = latestDialogWithTitle(R.string.replace_schedule_title)
            assertEquals(
                context.getString(R.string.replace_schedule_message, context.getString(preset.nameRes)),
                cancel.findViewById<TextView>(android.R.id.message)!!.text.toString()
            )
            assertEquals(originalGroups, savedGroups())
            cancel.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(cancel.isShowing)
            assertEquals(originalGroups, savedGroups())

            selectPreset(openPicker(row), preset)
            val confirm = latestDialogWithTitle(R.string.replace_schedule_title)
            assertEquals(context.getString(R.string.btn_replace_schedule), confirm.getButton(AlertDialog.BUTTON_POSITIVE).text)
            confirm.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()

            assertFalse(confirm.isShowing)
            assertEquals(preset.toScheduleGroups(), savedGroups())
        }
    }

    private fun openPicker(row: View): AlertDialog {
        val button = row.findViewById<View>(R.id.btnSchedulePresets)
        assertTrue(button.isShown)
        button.performClick()
        return latestDialogWithTitle(R.string.schedule_presets_title)
    }

    private fun latestDialogWithTitle(title: Int): AlertDialog {
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertTrue(dialog.isShowing)
        assertEquals(context.getString(title), dialog.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)!!.text.toString())
        return dialog
    }

    private fun selectPreset(picker: AlertDialog, preset: SchedulePreset) {
        val choices = picker.listView
        choices.performItemClick(null, preset.ordinal, choices.adapter.getItemId(preset.ordinal))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun savedGroups() = repository.getContactScheduleGroups(context, name)

    private fun withExpandedRule(check: (View) -> Unit) {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val list = controller.get().findViewById<RecyclerView>(R.id.rvContacts)
            val width = View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY)
            val height = View.MeasureSpec.makeMeasureSpec(1_000, View.MeasureSpec.EXACTLY)
            fun layoutContacts() {
                list.measure(width, height)
                list.layout(0, 0, 480, 1_000)
            }
            layoutContacts()
            list.findViewById<View>(R.id.btnExpandSchedule).performClick()
            layoutContacts()
            check(list.getChildAt(0))
        }
    }
}
