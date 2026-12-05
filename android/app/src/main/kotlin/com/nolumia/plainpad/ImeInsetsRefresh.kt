package com.nolumia.plainpad

import android.app.Activity
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsAnimation
import io.flutter.embedding.android.FlutterView

/**
 * Hands the Flutter view the window's real insets again after every keyboard
 * animation and whenever the window gets focus back.
 *
 * Works around a Flutter engine bug (flutter/flutter#191156, #196509): the
 * engine's `ImeSyncDeferringInsetsCallback` keeps the insets it saw when a
 * keyboard animation was prepared and re-sends them when the animation ends.
 * When the app goes to the background while the keyboard is still up or
 * moving (home or recent apps with a text field focused), that saved copy can
 * be the keyboard-visible one. Flutter then keeps the keyboard's height as
 * `viewInsets.bottom` with no keyboard on screen, every Scaffold lays its body
 * out that much shorter, and the bottom of every screen stays cut off until
 * the insets change again.
 *
 * Asking for the insets again once the engine is done makes Android dispatch
 * the current state, which the engine passes through as it is no longer
 * animating. When the saved copy was right this changes nothing.
 *
 * Same fix as AutoRule task #1114, which keeps the on-device test
 * (ImeInsetsOnDeviceTest) that reproduces the bug. Remove once the Flutter in
 * use contains flutter/flutter#191453 (not in 3.50.2 stable nor 3.51 beta).
 */
internal class ImeInsetsRefresh private constructor(private val flutterView: View) :
    WindowInsetsAnimation.Callback(DISPATCH_MODE_CONTINUE_ON_SUBTREE) {

    override fun onProgress(
        insets: WindowInsets,
        runningAnimations: MutableList<WindowInsetsAnimation>,
    ): WindowInsets = insets

    override fun onEnd(animation: WindowInsetsAnimation) {
        if (animation.typeMask and WindowInsets.Type.ime() == 0) return
        refresh("ime_animation_end")
    }

    /**
     * Asks Android for the insets again, after the engine has finished with
     * the current dispatch (a parent's callback runs before its children's).
     */
    fun refresh(reason: String) {
        flutterView.post {
            Log.d(TAG, "ime_insets_refresh reason=$reason")
            flutterView.requestApplyInsets()
        }
    }

    companion object {
        private const val TAG = "PlainPad"

        /**
         * Installs on the parent of the activity's Flutter view: the view
         * itself already holds the engine's animation callback, and a view has
         * only one. Works for FlutterActivity and FlutterFragmentActivity alike,
         * so call it once the view exists (the first window focus).
         * Answers null when there is no Flutter view with a parent yet.
         */
        fun install(activity: Activity): ImeInsetsRefresh? {
            val view = findFlutterView(activity.window.decorView)
            val parent = view?.parent as? ViewGroup ?: run {
                Log.w(TAG, "ime_insets_refresh not installed: no Flutter view with a parent")
                return null
            }
            return ImeInsetsRefresh(view).also { parent.setWindowInsetsAnimationCallback(it) }
        }

        private fun findFlutterView(view: View): View? = when (view) {
            is FlutterView -> view
            is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { findFlutterView(view.getChildAt(it)) }
            else -> null
        }
    }
}
