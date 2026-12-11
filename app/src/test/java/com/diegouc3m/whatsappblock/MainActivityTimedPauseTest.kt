package com.diegouc3m.whatsappblock

import android.content.ComponentName
import android.os.Looper
import android.provider.Settings
import android.text.format.DateFormat
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.google.android.material.switchmaterial.SwitchMaterial
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
class MainActivityTimedPauseTest {
    @Test
    fun fifteenMinutePauseSurvivesRecreationAndClearsTheVisibleStatusOnExpiry() {
        Robolectric.buildActivity(MainActivity::class.java).use { controller ->
            ConsentStore.grant(controller.get())
            controller.setup()
            val deadline = chooseDuration(controller.get(), 0, Duration.ofMinutes(15))

            controller.recreate()
            val activity = controller.get()
            val switch = activity.findViewById<SwitchMaterial>(R.id.switchPause)
            val until = activity.findViewById<TextView>(R.id.tvPauseUntil)
            assertEquals(deadline, ConsentStore.pauseUntil(activity))
            assertTrue(switch.isChecked)
            assertEquals(View.VISIBLE, until.visibility)
            val time = DateFormat.getTimeFormat(activity).format(Date(deadline))
            assertEquals(activity.getString(R.string.pause_until, time), until.text)

            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(15))

            assertFalse(switch.isChecked)
            assertEquals(View.GONE, until.visibility)
            assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.btnTimedPause).visibility)
        }
    }

    @Test
    fun foregroundPauseUiRefreshesWhenTheServiceClearsExpiryBeforeTheScheduledUiCallback() {
        Robolectric.buildActivity(MainActivity::class.java).use { controller ->
            val activity = controller.get()
            ConsentStore.grant(activity)
            Settings.Secure.putString(
                activity.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                ComponentName(activity, BlockerAccessibilityService::class.java).flattenToString()
            )
            controller.setup()
            chooseDuration(activity, 0, Duration.ofMinutes(15))
            val status = activity.findViewById<TextView>(R.id.tvServiceStatus)
            val switch = activity.findViewById<SwitchMaterial>(R.id.switchPause)
            val until = activity.findViewById<TextView>(R.id.tvPauseUntil)
            assertEquals(activity.getString(R.string.service_status_paused), status.text)
            assertTrue(switch.isChecked)
            assertEquals(View.VISIBLE, until.visibility)

            ConsentStore.setPaused(activity, false)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(15))

            assertEquals(activity.getString(R.string.service_status_active), status.text)
            assertFalse(switch.isChecked)
            assertEquals(View.GONE, until.visibility)
        }
    }

    @Test
    fun oneHourPauseCanBeEndedEarlyWithTheExistingSwitch() {
        Robolectric.buildActivity(MainActivity::class.java).use { controller ->
            ConsentStore.grant(controller.get())
            val activity = controller.setup().get()
            chooseDuration(activity, 1, Duration.ofHours(1))

            activity.findViewById<SwitchMaterial>(R.id.switchPause).performClick()

            assertFalse(ConsentStore.isPaused(activity))
            assertNull(ConsentStore.pauseUntil(activity))
            assertEquals(View.GONE, activity.findViewById<View>(R.id.tvPauseUntil).visibility)
        }
    }

    private fun chooseDuration(activity: MainActivity, option: Int, duration: Duration): Long {
        activity.findViewById<View>(R.id.btnTimedPause).performClick()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        val beforeChoice = ShadowSystem.currentTimeMillis()
        dialog.listView.performItemClick(null, option, dialog.listView.adapter.getItemId(option))
        val afterChoice = ShadowSystem.currentTimeMillis()
        val deadline = requireNotNull(ConsentStore.pauseUntil(activity))
        assertTrue(deadline - duration.toMillis() in beforeChoice..afterChoice)
        return deadline
    }
}
