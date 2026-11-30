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
class MainActivityRenameRuleTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val repository = BlockedContactsRepository
    private val prefs = context.getSharedPreferences("whatsapp_blocker_prefs", Context.MODE_PRIVATE)
    private val name = "Prueba"
    private val groups = listOf(ScheduleGroup(setOf(4), listOf(TimeSlot(22, 0, 6, 0))))

    @Before
    fun setUpRule() {
        repository.clearAll(context)
        repository.addContact(context, name)
        repository.setContactBlockingEnabled(context, name, false)
        repository.setContactScheduleEnabled(context, name, true)
        repository.setContactScheduleGroups(context, name, groups)
        repository.setContactBlockMode(context, name, BlockMode.QUOTA)
        repository.setContactQuotaMinutes(context, name, 5)
        repository.addContactQuotaUsage(context, name, 1_000)
    }

    @Test
    fun saveRenamesRuleAndKeepsSettingsAndCounters() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val dialog = openRenameDialog(controller.get())
            val newName = "Nombre nuevo"
            assertEquals(name, input(dialog).text.toString())
            input(dialog).setText("  $newName  ")
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()

            assertFalse(dialog.isShowing)
            assertEquals(setOf(newName), repository.getBlockedContacts(context))
            assertFalse(repository.isContactBlockingEnabled(context, newName))
            assertTrue(repository.isContactScheduleEnabled(context, newName))
            assertEquals(groups, repository.getContactScheduleGroups(context, newName))
            assertEquals(BlockMode.QUOTA, repository.getContactBlockMode(context, newName))
            assertEquals(5, repository.getContactQuotaMinutes(context, newName))
            assertEquals(1_000L, repository.getContactQuotaUsedMs(context, newName))
            assertEquals(1_000L, repository.getContactDailyUsedMs(context, newName))
            assertTrue(prefs.all.keys.none { it.endsWith(name) })
        }
    }

    @Test
    fun invalidNamesLeaveRuleUnchangedAndShowAnError() {
        repository.addContact(context, "Vecino")
        val originalRules = prefs.all
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val dialog = openRenameDialog(activity)
            val invalidNames = listOf(
                "   " to R.string.error_empty_name,
                "  vECINO  " to R.string.error_duplicate_rule_name,
                "a".repeat(101) to R.string.error_rename_name_too_long
            )
            for ((invalidName, expectedError) in invalidNames) {
                input(dialog).setText(invalidName)
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()

                assertTrue(dialog.isShowing)
                val field = dialog.findViewById<TextInputLayout>(R.id.renameContactInput)!!
                assertEquals(activity.getString(expectedError), field.error?.toString())
                assertEquals(originalRules, prefs.all)

                input(dialog).setText("Nombre nuevo")
                assertNull(field.error)
                assertEquals(originalRules, prefs.all)
            }
        }
    }

    @Test
    fun cancelLeavesRuleUnchanged() {
        val originalRule = prefs.all
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val dialog = openRenameDialog(controller.get())
            input(dialog).setText("Nombre nuevo")
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()

            assertFalse(dialog.isShowing)
            assertEquals(originalRule, prefs.all)
        }
    }

    @Test
    fun renameMovesLegacyAvatarHashesAndMatchingPendingEnrollment() {
        val newName = "Nombre nuevo"
        val hashes = setOf("0123456789abcdef", "fedcba9876543210")
        prefs.edit()
            .putStringSet("contact_avatar_hashes_$name", hashes)
            .putString("pending_avatar_enrollment_contact", name)
            .apply()

        assertEquals(
            BlockedContactsRepository.RenameResult.SUCCESS,
            repository.renameContact(context, name, "  $newName  ")
        )

        assertFalse(prefs.contains("contact_avatar_hashes_$name"))
        assertEquals(hashes, prefs.getStringSet("contact_avatar_hashes_$newName", null))
        assertEquals(newName, prefs.getString("pending_avatar_enrollment_contact", null))
    }

    @Test
    fun renameLeavesPendingEnrollmentForAnotherRuleUnchanged() {
        val otherName = "Vecino"
        repository.addContact(context, otherName)
        prefs.edit().putString("pending_avatar_enrollment_contact", otherName).apply()

        assertEquals(
            BlockedContactsRepository.RenameResult.SUCCESS,
            repository.renameContact(context, name, "Nombre nuevo")
        )

        assertEquals(otherName, prefs.getString("pending_avatar_enrollment_contact", null))
    }

    private fun openRenameDialog(activity: MainActivity): AlertDialog {
        val list = activity.findViewById<RecyclerView>(R.id.rvContacts)
        val size = View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY)
        list.measure(size, size)
        list.layout(0, 0, 400, 400)
        list.findViewById<View>(R.id.btnRename).performClick()
        return ShadowDialog.getLatestDialog() as AlertDialog
    }

    private fun input(dialog: AlertDialog): EditText = dialog.findViewById(R.id.etRenameContact)!!
}
