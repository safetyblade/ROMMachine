package com.swordfish.lemuroid.app.shared.input

import android.app.Activity
import android.app.Application
import android.content.pm.ActivityInfo
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.MenuFixtureInputManager
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.MenuFixtureInputManagerGlobal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.InputDeviceBuilder

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    application = Application::class,
    qualifiers = "w400dp-h900dp-mdpi",
    instrumentedPackages = ["com.swordfish.lemuroid.app.mobile.feature.gamemenu"],
    shadows = [MenuFixtureInputManager::class, MenuFixtureInputManagerGlobal::class],
)
class AdaptiveWindowTest {
    @Test fun coldStartTouchAndRestore() {
        val app = RuntimeEnvironment.getApplication()
        val device =
            InputDeviceBuilder.newBuilder().setId(41)
                .setName("Gamesir -Pocket 1").setDescriptor("fixture").setControllerNumber(1)
                .setExternal(true).setSources(InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK).build()
        MenuFixtureInputManager.device = device
        app.registerActivityLifecycleCallbacks(AdaptiveControllers)
        try {
            Robolectric.buildActivity(GuestWindow::class.java).setup().use { lifecycle ->
                val activity = lifecycle.get()
                val decor = activity.window.decorView
                val original = activity.findViewById<FrameLayout>(android.R.id.content)
                val initialOrientation = activity.requestedOrientation
                val surface = View(activity)
                activity.setContentView(surface)

                fun layout(
                    width: Int = 400,
                    height: Int = 900,
                ) {
                    decor.measure(
                        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
                    )
                    decor.layout(0, 0, width, height)
                    decor.viewTreeObserver.dispatchOnPreDraw()
                }
                layout()
                layout()
                assertTrue(AdaptiveControllers.clipped)
                assertEquals(initialOrientation, activity.requestedOrientation)
                assertTrue(surface.height in 500..578)
                // Keep resource metrics in portrait while the actual window rotates.
                repeat(2) { layout(900, 400) }
                assertTrue(!AdaptiveControllers.clipped)
                assertEquals(0, original.paddingBottom)
                assertEquals(original.height, surface.height)
                assertEquals(original.width, surface.width)
                repeat(2) { layout() }
                assertTrue(AdaptiveControllers.clipped)
                assertTrue(surface.height in 500..578)
                val window = activity.window.callback

                fun touch(
                    action: Int,
                    y: Float,
                ) {
                    val event = MotionEvent.obtain(10L, 20L, action, 20f, y, 0)
                    event.source = InputDevice.SOURCE_TOUCHSCREEN
                    window.dispatchTouchEvent(event)
                    event.recycle()
                }
                touch(MotionEvent.ACTION_DOWN, 800f)
                touch(MotionEvent.ACTION_UP, 800f)
                touch(MotionEvent.ACTION_DOWN, 100f)
                touch(MotionEvent.ACTION_MOVE, 780f)
                touch(MotionEvent.ACTION_UP, 780f)
                assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL), activity.contacts)

                activity.contacts.clear()
                touch(MotionEvent.ACTION_DOWN, 800f)
                for (action in listOf(MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP)) {
                    val event =
                        MotionEvent.obtain(
                            10L, 20L, action or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2,
                            Array(2) { MotionEvent.PointerProperties().apply { id = it } },
                            Array(2) { MotionEvent.PointerCoords().apply { y = if (it == 0) 800f else 100f } },
                            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
                        )
                    window.dispatchTouchEvent(event)
                    event.recycle()
                }
                touch(MotionEvent.ACTION_UP, 800f)
                assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP), activity.contacts)
                val dialog = android.app.Dialog(activity)
                dialog.show()
                NativeDialogs.watch(dialog)
                assertTrue(dialog.window?.callback is AdaptiveInput)
                dialog.dismiss()

                fun key(action: Int) {
                    window.dispatchKeyEvent(KeyEvent(0L, 0L, action, 22, 0, 0, 41, 0, 0, InputDevice.SOURCE_GAMEPAD))
                }
                key(0)
                key(0)
                AdaptiveControllers.orientation(activity, ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE)
                assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, activity.requestedOrientation)
                AdaptiveControllers.update(app, emptyList())
                layout()
                assertEquals(listOf(0, 1), activity.keys)
                assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, activity.requestedOrientation)
                assertEquals(0, original.paddingBottom)
                assertTrue(surface.height > 594)
                assertTrue(activity.window.callback === activity)
            }
        } finally {
            MenuFixtureInputManager.device = null
            app.unregisterActivityLifecycleCallbacks(AdaptiveControllers)
        }
    }

    class GuestWindow : Activity(), AdaptiveGuest {
        val contacts = mutableListOf<Int>()
        val keys = mutableListOf<Int>()

        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            contacts += ev.actionMasked
            return true
        }

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            keys += event.action
            return true
        }
    }
}
