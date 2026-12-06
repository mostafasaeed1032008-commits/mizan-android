package com.mizan.screenguard.overlay

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class GuardOverlayController(private val service: AccessibilityService) {
    private val windowManager = service.getSystemService(WindowManager::class.java)
    private var overlay: View? = null

    fun showBlock(reason: String, onReturn: () -> Unit) {
        val panel = panel()
        panel.addView(text("وقت تركيز", 26, Color.rgb(245, 158, 11), true))
        panel.addView(text(reason, 18, Color.WHITE))
        panel.addView(button("ارجع للتركيز", Color.rgb(16, 185, 129), onReturn))
        show(panel)
    }

    fun showIntent(
        appName: String,
        remainingDailySeconds: Int?,
        sessionLimitMinutes: Int?,
        onQuickPass: () -> Unit,
        onUseAllowance: () -> Unit,
        onReturn: () -> Unit
    ) {
        val panel = panel()
        panel.addView(text("لحظة قبل فتح $appName", 24, Color.rgb(16, 185, 129), true))
        panel.addView(
            text(
                remainingDailySeconds?.let { "المتبقي اليوم: ${it / 60} دقيقة" }
                    ?: "لا يوجد حد يومي محدد",
                16,
                Color.LTGRAY
            )
        )
        panel.addView(button("مهمة سريعة — دقيقتان", Color.rgb(245, 158, 11), onQuickPass))
        val browseLabel = sessionLimitMinutes?.let { "تصفح من رصيدي — $it دقائق" }
            ?: "تصفح ضمن رصيدي اليومي"
        panel.addView(button(browseLabel, Color.rgb(16, 185, 129), onUseAllowance))
        panel.addView(button("مش وقته — ارجع", Color.rgb(55, 65, 81), onReturn))
        show(panel)
    }

    fun dismiss() {
        overlay?.let {
            runCatching { windowManager.removeView(it) }
                .onFailure { error -> Log.e(TAG, "Could not remove focus overlay", error) }
        }
        overlay = null
    }

    private fun show(view: View) {
        dismiss()
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_DIM_BEHIND,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
            dimAmount = 0.86f
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
        }
        view.isFocusableInTouchMode = true
        view.requestFocus()
        view.setOnKeyListener { _, keyCode, event ->
            keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP
        }
        try {
            windowManager.addView(view, params)
            overlay = view
        } catch (error: RuntimeException) {
            Log.e(TAG, "Could not display focus overlay", error)
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        }
    }

    private fun panel() = LinearLayout(service).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setPadding(32, 40, 32, 40)
        background = GradientDrawable().apply {
            setColor(Color.rgb(11, 15, 23))
            cornerRadius = 32f
            setStroke(2, Color.rgb(16, 185, 129))
        }
    }

    private fun text(label: String, size: Int, color: Int, bold: Boolean = false) =
        TextView(service).apply {
            text = label
            textSize = size.toFloat()
            setTextColor(color)
            gravity = Gravity.CENTER
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setPadding(4, 10, 4, 14)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

    private fun button(label: String, color: Int, action: () -> Unit) =
        Button(service).apply {
            text = label
            setTextColor(Color.WHITE)
            backgroundTintList = android.content.res.ColorStateList.valueOf(color)
            isAllCaps = false
            setOnClickListener {
                dismiss()
                action()
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 6
                bottomMargin = 6
            }
        }

    companion object {
        private const val TAG = "MizanGuardOverlay"
    }
}
