package com.diegouc3m.whatsappblock

import android.content.Context
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
class MainActivityRuleExpansionTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun setUp() {
        BlockedContactsRepository.clearAll(context)
        BlockedContactsRepository.addContact(context, "Familia")
        BlockedContactsRepository.addContact(context, "Trabajo")
    }

    @Test
    fun recreationKeepsTheOpenedRuleExpandedAndTheOtherCollapsed() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            contacts(controller.get()).getChildAt(1)
                .findViewById<View>(R.id.btnExpandSchedule).performClick()

            controller.recreate()

            val list = contacts(controller.get())
            assertEquals(View.GONE, list.getChildAt(0).findViewById<View>(R.id.layoutContactSchedule).visibility)
            assertEquals(View.VISIBLE, list.getChildAt(1).findViewById<View>(R.id.layoutContactSchedule).visibility)
        }

        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val list = contacts(controller.get())
            assertEquals(View.GONE, list.getChildAt(1).findViewById<View>(R.id.layoutContactSchedule).visibility)
        }
    }

    private fun contacts(activity: MainActivity): RecyclerView {
        val list = activity.findViewById<RecyclerView>(R.id.rvContacts)
        val width = View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY)
        val height = View.MeasureSpec.makeMeasureSpec(1_000, View.MeasureSpec.EXACTLY)
        list.measure(width, height)
        list.layout(0, 0, 480, 1_000)
        return list
    }
}
