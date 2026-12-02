package com.diegouc3m.whatsappblock

import android.content.Context
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.textfield.TextInputLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
class MainActivityAddRuleValidationTest {
    @Test
    fun showsSpecificErrorsWithoutSavingAndAllowsCorrectionThroughIme() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = BlockedContactsRepository
        repository.clearAll(context)
        assertTrue(repository.addContact(context, "Familia"))

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val nameInput = activity.findViewById<EditText>(R.id.etContactName)
            val nameField = activity.findViewById<TextInputLayout>(R.id.contactNameInput)
            val addButton = activity.findViewById<View>(R.id.btnAdd)
            val invalidNames = listOf(
                "   " to R.string.error_empty_name,
                "  fAMILIA  " to R.string.error_duplicate_rule_name,
                "a".repeat(101) to R.string.error_rename_name_too_long
            )

            for ((name, error) in invalidNames) {
                nameInput.setText(name)
                assertNull(nameField.error)
                addButton.performClick()
                assertEquals(activity.getString(error), nameField.error?.toString())
                assertEquals(name, nameInput.text.toString())
                assertEquals(setOf("Familia"), repository.getBlockedContacts(context))
            }

            val correctedName = "a".repeat(100)
            nameInput.setText("  $correctedName  ")
            assertNull(nameField.error)
            nameInput.onEditorAction(EditorInfo.IME_ACTION_DONE)
            assertNull(nameField.error)
            assertEquals("", nameInput.text.toString())
            assertEquals(setOf("Familia", correctedName), repository.getBlockedContacts(context))
        }
    }
}
