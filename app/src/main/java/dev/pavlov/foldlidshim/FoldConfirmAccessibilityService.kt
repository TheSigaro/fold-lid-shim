package dev.pavlov.foldlidshim

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo

class FoldConfirmAccessibilityService : AccessibilityService() {
    private var clickedDialog: Pair<Long, Int>? = null
    // The cancel button of an unfold prompt that was seen before the system reported CLOSED.
    private var waitingPrompt: Triple<AccessibilityNodeInfo, Long, Int>? = null
    // State callbacks arrive on the main thread, as accessibility events do.
    private val stateListener: (Int?) -> Unit = { state ->
        val prompt = waitingPrompt
        // A prompt whose window is gone is forgotten, a click that failed is tried again.
        if (state == 0 && prompt != null && (!prompt.first.refresh() ||
                decline(prompt.first, prompt.second, prompt.third))) waitingPrompt = null
    }

    private fun allowed(): Boolean = ShimState.serviceRunning && Prefs.isEnabled(this) &&
        ShimState.directConfirmationPending

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!allowed()) return
        if (event?.packageName?.toString() != SYSTEM_UI) return
        val generation = ShimState.directRequestGeneration
        val source = event.source ?: rootInActiveWindow ?: return
        // An event source may be a changed child. Ascend to its window root.
        var root = source
        while (true) {
            val parent = root.parent ?: break
            root = parent
        }
        if (root.packageName?.toString() != SYSTEM_UI) return
        val title = root.findAccessibilityNodeInfosByViewId("com.android.systemui:id/rear_display_title_text_view")
            .firstOrNull { it.packageName?.toString() == SYSTEM_UI }
        val button = if (title != null) root.findAccessibilityNodeInfosByViewId("android:id/button1")
            .firstOrNull { it.packageName?.toString() == SYSTEM_UI } else null
        if (button != null) {
            click(button, generation, root.windowId)
            return
        }
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        fun visit(node: AccessibilityNodeInfo) {
            // Never inspect embedded content belonging to a different package.
            if (node.packageName?.toString() != SYSTEM_UI) return
            nodes.add(node)
            for (i in 0 until node.childCount) node.getChild(i)?.let { visit(it) }
        }
        visit(root)
        val descriptions = nodes.map {
            ConfirmButtonPicker.Node(it.className?.toString().orEmpty(), it.text?.toString(),
                it.viewIdResourceName, it.isClickable)
        }
        if (!ConfirmButtonPicker.isRearDisplay(descriptions)) return
        if (!loggedDialog) {
            loggedDialog = true
            Log.i(Config.TAG, "Rear display dialog: " + descriptions.joinToString("\n") {
                "className=${it.className} viewIdResourceName=${it.viewId} text=${it.text}"
            })
        }
        val cancel = ConfirmButtonPicker.pickUnfoldCancel(descriptions)
        if (cancel != null) {
            // Declined only when CLOSED is already there: the cancel then loses nothing.
            val state = ShimState.directCurrentState
            if (state == 0) decline(nodes[cancel], generation, root.windowId)
            else if (waitingPrompt?.let { it.second == generation && it.third == root.windowId } != true) {
                // The prompt can come ahead of the state that explains it.
                waitingPrompt = Triple(nodes[cancel], generation, root.windowId)
                Timeline.event("rear display dialog asks to unfold, system state=$state: " +
                    "left alone generation=$generation")
            }
            return
        }
        val index = ConfirmButtonPicker.pick(descriptions) ?: return
        click(nodes[index], generation, root.windowId)
    }

    /**
     * The system sees the device folded: the request would wait for the unfold and switch
     * the screen back to the cover one right then.
     */
    private fun decline(button: AccessibilityNodeInfo, generation: Long, windowId: Int): Boolean {
        val key = generation to windowId
        if (clickedDialog == key) return true
        if (!allowed() || generation != ShimState.directRequestGeneration) return true
        Timeline.event("rear display dialog asks to unfold generation=$generation window=$windowId")
        // False only when the click itself failed and is worth another try.
        if (!button.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return false
        clickedDialog = key
        waitingPrompt = null
        ShimState.directUnfoldPromptGeneration = generation
        Timeline.event("rear display cancel click generation=$generation")
        return true
    }

    private fun click(button: AccessibilityNodeInfo, generation: Long, windowId: Int) {
        val key = generation to windowId
        if (clickedDialog == key) return
        if (!allowed() || generation != ShimState.directRequestGeneration) return
        Timeline.event("rear display dialog seen generation=$generation window=$windowId")
        if (button.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            clickedDialog = key
            // A dialog that was confirmed is no unfold prompt whatever it looked like before.
            waitingPrompt = null
            Timeline.event("rear display confirm click generation=$generation")
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        ShimState.addStateListener(stateListener)
        Timeline.event("accessibility connected")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (instance === this) instance = null
        ShimState.removeStateListener(stateListener)
        Timeline.event("accessibility unbound")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        ShimState.removeStateListener(stateListener)
        Timeline.event("accessibility destroyed")
        super.onDestroy()
    }

    override fun onInterrupt() = Unit

    companion object {
        @Volatile private var instance: FoldConfirmAccessibilityService? = null

        fun lockScreen(): Boolean = try {
            instance?.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) == true
        } catch (_: Exception) {
            false
        }

        private var loggedDialog = false
        private const val SYSTEM_UI = "com.android.systemui"

        fun isEnabled(context: Context): Boolean {
            val manager = context.getSystemService(AccessibilityManager::class.java) ?: return false
            val component = ComponentName(context, FoldConfirmAccessibilityService::class.java)
            return manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any {
                val service = it.resolveInfo.serviceInfo
                ComponentName(service.packageName, service.name) == component
            }
        }
    }
}
