package com.diegouc3m.whatsappblock

import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.diegouc3m.whatsappblock.ui.ContactListAdapter
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
class MainActivityRuleSearchTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val repository = BlockedContactsRepository

    @Before
    fun clearRules() {
        repository.clearAll(context)
    }

    @Test
    fun filtersByPartialNameAndClearRestoresAllRulesInOrder() {
        val names = listOf("Trabajo", "Familia López", "Amigos de familia")
        names.forEach { repository.addContact(context, it) }

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val search = activity.findViewById<EditText>(R.id.etRuleSearch)
            val empty = activity.findViewById<TextView>(R.id.tvEmpty)

            search.requestFocus()
            search.setText("  FaMiLiA  ")
            assertRows(activity, "Amigos de familia", "Familia López")
            assertEquals(View.GONE, empty.visibility)

            search.setText("Vecinos")
            assertRows(activity)
            assertEquals(View.VISIBLE, empty.visibility)
            assertEquals(activity.getString(R.string.no_matching_rules), empty.text.toString())

            activity.findViewById<View>(R.id.ruleSearchInput)
                .findViewById<View>(com.google.android.material.R.id.text_input_end_icon)
                .performClick()
            assertEquals("", search.text.toString())
            assertRows(activity, "Amigos de familia", "Familia López", "Trabajo")
            assertEquals(View.GONE, empty.visibility)
            assertEquals(names.toSet(), repository.getBlockedContacts(context))
        }
    }

    @Test
    fun addingRulesRefreshesTheFilteredListAndDistinguishesTheEmptyStates() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val search = activity.findViewById<EditText>(R.id.etRuleSearch)
            val empty = activity.findViewById<TextView>(R.id.tvEmpty)
            val nameInput = activity.findViewById<EditText>(R.id.etContactName)
            val addButton = activity.findViewById<View>(R.id.btnAdd)

            search.setText("vecinos")
            assertEquals(View.VISIBLE, empty.visibility)
            assertEquals(activity.getString(R.string.no_contacts), empty.text.toString())

            nameInput.setText("Trabajo")
            addButton.performClick()
            assertRows(activity)
            assertEquals(View.VISIBLE, empty.visibility)
            assertEquals(activity.getString(R.string.no_matching_rules), empty.text.toString())

            nameInput.setText("Vecinos del edificio")
            addButton.performClick()
            assertRows(activity, "Vecinos del edificio")
            assertEquals(View.GONE, empty.visibility)
            assertEquals("vecinos", search.text.toString())
        }
    }

    private fun assertRows(activity: MainActivity, vararg expectedNames: String) {
        val adapter = activity.findViewById<RecyclerView>(R.id.rvContacts).adapter as ContactListAdapter
        val expected = expectedNames.toList()
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (adapter.currentList.map { it.name } != expected && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        assertEquals(expected, adapter.currentList.map { it.name })
    }
}
