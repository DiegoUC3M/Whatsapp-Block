package com.diegouc3m.whatsappblock

import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.textfield.TextInputLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class MainActivityDuplicateRuleTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val repository = BlockedContactsRepository
    private val source = "Prueba"
    private val groups = listOf(
        ScheduleGroup(setOf(4), listOf(TimeSlot(22, 0, 6, 0))),
        ScheduleGroup(setOf(0, 1), listOf(TimeSlot(12, 30, 13, 0)))
    )

    @Before
    fun setUpRule() {
        repository.clearAll(context)
        repository.addContact(context, source)
        repository.setContactBlockingEnabled(context, source, false)
        repository.setContactScheduleEnabled(context, source, true)
        repository.setContactScheduleGroups(context, source, groups)
        repository.setContactBlockMode(context, source, BlockMode.QUOTA)
        repository.setContactQuotaMinutes(context, source, 12)
        repository.addContactQuotaUsage(context, source, 1_000)
    }

    @Test
    fun copyPreservesSettingsButNotUsageAndCanBeEditedIndependently() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val dialog = openDuplicateDialog(controller.get())
            val target = "Otro chat"
            val name = dialog.findViewById<EditText>(R.id.etRenameContact)!!
            assertEquals("", name.text.toString())
            name.setText("  $target  ")
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()

            assertFalse(dialog.isShowing)
            assertEquals(setOf(source, target), repository.getBlockedContacts(context))
            assertFalse(repository.isContactBlockingEnabled(context, target))
            assertTrue(repository.isContactScheduleEnabled(context, target))
            assertEquals(groups, repository.getContactScheduleGroups(context, target))
            assertEquals(BlockMode.QUOTA, repository.getContactBlockMode(context, target))
            assertEquals(12, repository.getContactQuotaMinutes(context, target))
            assertEquals(0L, repository.getContactQuotaUsedMs(context, target))
            assertEquals(0L, repository.getContactDailyUsedMs(context, target))
            assertEquals(1_000L, repository.getContactQuotaUsedMs(context, source))
            assertEquals(1_000L, repository.getContactDailyUsedMs(context, source))

            repository.removeContactScheduleGroup(context, target, 0)
            assertEquals(groups.drop(1), repository.getContactScheduleGroups(context, target))
            assertEquals(groups, repository.getContactScheduleGroups(context, source))
        }
    }

    @Test
    fun invalidNamesCannotOverwriteRulesAndCancelDoesNotCreateOne() {
        repository.addContact(context, "Vecino")
        val prefs = context.getSharedPreferences("whatsapp_blocker_prefs", Context.MODE_PRIVATE)
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val originalRules = prefs.all
            val dialog = openDuplicateDialog(activity)
            val name = dialog.findViewById<EditText>(R.id.etRenameContact)!!
            val field = dialog.findViewById<TextInputLayout>(R.id.renameContactInput)!!
            val invalidNames = listOf(
                "  " to R.string.error_empty_name,
                "  pRUEBA  " to R.string.error_duplicate_rule_name,
                "  vECINO  " to R.string.error_duplicate_rule_name,
                "a".repeat(101) to R.string.error_rename_name_too_long
            )
            for ((invalidName, error) in invalidNames) {
                name.setText(invalidName)
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
                assertTrue(dialog.isShowing)
                assertEquals(activity.getString(error), field.error?.toString())
                assertEquals(originalRules, prefs.all)
            }

            name.setText("Otro chat")
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(dialog.isShowing)
            assertEquals(originalRules, prefs.all)
        }
    }

    private fun openDuplicateDialog(activity: MainActivity): AlertDialog {
        layoutContacts(activity).findViewById<View>(R.id.btnExpandSchedule).performClick()
        val copy = layoutContacts(activity).findViewById<View>(R.id.btnDuplicateRule)
        assertTrue(copy.isShown)
        copy.performClick()
        return ShadowDialog.getLatestDialog() as AlertDialog
    }

    private fun layoutContacts(activity: MainActivity): RecyclerView {
        val list = activity.findViewById<RecyclerView>(R.id.rvContacts)
        val size = View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY)
        list.measure(size, size)
        list.layout(0, 0, 600, 600)
        return list
    }
}
