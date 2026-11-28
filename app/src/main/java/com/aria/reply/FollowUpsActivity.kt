package com.aria.reply

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The Follow-ups page: a separate screen in its own file, opened only from the
 * Home "Follow-ups" card. Tasks are listed newest first (by the date they were made).
 */
class FollowUpsActivity : Activity() {
    private lateinit var store: AriaStore
    private var scroller: ScrollView? = null

    private val bg         = Color.rgb(8, 17, 14)
    private val surface    = Color.rgb(14, 28, 23)
    private val surface2   = Color.rgb(19, 38, 31)
    private val surfaceGreen = Color.rgb(15, 48, 37)
    private val muted      = Color.rgb(136, 164, 152)
    private val sage       = Color.rgb(32, 232, 137)
    private val gold       = Color.rgb(226, 180, 90)
    private val terracotta = Color.rgb(236, 112, 100)
    private val ink        = Color.rgb(232, 245, 238)
    private val border     = Color.rgb(27, 52, 43)
    private val testNames  = setOf("testuser", "aria test contact", "aria test contact")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = AriaStore(this)
        render()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun tv(text: String, size: Float, color: Int) =
        TextView(this).apply { this.text = text; textSize = size; setTextColor(color); includeFontPadding = false }

    private fun box(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat(); setStroke(dp(1), border)
    }

    private fun render() {
        val keepY = scroller?.scrollY ?: 0
        val l = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(24)); setBackgroundColor(bg)
        }

        // header: back arrow + centred title
        val top = FrameLayout(this)
        top.addView(ImageButton(this).apply {
            setImageResource(R.drawable.ic_back); setColorFilter(ink)
            setBackgroundColor(Color.TRANSPARENT); setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener { finish() }
        }, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.START or Gravity.CENTER_VERTICAL))
        top.addView(tv("Follow-ups", 18f, ink).apply { typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER },
            FrameLayout.LayoutParams(-2, dp(40), Gravity.CENTER))
        l.addView(top, LinearLayout.LayoutParams(-1, dp(44)))
        l.addView(tv("What Aria promised to do. Newest first.", 13f, muted).apply { setPadding(dp(2), dp(4), 0, dp(10)) })

        val all = store.followUps()
        val pending = all.filter { !it.done }.sortedByDescending { it.createdAt }
        val done = all.filter { it.done }.sortedByDescending { it.createdAt }

        if (all.isEmpty()) {
            l.addView(note("None yet", "Aria hasn't made any commitments yet.", surface))
        } else {
            if (pending.isEmpty()) {
                l.addView(note("All caught up", "No pending follow-ups.", surfaceGreen))
            } else {
                l.addView(section("Pending (${pending.size})"))
                l.addView(group(pending.map { row(it) }))
                l.addView(tv("Tap ○ to mark a follow-up done.", 11f, muted).apply { setPadding(dp(2), dp(6), 0, 0) })
            }
            if (done.isNotEmpty()) {
                l.addView(section("Done (${done.size})"))
                l.addView(group(done.take(10).map { row(it) }))
                l.addView(tv("Clear completed", 14f, terracotta).apply {
                    typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
                    background = box(surface2, 14)
                    layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { setMargins(0, dp(10), 0, 0) }
                    setOnClickListener {
                        store.clearDoneFollowUps(); FollowUpNotifier.refresh(this@FollowUpsActivity)
                        Toast.makeText(this@FollowUpsActivity, "Cleared", Toast.LENGTH_SHORT).show(); render()
                    }
                })
            }
        }

        val sv = ScrollView(this).apply { setBackgroundColor(bg); isFillViewport = true; addView(l) }
        scroller = sv
        setContentView(sv)
        sv.post { sv.scrollTo(0, keepY) }
    }

    private fun section(text: String) = tv(text, 14f, sage).apply {
        typeface = Typeface.DEFAULT_BOLD; setPadding(dp(2), dp(16), 0, dp(6))
    }

    private fun note(title: String, body: String, color: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; background = box(color, 16); setPadding(dp(15), dp(14), dp(15), dp(14))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(4), 0, dp(4)) }
        addView(tv(title, 13f, muted).apply { typeface = Typeface.DEFAULT_BOLD })
        addView(tv(body, 14f, ink).apply { setPadding(0, dp(7), 0, 0) })
    }

    private fun group(rows: List<View>) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; background = box(surface, 18); setPadding(dp(14), dp(2), dp(14), dp(2))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(4), 0, dp(4)) }
        rows.forEachIndexed { i, r ->
            if (i > 0) addView(View(this@FollowUpsActivity).apply { setBackgroundColor(border) },
                LinearLayout.LayoutParams(-1, 1).apply { setMargins(dp(48), 0, 0, 0) })
            addView(r)
        }
    }

    private fun row(t: AriaStore.FollowUpTask) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(2), dp(10), dp(2), dp(10))
        addView(tv(if (t.done) "✓" else "○", 20f, if (t.done) sage else gold).apply {
            typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
            if (!t.done) setOnClickListener {
                val whoName = store.resolvedName(t.sender)
                store.markFollowUpDone(t.id); FollowUpNotifier.refresh(this@FollowUpsActivity)
                Toast.makeText(this@FollowUpsActivity, "Handed over ✓ — AI re-enabled for $whoName", Toast.LENGTH_SHORT).show(); render()
            }
        }, LinearLayout.LayoutParams(dp(42), dp(42)).apply { setMargins(0, 0, dp(6), 0) })
        val col = LinearLayout(this@FollowUpsActivity).apply { orientation = LinearLayout.VERTICAL }
        col.addView(tv(t.commitment, 14f, if (t.done) muted else ink))
        val who = if (t.sender.trim().lowercase() in testNames) "Test" else store.resolvedName(t.sender)
        val made = SimpleDateFormat("dd MMM • HH:mm", Locale.getDefault()).format(Date(t.createdAt))
        val remSec = if (!t.done) store.handoverSilenceRemainingSec(t.sender) else 0L
        val subText = if (remSec > 0L) "$who · Made $made · AI silent (${remSec}s left — tick ○ to re-enable)" else "$who · Made $made"
        col.addView(tv(subText, 11f, if (remSec > 0L) gold else muted).apply { setPadding(0, dp(3), 0, 0) })
        addView(col, LinearLayout.LayoutParams(0, -2, 1f))
    }
}
