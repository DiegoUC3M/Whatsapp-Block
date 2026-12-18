package com.diegouc3m.whatsappblock

import android.content.Context
import android.os.Looper
import android.text.format.DateFormat
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.switchmaterial.SwitchMaterial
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
import org.robolectric.shadows.ShadowSystem
import java.time.Duration
import java.util.Date

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], instrumentedPackages = ["com.diegouc3m.whatsappblock"])
@LooperMode(LooperMode.Mode.PAUSED)
class MainActivityContactTimedPauseTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val repository = BlockedContactsRepository

    @Before
    fun setUp() {
        repository.clearAll(context)
        ConsentStore.grant(context)
        repository.addContact(context, "Ana")
        repository.addContact(context, "Beto")
    }

    @Test
    fun fifteenMinutePauseAppliesOnlyToThatChatSurvivesRecreationAndExpires() {
        Robolectric.buildActivity(MainActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val anaRow = expandRow(activity, 0)
            val deadline = chooseContactPause(anaRow, "Ana", 0, Duration.ofMinutes(15))
            val time = DateFormat.getTimeFormat(activity).format(Date(deadline))

            assertEquals(View.GONE, anaRow.findViewById<View>(R.id.btnPauseContact).visibility)
            assertEquals(View.VISIBLE, anaRow.findViewById<View>(R.id.btnResumeContact).visibility)
            assertEquals(
                activity.getString(R.string.contact_pause_until, time),
                anaRow.findViewById<TextView>(R.id.tvContactPausedUntil).text
            )
            assertEquals(
                activity.getString(
                    R.string.rule_summary_with_state,
                    activity.getString(R.string.rule_summary_permanent),
                    activity.getString(R.string.rule_state_contact_paused_until, time)
                ),
                anaRow.findViewById<TextView>(R.id.tvRuleSummary).text
            )
            val betoRow = layoutContacts(activity).getChildAt(1)
            assertEquals(
                activity.getString(
                    R.string.rule_summary_with_state,
                    activity.getString(R.string.rule_summary_permanent),
                    activity.getString(R.string.rule_state_blocked_now)
                ),
                betoRow.findViewById<TextView>(R.id.tvRuleSummary).text
            )

            controller.recreate()
            val recreated = controller.get()
            val recreatedAna = layoutContacts(recreated).getChildAt(0)
            assertEquals(View.VISIBLE, recreatedAna.findViewById<View>(R.id.btnResumeContact).visibility)
            assertEquals(
                recreated.getString(R.string.contact_pause_until, time),
                recreatedAna.findViewById<TextView>(R.id.tvContactPausedUntil).text
            )

            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(15))

            assertFalse(repository.isContactPaused(recreated, "Ana"))
            assertEquals(View.VISIBLE, recreatedAna.findViewById<View>(R.id.btnPauseContact).visibility)
            assertEquals(View.GONE, recreatedAna.findViewById<View>(R.id.btnResumeContact).visibility)
            assertEquals(View.GONE, recreatedAna.findViewById<View>(R.id.tvContactPausedUntil).visibility)
            assertEquals(
                recreated.getString(
                    R.string.rule_summary_with_state,
                    recreated.getString(R.string.rule_summary_permanent),
                    recreated.getString(R.string.rule_state_blocked_now)
                ),
                recreatedAna.findViewById<TextView>(R.id.tvRuleSummary).text
            )
        }
    }

    @Test
    fun oneHourPauseCanBeEndedEarlyWithResumeButton() {
        Robolectric.buildActivity(MainActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val anaRow = expandRow(activity, 0)
            chooseContactPause(anaRow, "Ana", 1, Duration.ofHours(1))

            anaRow.findViewById<View>(R.id.btnResumeContact).performClick()

            assertFalse(repository.isContactPaused(activity, "Ana"))
            assertNull(repository.getContactPausedUntil(activity, "Ana"))
            assertEquals(View.VISIBLE, anaRow.findViewById<View>(R.id.btnPauseContact).visibility)
            assertEquals(View.GONE, anaRow.findViewById<View>(R.id.btnResumeContact).visibility)
            assertEquals(View.GONE, anaRow.findViewById<View>(R.id.tvContactPausedUntil).visibility)
        }
    }

    @Test
    fun disablingRuleClearsActivePerChatPause() {
        Robolectric.buildActivity(MainActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val anaRow = expandRow(activity, 0)
            chooseContactPause(anaRow, "Ana", 0, Duration.ofMinutes(15))

            anaRow.findViewById<SwitchMaterial>(R.id.switchContactBlockingEnabled).performClick()

            assertNull(repository.getContactPausedUntil(activity, "Ana"))
            assertEquals(View.GONE, anaRow.findViewById<View>(R.id.btnPauseContact).visibility)
            assertEquals(View.GONE, anaRow.findViewById<View>(R.id.btnResumeContact).visibility)
            assertEquals(View.GONE, anaRow.findViewById<View>(R.id.tvContactPausedUntil).visibility)

            anaRow.findViewById<SwitchMaterial>(R.id.switchContactBlockingEnabled).performClick()

            assertEquals(View.VISIBLE, anaRow.findViewById<View>(R.id.btnPauseContact).visibility)
            assertEquals(View.GONE, anaRow.findViewById<View>(R.id.btnResumeContact).visibility)
        }
    }

    @Test
    fun collapsedQuotaRowHidesRemainingWhileContactIsPaused() {
        repository.setContactBlockMode(context, "Ana", BlockMode.QUOTA)
        repository.setContactQuotaMinutes(context, "Ana", 10)
        repository.pauseContactFor(context, "Ana", Duration.ofMinutes(15).toMillis())

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val anaRow = layoutContacts(activity).getChildAt(0)
            assertEquals(View.GONE, anaRow.findViewById<View>(R.id.tvCollapsedQuotaRemaining).visibility)

            repository.clearContactPause(activity, "Ana")
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(15))

            assertEquals(View.VISIBLE, anaRow.findViewById<View>(R.id.tvCollapsedQuotaRemaining).visibility)
        }
    }

    @Test
    fun renamePreservesPauseAndDuplicateDoesNotCopyPause() {
        repository.pauseContactFor(context, "Ana", Duration.ofMinutes(15).toMillis())
        val deadline = requireNotNull(repository.getContactPausedUntil(context, "Ana"))

        assertEquals(
            BlockedContactsRepository.DuplicateResult.SUCCESS,
            repository.duplicateContact(context, "Ana", "Copia")
        )
        assertNull(repository.getContactPausedUntil(context, "Copia"))

        assertEquals(
            BlockedContactsRepository.RenameResult.SUCCESS,
            repository.renameContact(context, "Ana", "Ana Nueva")
        )
        assertEquals(deadline, repository.getContactPausedUntil(context, "Ana Nueva"))
        assertNull(repository.getContactPausedUntil(context, "Ana"))
    }

    private fun expandRow(activity: MainActivity, index: Int): View {
        val list = layoutContacts(activity)
        list.getChildAt(index).findViewById<View>(R.id.btnExpandSchedule).performClick()
        return layoutContacts(activity).getChildAt(index)
    }

    private fun chooseContactPause(row: View, contact: String, option: Int, duration: Duration): Long {
        row.findViewById<View>(R.id.btnPauseContact).performClick()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        val beforeChoice = ShadowSystem.currentTimeMillis()
        dialog.listView.performItemClick(null, option, dialog.listView.adapter.getItemId(option))
        val afterChoice = ShadowSystem.currentTimeMillis()
        val deadline = requireNotNull(repository.getContactPausedUntil(context, contact))
        assertTrue(deadline - duration.toMillis() in beforeChoice..afterChoice)
        return deadline
    }

    private fun layoutContacts(activity: MainActivity): RecyclerView {
        shadowOf(Looper.getMainLooper()).idle()
        val list = activity.findViewById<RecyclerView>(R.id.rvContacts)
        list.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(4000, View.MeasureSpec.AT_MOST)
        )
        list.layout(0, 0, list.measuredWidth, list.measuredHeight)
        return list
    }
}
