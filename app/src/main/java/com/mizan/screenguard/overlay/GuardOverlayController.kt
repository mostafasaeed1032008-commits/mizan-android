package com.mizan.screenguard.overlay

import android.accessibilityservice.AccessibilityService
import android.content.res.ColorStateList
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
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import com.mizan.screenguard.guard.GuardEngine

data class BlockScreenContent(
    val appName: String,
    val reason: String,
    val usedSeconds: Long,
    val limitMinutes: Int,
    val friendName: String,
    val ownerName: String
)

class GuardOverlayController(private val service: AccessibilityService) {
    private val windowManager = service.getSystemService(WindowManager::class.java)
    private var overlay: View? = null

    fun isShowing(): Boolean = overlay != null

    fun showBlock(
        content: BlockScreenContent,
        onReturn: () -> Unit,
        onRequestException: () -> Unit
    ) {
        val root = FrameLayout(service).apply {
            setBackgroundColor(Color.rgb(8, 12, 18))
            isClickable = true
            isFocusable = true
        }
        val scroll = ScrollView(service).apply { isFillViewport = true }
        val outer = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 40, 28, 32)
        }
        val panel = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(24, 30, 24, 24)
            background = GradientDrawable().apply {
                setColor(Color.rgb(17, 24, 39))
                cornerRadius = 36f
                setStroke(2, Color.rgb(245, 158, 11))
            }
        }

        panel.addView(text("🛡️", 54, Color.rgb(245, 158, 11), bold = true))
        panel.addView(text("وقفة محاسبة", 27, Color.WHITE, bold = true))
        panel.addView(text("التطبيق: ${content.appName}", 17, Color.rgb(245, 158, 11), bold = false))
        panel.addView(text(content.reason, 17, Color.rgb(203, 213, 225)))
        panel.addView(divider())
        panel.addView(
            text(
                "استهلكت اليوم ${GuardEngine.formatClock(content.usedSeconds)} " +
                    "من ${GuardEngine.formatMinutes(content.limitMinutes)}",
                16,
                Color.WHITE,
                bold = true
            )
        )

        val max = (content.limitMinutes.coerceAtLeast(0) * 60).coerceAtLeast(1)
        val progress = ProgressBar(service, null, android.R.attr.progressBarStyleHorizontal).apply {
            this.max = max
            this.progress = content.usedSeconds.coerceIn(0L, max.toLong()).toInt()
            progressTintList = ColorStateList.valueOf(Color.rgb(245, 158, 11))
            progressBackgroundTintList = ColorStateList.valueOf(Color.rgb(51, 65, 85))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 12
                bottomMargin = 14
            }
        }
        panel.addView(progress)
        panel.addView(
            text(
                "صديقك ${content.friendName} شريكك في هذا القرار، وستصله التنبيهات والتقارير.",
                13,
                Color.rgb(148, 163, 184)
            )
        )
        panel.addView(
            primaryButton("رجعت — أغلق التطبيق", Color.rgb(16, 185, 129)) {
                dismiss()
                onReturn()
            }
        )
        panel.addView(
            secondaryButton("طلب استثناء من ${content.friendName}", Color.rgb(245, 158, 11)) {
                dismiss()
                onRequestException()
            }
        )
        panel.addView(
            text("أي استثناء يحتاج كود موافقة يرسله صديقك. لا يوجد تجاوز سريع.", 12, Color.rgb(148, 163, 184))
        )

        outer.addView(
            panel,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        scroll.addView(outer)
        root.addView(
            scroll,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        show(root)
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
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_DIM_BEHIND,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
            dimAmount = 0.4f
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
        }
        view.isFocusableInTouchMode = true
        view.requestFocus()
        view.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_UP &&
                (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_APP_SWITCH)
            ) {
                true
            } else {
                keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_APP_SWITCH
            }
        }
        try {
            windowManager.addView(view, params)
            overlay = view
        } catch (error: RuntimeException) {
            Log.e(TAG, "Could not display focus overlay", error)
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        }
    }

    private fun divider() = View(service).apply {
        setBackgroundColor(Color.rgb(51, 65, 85))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            1
        ).apply {
            topMargin = 18
            bottomMargin = 18
        }
    }

    private fun text(label: String, size: Int, color: Int, bold: Boolean = false) =
        TextView(service).apply {
            text = label
            textSize = size.toFloat()
            setTextColor(color)
            gravity = Gravity.CENTER
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setPadding(4, 8, 4, 10)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

    private fun primaryButton(label: String, color: Int, action: () -> Unit) =
        Button(service).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 16f
            isAllCaps = false
            setTypeface(typeface, Typeface.BOLD)
            stateListAnimator = null
            background = GradientDrawable().apply {
                setColor(color)
                cornerRadius = 18f
            }
            setOnClickListener { action() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                56.dp()
            ).apply { topMargin = 18 }
        }

    private fun secondaryButton(label: String, color: Int, action: () -> Unit) =
        Button(service).apply {
            text = label
            setTextColor(color)
            textSize = 15f
            isAllCaps = false
            stateListAnimator = null
            background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                cornerRadius = 18f
                setStroke(2, color)
            }
            setOnClickListener { action() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                52.dp()
            ).apply { topMargin = 10 }
        }

    private fun Int.dp(): Int =
        (this * service.resources.displayMetrics.density).toInt()

    companion object {
        private const val TAG = "MizanGuardOverlay"
    }
}
