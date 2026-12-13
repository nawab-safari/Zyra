package com.safari.zyra.assistant.service

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.service.voice.VoiceInteractionSession
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Compact system-owned translucent assistant sheet shown on long-press Home/Power
 * when Zyra is set as the default digital assistant.
 */
class ZyraVoiceInteractionSession(context: android.content.Context) : VoiceInteractionSession(context) {
    override fun onCreateContentView(): View {
        val density = context.resources.displayMetrics.density
        val dp = { value: Int -> (value * density).toInt() }

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(18), dp(20), dp(18))
            background = GradientDrawable().apply {
                setColor(Color.argb(235, 14, 18, 32))
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), Color.argb(145, 0, 229, 255))
            }
            elevation = dp(12).toFloat()
        }

        root.addView(TextView(context).apply {
            text = "ZYRA"
            textSize = 20f
            setTextColor(Color.rgb(234, 240, 255))
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.14f
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-1, -2))

        root.addView(TextView(context).apply {
            text = "Quick assistant by Safari"
            textSize = 13f
            setTextColor(Color.rgb(155, 167, 194))
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(14))
        }, LinearLayout.LayoutParams(-1, -2))

        fun actionButton(label: String, fillColor: Int, textColor: Int, onClick: () -> Unit): Button =
            Button(context).apply {
                text = label
                isAllCaps = false
                setTextColor(textColor)
                background = GradientDrawable().apply {
                    setColor(fillColor)
                    cornerRadius = dp(16).toFloat()
                    setStroke(dp(1), Color.argb(110, 0, 229, 255))
                }
                setPadding(dp(12), dp(10), dp(12), dp(10))
                setOnClickListener { onClick() }
            }

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val talkBtn = actionButton("Talk to Zyra", Color.rgb(0, 229, 255), Color.rgb(5, 6, 10)) {
            launchZyra { putExtra(ZyraAssistantService.EXTRA_OPEN_VOICE, true) }
        }
        val briefBtn = actionButton("Daily briefing", Color.rgb(21, 29, 48), Color.rgb(234, 240, 255)) {
            launchZyra { putExtra(ZyraAssistantService.EXTRA_PROMPT, "Daily briefing") }
        }
        row.addView(talkBtn, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
        row.addView(briefBtn, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(row, LinearLayout.LayoutParams(-1, -2))

        val bottomRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        }
        val openBtn = actionButton("Open chat", Color.rgb(21, 29, 48), Color.rgb(0, 229, 255)) {
            launchZyra {}
        }
        val closeBtn = actionButton("Close", Color.TRANSPARENT, Color.rgb(155, 167, 194)) {
            hide()
        }
        bottomRow.addView(openBtn, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
        bottomRow.addView(closeBtn, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(bottomRow, LinearLayout.LayoutParams(-1, -2))

        return root
    }

    private fun launchZyra(configure: Intent.() -> Unit) {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            ?.apply(configure)
        if (launch != null) {
            runCatching { context.startActivity(launch) }
        }
        hide()
    }
}
