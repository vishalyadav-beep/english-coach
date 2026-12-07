package com.vishal.englishcoach

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.Executors

class CoachService : AccessibilityService() {

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var overlay: Overlay? = null
    private var pending: Runnable? = null
    private var fieldNode: AccessibilityNodeInfo? = null
    private var lastText = ""
    private var lastChecked = ""
    private var ignoreText: String? = null
    private var requestId = 0

    override fun onServiceConnected() {
        super.onServiceConnected()
        overlay = Overlay(this, object : Overlay.Host {
            override fun currentText(): String = readField() ?: lastText
            override fun applyReplace(newText: String): Boolean = writeField(newText)
        })
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val ov = overlay ?: return
        if (!Prefs.enabled(this)) {
            resetAll()
            return
        }
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val n = fieldNode
                if (n != null && (!n.refresh() || !n.isVisibleToUser)) resetAll()
            }
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> onTextChanged(event, ov)
        }
    }

    private fun onTextChanged(event: AccessibilityEvent, ov: Overlay) {
        if (event.packageName?.toString() == packageName) return
        val node = event.source ?: return
        if (node.isPassword || !node.isEditable) return   // never read password fields
        if (isSensitive(node, event.packageName?.toString().orEmpty())) {
            resetAll()
            return
        }

        val text = if (node.isShowingHintText) "" else node.text?.toString().orEmpty()
        if (text == ignoreText) return                     // change caused by our own Apply
        ignoreText = null

        fieldNode = node
        lastText = text
        pending?.let { main.removeCallbacks(it) }
        ov.invalidateRephrase()

        if (text.trim().length < 6 || text.length > 6000) {
            ov.clear()
            lastChecked = ""
            return
        }
        val job = Runnable { check(text) }
        pending = job
        main.postDelayed(job, 700)                         // wait until you pause typing
    }

    private val sensitiveApps = listOf("paisa", "phonepe", "paytm", "npci", "upi", "bank", "wallet", "razorpay", "bhim")
    private val sensitiveHints = listOf(
        "password", "passcode", "otp", "pin", "cvv", "card", "account number", "upi", "aadhaar", "aadhar", "pan", "ifsc"
    )

    /** Payment apps, number/PIN style fields and fields hinting at card/bank/ID details are never read. */
    private fun isSensitive(node: AccessibilityNodeInfo, pkg: String): Boolean {
        val p = pkg.lowercase()
        if (sensitiveApps.any { p.contains(it) }) return true
        val cls = node.inputType and android.text.InputType.TYPE_MASK_CLASS
        if (cls == android.text.InputType.TYPE_CLASS_NUMBER || cls == android.text.InputType.TYPE_CLASS_PHONE) return true
        val hint = (node.hintText?.toString().orEmpty() + " " + node.contentDescription?.toString().orEmpty()).lowercase()
        return sensitiveHints.any { Regex("\\b" + it + "\\b").containsMatchIn(hint) }
    }

    private fun check(text: String) {
        if (text == lastChecked) return
        lastChecked = text
        val id = ++requestId
        val seg = Checker.segment(text)
        overlay?.showBusy()
        worker.execute {
            val result = runCatching { Checker.check(this, seg) }
            main.post {
                if (id != requestId) return@post
                if (lastText != text) {
                    overlay?.endBusy()
                    return@post
                }
                result
                    .onSuccess { overlay?.show(it.fixes, it.rephrased, seg, it.engine) }
                    .onFailure {
                        lastChecked = ""
                        overlay?.showError(it.message ?: "Something went wrong")
                    }
            }
        }
    }

    private fun resetAll() {
        pending?.let { main.removeCallbacks(it) }
        requestId++
        lastChecked = ""
        fieldNode = null
        overlay?.clear()
    }

    // ---------- reading / writing the text field ----------

    private fun targetNode(): AccessibilityNodeInfo? {
        fieldNode?.let { if (it.refresh() && it.isEditable) return it }
        val f = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (f != null && f.isEditable) {
            fieldNode = f
            return f
        }
        return null
    }

    private fun readField(): String? = targetNode()?.let {
        if (it.isShowingHintText) "" else it.text?.toString().orEmpty()
    }

    private fun writeField(newText: String): Boolean {
        val node = targetNode() ?: return false
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
        }
        val ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (ok) {
            val sel = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, newText.length)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, newText.length)
            }
            node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sel)
            ignoreText = newText
            lastText = newText
            lastChecked = newText
        }
        return ok
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        resetAll()
        super.onDestroy()
    }
}
