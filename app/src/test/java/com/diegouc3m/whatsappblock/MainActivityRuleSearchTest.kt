package com.diegouc3m.whatsappblock

import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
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
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
class MainActivityRuleSearchTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val repository = BlockedContactsRepository

    @Before
    fun clearRules() {
        repository.clearAll(context)
        ConsentStore.revoke(context)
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

    @Test
    fun filtersByCurrentlyBlockedRulesAcrossModesAndSearch() {
        val allDays = (0 until ScheduleGroup.DAY_COUNT).toSet()
        repository.addContact(context, "1-Permanente")
        repository.addContact(context, "2-HorarioActivo")
        repository.setContactScheduleEnabled(context, "2-HorarioActivo", true)
        repository.setContactScheduleGroups(context, "2-HorarioActivo", listOf(ScheduleGroup(allDays, emptyList())))

        repository.addContact(context, "3-HorarioLibre")
        repository.setContactScheduleEnabled(context, "3-HorarioLibre", true)
        repository.addContactScheduleGroup(context, "3-HorarioLibre")

        repository.addContact(context, "4-CuotaAgotada")
        repository.setContactBlockMode(context, "4-CuotaAgotada", BlockMode.QUOTA)
        repository.setContactQuotaMinutes(context, "4-CuotaAgotada", 1)
        repository.addContactQuotaUsage(context, "4-CuotaAgotada", 60_000L)

        repository.addContact(context, "5-CuotaDisponible")
        repository.setContactBlockMode(context, "5-CuotaDisponible", BlockMode.QUOTA)
        repository.setContactQuotaMinutes(context, "5-CuotaDisponible", 5)

        repository.addContact(context, "6-Pausado")
        repository.pauseContactFor(context, "6-Pausado", TimeUnit.MINUTES.toMillis(15))

        repository.addContact(context, "7-Desactivado")
        repository.setContactBlockingEnabled(context, "7-Desactivado", false)

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val search = activity.findViewById<EditText>(R.id.etRuleSearch)
            val empty = activity.findViewById<TextView>(R.id.tvEmpty)

            activity.findViewById<View>(R.id.filterBlockedNowRules).performClick()
            assertRows(activity, "1-Permanente", "2-HorarioActivo", "4-CuotaAgotada")
            assertEquals(View.GONE, empty.visibility)

            search.setText("cuota")
            assertRows(activity, "4-CuotaAgotada")

            search.setText("libre")
            assertRows(activity)
            assertEquals(View.VISIBLE, empty.visibility)
            assertEquals(activity.getString(R.string.no_matching_filtered_rules), empty.text.toString())

            search.setText("")
            controller.recreate()
            val recreated = controller.get()
            assertEquals(true, recreated.findViewById<CompoundButton>(R.id.filterBlockedNowRules).isChecked)
            assertRows(recreated, "1-Permanente", "2-HorarioActivo", "4-CuotaAgotada")
        }
    }

    @Test
    fun blockedNowFilterUpdatesOnGlobalPauseContactPauseAndQuotaExhaustion() {
        ConsentStore.grant(context)
        repository.addContact(context, "Cuota")
        repository.setContactBlockMode(context, "Cuota", BlockMode.QUOTA)
        repository.setContactQuotaMinutes(context, "Cuota", 1)
        repository.addContact(context, "Trabajo")

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val empty = activity.findViewById<TextView>(R.id.tvEmpty)
            val list = activity.findViewById<RecyclerView>(R.id.rvContacts)
            fun layoutList() {
                list.measure(
                    View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1_000, View.MeasureSpec.EXACTLY)
                )
                list.layout(0, 0, 480, 1_000)
            }

            activity.findViewById<View>(R.id.filterBlockedNowRules).performClick()
            assertRows(activity, "Trabajo")

            // Global pause hides all blocked-now chats and shows the specific empty state.
            activity.findViewById<View>(R.id.switchPause).performClick()
            assertRows(activity)
            assertEquals(View.VISIBLE, empty.visibility)
            assertEquals(activity.getString(R.string.no_blocked_now_rules), empty.text.toString())

            // Unpausing restores them.
            activity.findViewById<View>(R.id.switchPause).performClick()
            assertRows(activity, "Trabajo")

            // Exhausting quota brings the chat into the blocked-now list on summary tick.
            repository.addContactQuotaUsage(context, "Cuota", 60_000L)
            shadowOf(Looper.getMainLooper()).idleFor(15, TimeUnit.SECONDS)
            assertRows(activity, "Cuota", "Trabajo")

            // Pausing an individual chat removes it from the blocked-now list immediately.
            layoutList()
            list.getChildAt(1).findViewById<View>(R.id.btnExpandSchedule).performClick()
            layoutList()
            list.getChildAt(1).findViewById<View>(R.id.btnPauseContact).performClick()
            val pauseDialog = ShadowDialog.getLatestDialog() as AlertDialog
            pauseDialog.listView.performItemClick(pauseDialog.listView.getChildAt(0), 0, 0L)
            shadowOf(Looper.getMainLooper()).idle()
            assertRows(activity, "Cuota")
        }
    }

    @Test
    fun blockedNowFilterKeepsExpandedRuleVisibleWhileConfiguringFirstScheduleGroup() {
        repository.addContact(context, "Familia")
        repository.addContact(context, "Trabajo")

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val list = activity.findViewById<RecyclerView>(R.id.rvContacts)
            fun layoutList() {
                list.measure(
                    View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(2_000, View.MeasureSpec.EXACTLY)
                )
                list.layout(0, 0, 480, 2_000)
            }

            activity.findViewById<View>(R.id.filterBlockedNowRules).performClick()
            assertRows(activity, "Familia", "Trabajo")

            // Expand both rules and start configuring Trabajo's first empty schedule group.
            layoutList()
            list.getChildAt(0).findViewById<View>(R.id.btnExpandSchedule).performClick()
            list.getChildAt(1).findViewById<View>(R.id.btnExpandSchedule).performClick()
            layoutList()
            val trabajoRow = list.getChildAt(1)
            trabajoRow.findViewById<View>(R.id.switchContactSchedule).performClick()
            trabajoRow.findViewById<View>(R.id.btnAddContactGroup).performClick()

            // Stays visible while configuring days, even across a background summary tick
            // or when collapsing another rule.
            assertRows(activity, "Familia", "Trabajo")
            shadowOf(Looper.getMainLooper()).idleFor(15, TimeUnit.SECONDS)
            assertRows(activity, "Familia", "Trabajo")

            layoutList()
            list.getChildAt(0).findViewById<View>(R.id.btnExpandSchedule).performClick()
            assertRows(activity, "Familia", "Trabajo")

            // Collapsing the unblocked rule removes only that rule from the blocked-now list.
            layoutList()
            list.getChildAt(1).findViewById<View>(R.id.btnExpandSchedule).performClick()
            assertRows(activity, "Familia")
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
