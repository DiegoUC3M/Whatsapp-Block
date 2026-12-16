package com.diegouc3m.whatsappblock

import android.content.Context
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
class MainActivityWeeklyScheduleTest {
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
    fun dialogShowsEachDayOfTheSelectedRulesEffectiveSchedule() {
        val groups = listOf(
            ScheduleGroup(setOf(6), listOf(TimeSlot(22, 0, 7, 0))),
            ScheduleGroup(setOf(0), listOf(TimeSlot(10, 0, 10, 59), TimeSlot(14, 0, 14, 59))),
            ScheduleGroup(setOf(2), emptyList())
        )
        repository.setContactScheduleGroups(context, name, groups)

        withWeeklyDialog { dialog ->
            assertEquals(
                listOf(
                    "lunes: 00:00–07:01, 10:00–11:00, 14:00–15:00",
                    "martes: Sin bloqueo",
                    "miércoles: 00:00–24:00",
                    "jueves: Sin bloqueo",
                    "viernes: Sin bloqueo",
                    "sábado: Sin bloqueo",
                    "domingo: 22:00–24:00"
                ),
                summaryLines(dialog)
            )
            assertEquals(groups, repository.getContactScheduleGroups(context, name))
        }
    }

    @Test
    fun dialogShowsEveryDayAsFullyBlockedWhenNoGroupsAreConfigured() {
        withWeeklyDialog { dialog ->
            val days = context.resources.getStringArray(R.array.schedule_day_names)
            assertEquals(days.map { "$it: 00:00–24:00" }, summaryLines(dialog))
        }
    }

    @Test
    fun disabledRuleShowsNoticeAboveItsSavedSchedule() {
        repository.setContactBlockingEnabled(context, name, false)
        repository.setContactScheduleGroups(context, name, listOf(ScheduleGroup(setOf(6), emptyList())))

        withWeeklyDialog { dialog ->
            val days = context.resources.getStringArray(R.array.schedule_day_names)
            assertEquals(
                listOf(context.getString(R.string.weekly_schedule_rule_disabled), "") +
                    days.mapIndexed { day, label ->
                        "$label: " + if (day == 6) "00:00–24:00" else "Sin bloqueo"
                    },
                summaryLines(dialog)
            )
        }
    }

    private fun withWeeklyDialog(check: (AlertDialog) -> Unit) {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val list = controller.get().findViewById<RecyclerView>(R.id.rvContacts)
            val width = View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY)
            val height = View.MeasureSpec.makeMeasureSpec(1_000, View.MeasureSpec.EXACTLY)
            fun layoutContacts() {
                list.measure(width, height)
                list.layout(0, 0, 480, 1_000)
            }
            layoutContacts()
            assertFalse(list.findViewById<TextView>(R.id.btnWeeklySchedule).isShown)
            list.findViewById<View>(R.id.btnExpandSchedule).performClick()
            layoutContacts()
            val button = list.getChildAt(0).findViewById<TextView>(R.id.btnWeeklySchedule)
            assertTrue(button.isShown)
            assertEquals("Ver semana", button.text.toString())
            assertTrue(button.performClick())
            val dialog = ShadowDialog.getLatestDialog() as AlertDialog
            assertTrue(dialog.isShowing)
            assertEquals(
                context.getString(R.string.weekly_schedule_title),
                dialog.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)!!.text.toString()
            )
            check(dialog)
        }
    }

    private fun summaryLines(dialog: AlertDialog): List<String> =
        dialog.findViewById<TextView>(android.R.id.message)!!.text.toString().lines()
}
