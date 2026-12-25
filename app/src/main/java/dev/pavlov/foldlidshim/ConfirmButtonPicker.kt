package dev.pavlov.foldlidshim

object ConfirmButtonPicker {
    data class Node(val className: String, val text: String?, val viewId: String?, val clickable: Boolean)

    fun isRearDisplay(nodes: List<Node>): Boolean = nodes.any {
        it.viewId == "com.android.systemui:id/rear_display_title_text_view" ||
            it.className.contains("RearDisplayEducation") ||
            it.text?.trim() in listOf("Переключиться на другой экран?", "Switch screens?")
    }

    /**
     * On a device that the system sees folded the dialog only asks to unfold it: its single
     * button is the negative one and there is nothing to confirm.
     */
    fun pickUnfoldCancel(nodes: List<Node>): Int? {
        if (nodes.none { it.viewId == "com.android.systemui:id/rear_display_title_text_view" }) return null
        if (nodes.any { it.viewId == "android:id/button1" }) return null
        val buttons = nodes.indices.filter {
            (nodes[it].className == "android.widget.Button" || nodes[it].clickable) &&
                !nodes[it].text.isNullOrBlank()
        }
        return buttons.singleOrNull()?.takeIf { nodes[it].viewId == "android:id/button2" }
    }

    fun pick(nodes: List<Node>): Int? {
        if (!isRearDisplay(nodes) || pickUnfoldCancel(nodes) != null) return null
        nodes.indexOfFirst { it.viewId == "android:id/button1" }.takeIf { it >= 0 }?.let { return it }
        return nodes.indexOfLast {
            val text = it.text?.trim().orEmpty()
            (it.className == "android.widget.Button" || it.clickable) && text.isNotEmpty() &&
                it.viewId != "android:id/button2" &&
                !text.equals("Отмена", ignoreCase = true) && !text.equals("Cancel", ignoreCase = true)
        }.takeIf { it >= 0 }
    }
}
