package com.diegouc3m.whatsappblock

import android.content.Context
import android.os.Looper
import android.os.SystemClock
import android.text.format.DateFormat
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
import java.util.Calendar
import java.util.concurrent.TimeUnit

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
        repository.setContactScheduleGroups(context, "Horario", listOf(ScheduleGroup(allDays, emptyList())))
        repository.addContact(context, "Permanente")

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val list = layoutContacts(controller.get())
            assertEquals(
                listOf(
                    withState(context.getString(R.string.quota_minutes_label, 12), R.string.rule_state_allowed_now),
                    withState(context.getString(R.string.rule_summary_scheduled), R.string.rule_state_blocked_now),
                    withState(context.getString(R.string.rule_summary_permanent), R.string.rule_state_blocked_now),
                    context.getString(R.string.rule_summary_disabled)
                ),
                (0 until list.childCount).map { summary(list.getChildAt(it)) }
            )
            assertTrue((0 until list.childCount).all {
                list.getChildAt(it).findViewById<View>(R.id.layoutContactSchedule).visibility == View.GONE
            })
            assertEquals(View.VISIBLE, list.getChildAt(0).findViewById<View>(R.id.tvCollapsedQuotaRemaining).visibility)
            assertTrue((1 until list.childCount).all {
                list.getChildAt(it).findViewById<View>(R.id.tvCollapsedQuotaRemaining).visibility == View.GONE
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
            assertEquals(permanentBlocked(), summary(row))
            row.findViewById<View>(R.id.btnAddContactGroup).performClick()
            assertEquals(
                withState(context.getString(R.string.rule_summary_schedule_no_days), R.string.rule_state_allowed_now),
                summary(row)
            )
            layoutContacts(activity)
            row.findViewById<View>(R.id.chipAddWeekdays).performClick()
            layoutContacts(activity)
            row.findViewById<View>(R.id.chipAddWeekend).performClick()
            assertEquals(
                withState(context.getString(R.string.rule_summary_scheduled), R.string.rule_state_blocked_now),
                summary(row)
            )
            layoutContacts(activity)
            row.findViewById<View>(R.id.btnDeleteGroup).performClick()
            val confirm = ShadowDialog.getLatestDialog() as AlertDialog
            confirm.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(permanentBlocked(), summary(row))

            row.findViewById<View>(R.id.rbModeQuota).performClick()
            assertEquals(withState(context.getString(R.string.quota_minutes_label, 0), R.string.rule_state_blocked_now), summary(row))
            val seekBar = row.findViewById<SeekBar>(R.id.seekQuotaMinutes)
            seekBar.keyProgressIncrement = 1
            val key = KeyEvent.KEYCODE_DPAD_RIGHT
            assertTrue(seekBar.onKeyDown(key, KeyEvent(KeyEvent.ACTION_DOWN, key)))
            val quotaAllowed = withState(context.getString(R.string.quota_minutes_label, 1), R.string.rule_state_allowed_now)
            assertEquals(quotaAllowed, summary(row))

            row.findViewById<View>(R.id.switchContactBlockingEnabled).performClick()
            assertEquals(context.getString(R.string.rule_summary_disabled), summary(row))
            row.findViewById<View>(R.id.switchContactBlockingEnabled).performClick()
            row.findViewById<View>(R.id.btnExpandSchedule).performClick()
            assertEquals(quotaAllowed, summary(layoutContacts(activity).getChildAt(0)))
        }
    }

    @Test
    fun summaryShowsWhenQuotaRunsOutAndWhenAllBlockingIsPaused() {
        repository.setContactBlockMode(context, name, BlockMode.QUOTA)
        repository.setContactQuotaMinutes(context, name, 1)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val quota = context.getString(R.string.quota_minutes_label, 1)
            assertEquals(withState(quota, R.string.rule_state_allowed_now), summary(layoutContacts(activity).getChildAt(0)))

            repository.addContactQuotaUsage(context, name, 60_000L)
            shadowOf(Looper.getMainLooper()).idleFor(15, TimeUnit.SECONDS)
            assertEquals(withState(quota, R.string.rule_state_blocked_now), summary(layoutContacts(activity).getChildAt(0)))

            ConsentStore.grant(context)
            controller.pause().stop().restart().start().resume()
            activity.findViewById<View>(R.id.switchPause).performClick()
            assertEquals(withState(quota, R.string.rule_state_paused), summary(layoutContacts(activity).getChildAt(0)))
        }
    }

    @Test
    @Config(instrumentedPackages = ["com.diegouc3m.whatsappblock"])
    fun collapsedQuotaUpdatesThroughUsageExhaustionAndRenewal() {
        val leadTimeMs = TimeUnit.SECONDS.toMillis(30)
        val renewal = repository.nextQuotaRenewal(SystemClock.uptimeMillis() + leadTimeMs)
        assertTrue(SystemClock.setCurrentTimeMillis(renewal - leadTimeMs))
        repository.setContactBlockMode(context, name, BlockMode.QUOTA)
        repository.setContactQuotaMinutes(context, name, 5)
        repository.addContactQuotaUsage(context, name, 95_500L)
        ConsentStore.grant(context)

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val list = layoutContacts(activity)
            fun remaining() = layoutContacts(activity).findViewById<TextView>(R.id.tvCollapsedQuotaRemaining)
            assertEquals(View.VISIBLE, remaining().visibility)
            assertEquals(context.getString(R.string.quota_remaining_label, 3, 25), remaining().text.toString())

            repository.addContactQuotaUsage(context, name, 210_000L)
            val looper = shadowOf(Looper.getMainLooper())
            looper.idleFor(15, TimeUnit.SECONDS)
            assertEquals(context.getString(R.string.quota_exhausted_this_hour), remaining().text.toString())

            assertTrue(SystemClock.setCurrentTimeMillis(renewal))
            looper.idleFor(15, TimeUnit.SECONDS)
            assertEquals(0L, repository.getContactQuotaUsedMs(context, name))
            assertEquals(context.getString(R.string.quota_remaining_label, 5, 0), remaining().text.toString())

            activity.findViewById<View>(R.id.switchPause).performClick()
            assertEquals(View.GONE, remaining().visibility)
            activity.findViewById<View>(R.id.switchPause).performClick()
            assertEquals(View.VISIBLE, remaining().visibility)

            list.findViewById<View>(R.id.btnExpandSchedule).performClick()
            layoutContacts(activity)
            assertEquals(View.GONE, list.findViewById<View>(R.id.tvCollapsedQuotaRemaining).visibility)
            assertEquals(View.VISIBLE, list.findViewById<View>(R.id.tvQuotaRemaining).visibility)
        }
    }

    @Test
    fun scheduleSummaryShowsNextStateTransitionForTodayTomorrowAndLaterDay() {
        val now = Calendar.getInstance()
        val today = (now.get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY + ScheduleGroup.DAY_COUNT) % ScheduleGroup.DAY_COUNT
        val tomorrow = (today + 1) % ScheduleGroup.DAY_COUNT
        val inTwoDays = (today + 2) % ScheduleGroup.DAY_COUNT
        val dayNames = context.resources.getStringArray(R.array.schedule_day_names)
        val midnight = formatTime(0, 0)
        val scheduled = context.getString(R.string.rule_summary_scheduled)

        repository.clearAll(context)
        repository.addContact(context, "1-BloqueadoMañana")
        repository.setContactScheduleEnabled(context, "1-BloqueadoMañana", true)
        repository.setContactScheduleGroups(context, "1-BloqueadoMañana", listOf(ScheduleGroup(setOf(today), emptyList())))

        repository.addContact(context, "2-DisponibleMañana")
        repository.setContactScheduleEnabled(context, "2-DisponibleMañana", true)
        repository.setContactScheduleGroups(context, "2-DisponibleMañana", listOf(ScheduleGroup(setOf(tomorrow), emptyList())))

        repository.addContact(context, "3-BloqueadoOtroDia")
        repository.setContactScheduleEnabled(context, "3-BloqueadoOtroDia", true)
        repository.setContactScheduleGroups(context, "3-BloqueadoOtroDia", listOf(ScheduleGroup(setOf(today, tomorrow), emptyList())))

        repository.addContact(context, "4-DisponibleOtroDia")
        repository.setContactScheduleEnabled(context, "4-DisponibleOtroDia", true)
        repository.setContactScheduleGroups(context, "4-DisponibleOtroDia", listOf(ScheduleGroup(setOf(inTwoDays), emptyList())))

        val nowMinute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val canTestToday = nowMinute < 23 * 60 + 59
        if (canTestToday) {
            repository.addContact(context, "5-BloqueadoHoy")
            repository.setContactScheduleEnabled(context, "5-BloqueadoHoy", true)
            repository.setContactScheduleGroups(context, "5-BloqueadoHoy", listOf(ScheduleGroup(setOf(today), listOf(TimeSlot(0, 0, 23, 58)))))

            repository.addContact(context, "6-DisponibleHoy")
            repository.setContactScheduleEnabled(context, "6-DisponibleHoy", true)
            repository.setContactScheduleGroups(context, "6-DisponibleHoy", listOf(ScheduleGroup(setOf(today), listOf(TimeSlot(23, 59, 23, 59)))))
        }

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val list = layoutContacts(controller.get())
            val expected = mutableListOf(
                context.getString(
                    R.string.rule_summary_with_state,
                    scheduled,
                    context.getString(R.string.rule_state_blocked_until_tomorrow, midnight)
                ),
                context.getString(
                    R.string.rule_summary_with_state,
                    scheduled,
                    context.getString(R.string.rule_state_allowed_until_tomorrow, midnight)
                ),
                context.getString(
                    R.string.rule_summary_with_state,
                    scheduled,
                    context.getString(R.string.rule_state_blocked_until_day, dayNames[inTwoDays], midnight)
                ),
                context.getString(
                    R.string.rule_summary_with_state,
                    scheduled,
                    context.getString(R.string.rule_state_allowed_until_day, dayNames[inTwoDays], midnight)
                )
            )
            if (canTestToday) {
                val endOfDay = formatTime(23, 59)
                expected.add(
                    context.getString(
                        R.string.rule_summary_with_state,
                        scheduled,
                        context.getString(R.string.rule_state_blocked_until_today, endOfDay)
                    )
                )
                expected.add(
                    context.getString(
                        R.string.rule_summary_with_state,
                        scheduled,
                        context.getString(R.string.rule_state_allowed_until_today, endOfDay)
                    )
                )
            }
            assertEquals(expected, (0 until list.childCount).map { summary(list.getChildAt(it)) })
        }
    }

    private fun formatTime(hour: Int, minute: Int): String =
        DateFormat.getTimeFormat(context).format(
            Calendar.getInstance().apply {
                set(2026, Calendar.JANUARY, 1, hour, minute, 0)
                set(Calendar.MILLISECOND, 0)
            }.time
        )

    private fun layoutContacts(activity: MainActivity): RecyclerView {
        val list = activity.findViewById<RecyclerView>(R.id.rvContacts)
        val width = View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY)
        val height = View.MeasureSpec.makeMeasureSpec(1_000, View.MeasureSpec.EXACTLY)
        list.measure(width, height)
        list.layout(0, 0, 480, 1_000)
        return list
    }

    private val allDays = (0 until ScheduleGroup.DAY_COUNT).toSet()

    private fun withState(rule: String, state: Int): String =
        context.getString(R.string.rule_summary_with_state, rule, context.getString(state))

    private fun permanentBlocked(): String =
        withState(context.getString(R.string.rule_summary_permanent), R.string.rule_state_blocked_now)

    private fun summary(row: View): String =
        row.findViewById<TextView>(R.id.tvRuleSummary).text.toString()
}
