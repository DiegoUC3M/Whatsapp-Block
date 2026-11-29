package com.diegouc3m.whatsappblock

import android.content.Context
import android.os.Looper
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
class MainActivityDeleteRuleTest {
    @Test
    fun cancelKeepsRuleAndConfirmDeletesIt() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = BlockedContactsRepository
        val name = "Prueba"
        repository.clearAll(context)
        repository.addContact(context, name)
        repository.setContactBlockingEnabled(context, name, false)
        repository.setContactScheduleEnabled(context, name, true)
        repository.setContactScheduleGroups(
            context, name, listOf(ScheduleGroup(setOf(0), listOf(TimeSlot(9, 0, 12, 0))))
        )
        repository.setContactBlockMode(context, name, BlockMode.QUOTA)
        repository.setContactQuotaMinutes(context, name, 5)
        repository.addContactQuotaUsage(context, name, 1_000)

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val list = activity.findViewById<RecyclerView>(R.id.rvContacts)
            list.measure(
                View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY)
            )
            list.layout(0, 0, 400, 400)
            val deleteButton = list.findViewById<View>(R.id.btnDelete)
            val prefs = context.getSharedPreferences("whatsapp_blocker_prefs", Context.MODE_PRIVATE)
            val originalRule = prefs.all

            deleteButton.performClick()
            val cancelDialog = ShadowDialog.getLatestDialog() as AlertDialog
            assertTrue(cancelDialog.isShowing)
            assertEquals(originalRule, prefs.all)
            cancelDialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()

            assertFalse(cancelDialog.isShowing)
            assertEquals(originalRule, prefs.all)
            assertEquals(View.VISIBLE, list.visibility)

            deleteButton.performClick()
            val confirmDialog = ShadowDialog.getLatestDialog() as AlertDialog
            assertTrue(confirmDialog.isShowing)
            confirmDialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()

            assertFalse(confirmDialog.isShowing)
            assertTrue(repository.getBlockedContacts(context).isEmpty())
            assertTrue(prefs.all.keys.none { it.endsWith(name) })
            assertEquals(View.GONE, list.visibility)
            assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.tvEmpty).visibility)
        }
    }
}
