package org.satark.satark_mobile

import android.accessibilityservice.AccessibilityButtonController
import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.view.accessibility.AccessibilityEvent

class ReviewShortcut : AccessibilityService() {
    companion object {
        var stopClip: (() -> Unit)? = null
    }

    override fun onServiceConnected() {
        if (Build.VERSION.SDK_INT < 26) return
        accessibilityButtonController.registerAccessibilityButtonCallback(
            object : AccessibilityButtonController.AccessibilityButtonCallback() {
                override fun onClicked(controller: AccessibilityButtonController) {
                    stopClip?.invoke()
                }
            }
        )
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
}
