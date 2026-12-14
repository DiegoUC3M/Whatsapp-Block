package com.diegouc3m.whatsappblock

import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.CompoundButton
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
    fun filtersIgnoringAccentsWithoutChangingSavedNames() {
        val names = setOf("Familia López", "Grupo Jose\u0301", "Trabajo")
        names.forEach { repository.addContact(context, it) }

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val search = activity.findViewById<EditText>(R.id.etRuleSearch)

            search.setText("lopez")
            assertRows(activity, "Familia López")

            search.setText("  JOSE  ")
            assertRows(activity, "Grupo Jose\u0301")

            search.setText("trábajo")
            assertRows(activity, "Trabajo")

            assertEquals(names, repository.getBlockedContacts(context))
        }
    }

    @Test
    fun preservesLettersAndMarksInNonLatinNames() {
        listOf("किरण", "करण", "민수", "민숙").forEach { repository.addContact(context, it) }

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val search = activity.findViewById<EditText>(R.id.etRuleSearch)

            search.setText("किरण")
            assertRows(activity, "किरण")

            search.setText("민수")
            assertRows(activity, "민수")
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

    @Test
    fun filtersBySavedEnabledStatusAndNameTogether() {
        repository.addContact(context, "Familia")
        repository.addContact(context, "Amigos de familia")
        repository.addContact(context, "Trabajo")
        repository.setContactBlockingEnabled(context, "Amigos de familia", false)
        repository.setContactScheduleEnabled(context, "Familia", true)
        repository.addContactScheduleGroup(context, "Familia")

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val search = activity.findViewById<EditText>(R.id.etRuleSearch)
            search.setText("FaMiLiA")
            assertRows(activity, "Amigos de familia", "Familia")

            activity.findViewById<View>(R.id.filterEnabledRules).performClick()
            assertRows(activity, "Familia")

            activity.findViewById<View>(R.id.filterDisabledRules).performClick()
            assertRows(activity, "Amigos de familia")

            search.setText("Trabajo")
            assertRows(activity)
            val empty = activity.findViewById<TextView>(R.id.tvEmpty)
            assertEquals(View.VISIBLE, empty.visibility)
            assertEquals(activity.getString(R.string.no_matching_filtered_rules), empty.text.toString())

            activity.findViewById<View>(R.id.filterAllRules).performClick()
            assertRows(activity, "Trabajo")
            assertEquals("Trabajo", search.text.toString())
        }
    }

    @Test
    fun changingTheRuleSwitchUpdatesTheFilteredList() {
        repository.addContact(context, "Trabajo")

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            activity.findViewById<View>(R.id.filterEnabledRules).performClick()
            val list = activity.findViewById<RecyclerView>(R.id.rvContacts)
            fun layoutList() {
                list.measure(
                    View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1_000, View.MeasureSpec.EXACTLY)
                )
                list.layout(0, 0, 480, 1_000)
            }
            layoutList()
            list.getChildAt(0).findViewById<View>(R.id.btnExpandSchedule).performClick()
            layoutList()
            list.getChildAt(0).findViewById<CompoundButton>(R.id.switchContactBlockingEnabled).performClick()

            assertRows(activity)
            assertEquals(false, repository.isContactBlockingEnabled(context, "Trabajo"))
            activity.findViewById<View>(R.id.filterDisabledRules).performClick()
            assertRows(activity, "Trabajo")
        }
    }

    @Test
    fun recreationKeepsTheEnabledStatusFilterSelected() {
        repository.addContact(context, "Familia")
        repository.addContact(context, "Trabajo")
        repository.setContactBlockingEnabled(context, "Trabajo", false)

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            controller.get().findViewById<View>(R.id.filterDisabledRules).performClick()
            controller.recreate()

            val activity = controller.get()
            assertEquals(true, activity.findViewById<CompoundButton>(R.id.filterDisabledRules).isChecked)
            assertRows(activity, "Trabajo")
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
