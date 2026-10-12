package com.aria.reply

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.PendingIntent
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.ContactsContract
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.core.app.ActivityCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var page: FrameLayout
    private lateinit var store: AriaStore

    // screen ids: tabs 0=Home 1=Chats 3=Settings 9=Logs   sub: 2=API Lab 4=About 5=ChatDetail 6=System Test 7=FollowUps
    private var screen = 0
    private var selectedChat = ""
    private var chatFilter = "All"
    private var chatQuery = ""
    private var logFilter = "All"
    private var testStartedAt = 0L
    private var lastApiResult: String = ""   // live result shown in Lab
    private var lastApiFollowUpPreview: String = ""
    private var lastApiError:  String = ""
    private var lastApiRaw:    String = ""

    // ── Aria palette: dark teal surfaces, mint accent ─────────────────────────
    private val bg          = Color.rgb(8,   17,  14)
    private val surface     = Color.rgb(14,  28,  23)
    private val surface2    = Color.rgb(19,  38,  31)
    private val surfaceGreen= Color.rgb(15,  48,  37)
    private val surfaceTeal = Color.rgb(15,  40,  44)
    private val surfaceRed  = Color.rgb(52,  24,  24)
    private val surfaceGold = Color.rgb(48,  40,  18)
    private val muted       = Color.rgb(136, 164, 152)
    private val sage        = Color.rgb(32,  232, 137)
    private val teal        = Color.rgb(94,  196, 190)
    private val terracotta  = Color.rgb(236, 112, 100)
    private val gold        = Color.rgb(226, 180, 90)
    private val ink         = Color.rgb(232, 245, 238)
    private val border      = Color.rgb(30,  58,  48)

    // nav-tab screen indices that correspond to bottom tabs
    private val tabScreens = listOf(0, 1, 3, 9)
    private val backStack = ArrayDeque<Int>()

    companion object { private const val REQ_CONTACTS = 2001; private const val REQ_PICK_CONTACT = 2002 }

    // ── Lifecycle ─────────────────────────────────────────────────────────────
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = AriaStore(this)
        setContentView(R.layout.activity_main)
        page = findViewById(R.id.page)
        val openScreen = intent?.getIntExtra("openScreen", -1) ?: -1
        if (openScreen >= 0) screen = openScreen
        bindNav()
        render()
        scheduleWatchdog()
    }

    /** Schedules the periodic "die catcher" alarm that re-requests listener rebind. */
    private fun scheduleWatchdog() {
        val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = PendingIntent.getBroadcast(
            this, 0,
            Intent(this, BootReceiver::class.java).setAction(BootReceiver.ACTION_WATCHDOG),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            am.setInexactRepeating(AlarmManager.ELAPSED_REALTIME, android.os.SystemClock.elapsedRealtime() + 15 * 60_000L, 15 * 60_000L, pi)
        }
    }

    override fun onResume() {
        super.onResume()
        store.contactsPermissionGranted = ContactResolver.hasPermission(this)
        FollowUpNotifier.refresh(this)
        if (::page.isInitialized) render()
    }

    override fun onRequestPermissionsResult(req: Int, perms: Array<String>, grants: IntArray) {
        if (req == REQ_CONTACTS) {
            val ok = grants.firstOrNull() == PackageManager.PERMISSION_GRANTED
            store.contactsPermissionGranted = ok
            store.logEvent("Contacts permission ${if (ok) "granted" else "denied"}", ok)
            toast(if (ok) "Contacts access granted" else "Contacts access denied")
            render()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PICK_CONTACT || resultCode != Activity.RESULT_OK) return
        val uri = data?.data ?: return
        contentResolver.query(uri, arrayOf(ContactsContract.Contacts.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val name = c.getString(0)?.trim().orEmpty()
                if (name.isNotBlank()) {
                    store.addContactException(name)
                    toast("Added $name"); render()
                }
            }
        }
    }

    private fun pickContact() {
        if (!store.contactsPermissionGranted) { reqContacts(); toast("Grant Contacts access first"); return }
        runCatching {
            startActivityForResult(Intent(Intent.ACTION_PICK, ContactsContract.Contacts.CONTENT_URI), REQ_PICK_CONTACT)
        }.onFailure { toast("Couldn't open Contacts") }
    }

    // ── Nav binding ───────────────────────────────────────────────────────────
    private fun bindNav() {
        findViewById<View>(R.id.navHome).setOnClickListener     { navigate(0) }
        findViewById<View>(R.id.navChats).setOnClickListener    { navigate(1) }
        findViewById<View>(R.id.navSettings).setOnClickListener { navigate(3) }
        findViewById<View>(R.id.navLogs).setOnClickListener     { navigate(9) }
    }

    private fun navigate(s: Int) {
        if (s != screen) {
            backStack.addLast(screen)
            if (backStack.size > 20) backStack.removeFirst()
        }
        screen = s; render()
    }

    /** Back button navigates within the app's own history instead of exiting straight to the launcher. */
    override fun onBackPressed() {
        if (backStack.isNotEmpty()) { screen = backStack.removeLast(); render() }
        else super.onBackPressed()
    }

    /** Tint the active tab mint, others muted. Sub-pages keep the tab they belong to lit. */
    private fun refreshNav() {
        val activeTab = when (screen) {
            0 -> 0
            1, 5 -> 1
            2, 3, 4, 6, 8 -> 3
            9 -> 9
            else -> -1
        }
        val tabs = listOf(
            Triple(R.id.navHomeIcon,     R.id.navHomeLabel,     0),
            Triple(R.id.navChatsIcon,    R.id.navChatsLabel,    1),
            Triple(R.id.navSettingsIcon, R.id.navSettingsLabel, 3),
            Triple(R.id.navLogsIcon,     R.id.navLogsLabel,     9)
        )
        tabs.forEach { (iconId, labelId, idx) ->
            val active = idx == activeTab
            val color  = if (active) sage else muted
            findViewById<ImageView>(iconId)?.setColorFilter(color)
            findViewById<TextView>(labelId)?.setTextColor(color)
        }
    }

    // ── Primitive helpers ─────────────────────────────────────────────────────
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun tv(text: String, size: Float = 14f, color: Int = ink) =
        TextView(this).apply { this.text = text; textSize = size; setTextColor(color); includeFontPadding = false }

    private fun shape(color: Int, radius: Int = 16, stroke: Int = border, sw: Int = 1) =
        GradientDrawable().apply {
            setColor(color); cornerRadius = dp(radius).toFloat()
            if (sw > 0) setStroke(dp(sw), stroke)
        }

    private fun icon(res: Int, tint: Int = ink, size: Int = 20) = ImageView(this).apply {
        setImageResource(res); setColorFilter(tint)
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    }

    private var renderedScreen = -1
    private var savedScroll = 0

    private fun show(v: LinearLayout) {
        val prevSv = page.getChildAt(0) as? ScrollView
        val samePage = renderedScreen == screen
        if (prevSv != null && samePage) savedScroll = prevSv.scrollY
        page.removeAllViews()
        val sv = ScrollView(this).apply { isFillViewport = true; addView(v) }
        page.addView(sv)
        if (samePage) sv.post { sv.scrollTo(0, savedScroll) }
        renderedScreen = screen
        refreshNav()
    }

    // ── Shell: page header (left icon / centred title / right icon) ───────────
    private fun barButton(res: Int, tap: () -> Unit) = ImageButton(this).apply {
        setImageResource(res); setColorFilter(ink)
        setBackgroundColor(Color.TRANSPARENT)
        setPadding(dp(8), dp(8), dp(8), dp(8))
        setOnClickListener { tap() }
    }

    private fun shell(title: String, sub: String = "", back: (() -> Unit)? = null, wordmark: Boolean = false,
                      menu: Boolean = false, right: Pair<Int, () -> Unit>? = null): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(24))
            setBackgroundColor(bg)
            val top = FrameLayout(this@MainActivity)
            val leftBtn = when {
                back != null -> barButton(R.drawable.ic_back) { back() }
                menu -> barButton(R.drawable.ic_menu) { menuDialog() }
                else -> null
            }
            if (leftBtn != null) top.addView(leftBtn, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.START or Gravity.CENTER_VERTICAL))
            if (right != null) top.addView(barButton(right.first, right.second), FrameLayout.LayoutParams(dp(40), dp(40), Gravity.END or Gravity.CENTER_VERTICAL))
            top.addView(tv(title, if (wordmark) 20f else 18f, ink).apply {
                typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
                if (wordmark) letterSpacing = .22f
            }, FrameLayout.LayoutParams(-2, dp(40), Gravity.CENTER))
            addView(top, LinearLayout.LayoutParams(-1, dp(44)))
            if (sub.isNotBlank()) addView(tv(sub, 13f, muted).apply {
                setPadding(dp(2), dp(4), 0, dp(10))
            }, LinearLayout.LayoutParams(-1, -2))
        }

    /** Dark rounded dialog. `build` fills the body; call the passed lambda to dismiss. */
    private fun sheet(title: String, build: LinearLayout.(() -> Unit) -> Unit,
                      positive: String? = "Save", onPositive: () -> Unit = {},
                      neutral: String? = null, onNeutral: () -> Unit = {}, negative: String = "Cancel") {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(8))
            background = shape(surface, 18)
        }
        box.addView(tv(title, 17f, ink).apply { typeface = Typeface.DEFAULT_BOLD; setPadding(0, 0, 0, dp(10)) })
        lateinit var dlg: android.app.AlertDialog
        build(box) { dlg.dismiss() }
        val b = android.app.AlertDialog.Builder(this).setView(box)
        if (positive != null) b.setPositiveButton(positive) { _, _ -> onPositive() }
        if (neutral != null) b.setNeutralButton(neutral) { _, _ -> onNeutral() }
        b.setNegativeButton(negative, null)
        dlg = b.create()
        dlg.window?.setBackgroundDrawable(shape(surface, 18))
        dlg.show()
        dlg.getButton(android.content.DialogInterface.BUTTON_POSITIVE)?.setTextColor(sage)
        dlg.getButton(android.content.DialogInterface.BUTTON_NEUTRAL)?.setTextColor(terracotta)
        dlg.getButton(android.content.DialogInterface.BUTTON_NEGATIVE)?.setTextColor(muted)
    }

    private fun menuDialog() {
        val items = listOf("Home" to 0, "Chats" to 1, "Settings" to 3, "Logs" to 9,
            "System Test" to 6, "Follow-up Tasks" to 7, "API Lab" to 2, "About" to 4)
        sheet("Aria", { dismiss ->
            items.forEach { (label, target) ->
                addView(tv(label, 15f, ink).apply {
                    setPadding(dp(4), dp(12), dp(4), dp(12))
                    setOnClickListener { dismiss(); navigate(target) }
                })
            }
        }, positive = null, negative = "Close")
    }

    private fun autoTag(size: Float = 10f) = tv("✦ Automated Response", size, sage).apply {
        typeface = Typeface.DEFAULT_BOLD; setPadding(dp(9), dp(4), dp(9), dp(4))
        background = shape(surfaceGreen, 10, Color.rgb(26, 92, 66))
    }

    /** White bold section label (System Test style); `sec` is the green one. */
    private fun label(text: String) = tv(text, 14f, ink).apply {
        typeface = Typeface.DEFAULT_BOLD; setPadding(dp(2), dp(16), 0, dp(6))
    }

    /** Settings-style row: round icon badge, title + subtitle, optional value / switch / chevron. */
    private fun settingRow(iconRes: Int, title: String, sub: String? = null, value: String? = null,
                           valueColor: Int = muted, chevron: Boolean = true, trailing: View? = null,
                           tap: (() -> Unit)? = null): LinearLayout =
        LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(11), dp(2), dp(11))
            addView(ImageView(this@MainActivity).apply {
                setImageResource(iconRes); setColorFilter(sage); setPadding(dp(9), dp(9), dp(9), dp(9))
                background = GradientDrawable().apply {
                    this.shape = GradientDrawable.OVAL; setColor(surface2); setStroke(dp(1), border)
                }
            }, LinearLayout.LayoutParams(dp(36), dp(36)).apply { setMargins(0, 0, dp(12), 0) })
            val col = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
            col.addView(tv(title, 14f, ink).apply { typeface = Typeface.DEFAULT_BOLD })
            if (sub != null) col.addView(tv(sub, 12f, muted).apply {
                setPadding(0, dp(3), 0, 0); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            })
            addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            if (value != null) addView(tv(value, 12f, valueColor).apply { setPadding(dp(8), 0, dp(8), 0) })
            if (trailing != null) addView(trailing)
            else if (chevron) addView(tv("›", 18f, muted))
            if (tap != null) setOnClickListener { tap() }
        }

    /** Rounded card that stacks rows with thin dividers. */
    private fun group(vararg rows: View): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = shape(surface, 16)
        setPadding(dp(12), dp(4), dp(12), dp(4))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(4), 0, dp(4)) }
        rows.forEachIndexed { i, r ->
            if (i > 0) addView(View(this@MainActivity).apply { setBackgroundColor(border); alpha = .6f }, LinearLayout.LayoutParams(-1, 1))
            addView(r)
        }
    }

    // ── Section label ─────────────────────────────────────────────────────────
    private fun sec(label: String) = tv(label, 14f, sage).apply {
        typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(18), 0, dp(6))
    }

    // ── Clay card ─────────────────────────────────────────────────────────────
    private fun card(bg: Int = surface, radius: Int = 16, block: LinearLayout.() -> Unit): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            this.background = shape(bg, radius)
            setPadding(dp(15), dp(14), dp(15), dp(14))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(4), 0, dp(4)) }
            block()
        }

    // ── Info row inside a card ────────────────────────────────────────────────
    private fun infoCard(title: String, body: String, bg: Int = surface, iconRes: Int = R.drawable.ic_info, tap: (() -> Unit)? = null): LinearLayout =
        card(bg) {
            val row = LinearLayout(this@MainActivity).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(icon(iconRes, sage, 19), LinearLayout.LayoutParams(dp(19), dp(19)).apply { setMargins(0, 0, dp(10), 0) })
            row.addView(tv(title, 13f, muted).apply { typeface = Typeface.DEFAULT_BOLD }, LinearLayout.LayoutParams(0, -2, 1f))
            if (tap != null) row.addView(tv("›", 16f, sage))
            addView(row)
            addView(tv(body, 14f, ink).apply { setPadding(0, dp(7), 0, 0) })
            if (tap != null) setOnClickListener { tap() }
        }

    // ── Pill badge ────────────────────────────────────────────────────────────
    private fun pill(text: String, ok: Boolean) = tv(text, 10f, if (ok) sage else terracotta).apply {
        typeface = Typeface.DEFAULT_BOLD; setPadding(dp(10), dp(4), dp(10), dp(4))
        background = shape(if (ok) surfaceGreen else surfaceRed, 10,
            if (ok) Color.rgb(26, 92, 66) else Color.rgb(110, 50, 46))
    }

    // ── Tappable action row ───────────────────────────────────────────────────
    private fun actionRow(label: String, iconRes: Int, bg: Int = surface2, tap: () -> Unit): LinearLayout =
        LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            this.background = shape(bg, 14)
            layoutParams = LinearLayout.LayoutParams(-1, dp(52)).apply { setMargins(0, dp(3), 0, dp(3)) }
            addView(icon(iconRes, sage, 20), LinearLayout.LayoutParams(dp(20), dp(20)).apply { setMargins(0, 0, dp(12), 0) })
            addView(tv(label, 13f, ink).apply { typeface = Typeface.DEFAULT_BOLD }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(tv("›", 18f, muted))
            setOnClickListener { tap() }
        }

    // ── Divider ───────────────────────────────────────────────────────────────
    private fun divider() = View(this).apply {
        setBackgroundColor(border); alpha = 0.4f
        layoutParams = LinearLayout.LayoutParams(-1, 1).apply { setMargins(0, dp(8), 0, dp(8)) }
    }

    // ── EditText field ────────────────────────────────────────────────────────
    private fun field(hint: String, value: String = "", password: Boolean = false, multi: Boolean = false) =
        EditText(this).apply {
            this.hint = hint; setText(value); setTextColor(ink); setHintTextColor(muted)
            textSize = 14f; setPadding(dp(14), dp(10), dp(14), dp(10)); background = shape(surface2, 13)
            isSingleLine = !multi
            if (multi) { minLines = 4; maxLines = 8 }
            if (password) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            layoutParams = LinearLayout.LayoutParams(-1, if (multi) -2 else dp(50)).apply { setMargins(0, dp(4), 0, dp(6)) }
        }

    // ── Router ────────────────────────────────────────────────────────────────
    private fun render() = when (screen) {
        0 -> home()
        1 -> chats()
        2 -> lab()
        3 -> settings()
        4 -> systemPage()
        5 -> chatDetail()
        6 -> diagnostics()
        7 -> followUps()
        8 -> advancedSettings()
        9 -> logsPage()
        else -> home()
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SCREEN 0 — HOME
    // ══════════════════════════════════════════════════════════════════════════
    private fun home() {
        val l = shell("ARIA", wordmark = true, menu = true, right = R.drawable.ic_settings to { navigate(3) })
        l.setBackgroundColor(Color.TRANSPARENT)   // hero art shows through behind the header and greeting
        val ready = store.autoReply && store.hasApiKey() && hasNotifAccess()
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val greet = when { hour < 12 -> "Good Morning"; hour < 17 -> "Good Afternoon"; else -> "Good Evening" }
        l.addView(tv("$greet,", 14f, sage).apply { setPadding(dp(2), dp(22), 0, 0) })
        l.addView(tv("Krishna", 30f, ink).apply { typeface = Typeface.DEFAULT_BOLD; setPadding(dp(2), dp(2), 0, dp(10)) })
        l.addView(tv("Focus on what matters.\nI'll handle the rest.", 14f, muted).apply { setPadding(dp(2), 0, 0, dp(22)) })

        // ── Status card with the main switch ──────────────────────────────────
        val needs = mutableListOf<String>()
        if (!hasNotifAccess()) needs.add("notification access")
        if (!store.hasApiKey()) needs.add("API key")
        l.addView(card(if (ready) surfaceGreen else surface, 16) {
            val row = LinearLayout(this@MainActivity).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(ImageView(this@MainActivity).apply { setImageResource(R.drawable.ic_aria) },
                LinearLayout.LayoutParams(dp(42), dp(42)).apply { setMargins(0, 0, dp(12), 0) })
            val col = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
            col.addView(tv(if (store.autoReply) "ARIA ACTIVE" else "ARIA PAUSED", 14f, if (store.autoReply) sage else terracotta).apply {
                typeface = Typeface.DEFAULT_BOLD; letterSpacing = .06f
            })
            col.addView(tv(
                when {
                    !store.autoReply -> "Auto-reply is off"
                    needs.isNotEmpty() -> "Needs: ${needs.joinToString(", ")}"
                    else -> "Auto-reply is running"
                }, 12f, muted).apply { setPadding(0, dp(3), 0, 0) })
            row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(Switch(this@MainActivity).apply {
                isChecked = store.autoReply
                setOnCheckedChangeListener { _, c -> store.autoReply = c; render() }
            })
            addView(row)
            if (store.autoReply && needs.isNotEmpty()) setOnClickListener { navigate(3) }
        })

        // ── Stats: one card, three columns ────────────────────────────────────
        val handled = store.history().count { it.role == "assistant" }
        val uptime = if (store.demoLoaded() && store.uptimePercent() == 0) 100 else store.uptimePercent()
        val avg = store.avgResponseSeconds() ?: (if (store.demoLoaded()) 2.1 else null)
        val avgText = avg?.let { String.format(Locale.getDefault(), "%.1fs", it) } ?: "—"
        l.addView(card(surface, 16) {
            val row = LinearLayout(this@MainActivity).apply { gravity = Gravity.CENTER_VERTICAL }
            fun statCol(value: String, label: String, tap: () -> Unit) = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                addView(tv(value, 22f, ink).apply { typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER })
                addView(tv(label, 11f, muted).apply { gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0) })
                setOnClickListener { tap() }
            }
            fun vline() = View(this@MainActivity).apply { setBackgroundColor(border) }
            row.addView(statCol(handled.toString(), "Messages Handled") { navigate(1) }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(vline(), LinearLayout.LayoutParams(1, dp(38)))
            row.addView(statCol("$uptime%", "Uptime") { navigate(9) }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(vline(), LinearLayout.LayoutParams(1, dp(38)))
            row.addView(statCol(avgText, "Avg. Response") { navigate(9) }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(row)
        })

        // ── Last reply ────────────────────────────────────────────────────────
        val lastMsg = store.history().filter { it.role == "assistant" }.maxByOrNull { it.timestamp }
        l.addView(card(surface, 16) {
            val head = LinearLayout(this@MainActivity).apply { gravity = Gravity.CENTER_VERTICAL }
            head.addView(tv("Last Reply", 15f, ink).apply { typeface = Typeface.DEFAULT_BOLD }, LinearLayout.LayoutParams(0, -2, 1f))
            if (lastMsg != null) head.addView(tv("${ago(lastMsg.timestamp)} ago", 11f, muted))
            addView(head)
            if (lastMsg == null) {
                addView(tv("No reply sent yet.", 13f, muted).apply { setPadding(0, dp(8), 0, 0) })
            } else {
                addView(tv("To: ${store.resolvedName(lastMsg.sender)}", 12f, muted).apply { setPadding(0, dp(8), 0, 0) })
                addView(tv(cleanReply(lastMsg.text).take(160), 14f, ink).apply { setPadding(0, dp(4), 0, 0) })
                val foot = LinearLayout(this@MainActivity).apply { gravity = Gravity.CENTER_VERTICAL }
                foot.addView(autoTag(), LinearLayout.LayoutParams(-2, -2))
                foot.addView(View(this@MainActivity), LinearLayout.LayoutParams(0, 1, 1f))
                foot.addView(ImageView(this@MainActivity).apply { setImageResource(R.drawable.ic_whatsapp) }, LinearLayout.LayoutParams(dp(30), dp(30)))
                addView(foot, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(10), 0, 0) })
                setOnClickListener { selectedChat = lastMsg.sender; navigate(5) }
            }
        })

        if (store.demoLoaded())
            l.addView(infoCard("Demo data is on", "Chats, logs and tasks shown are fake. Tap to remove them.", surfaceTeal, R.drawable.ic_palette) {
                store.clearDemo(); toast("Demo data removed"); render()
            })
        if (store.lastError.isNotBlank())
            l.addView(infoCard("Last error", store.lastError.take(200), surfaceRed, R.drawable.ic_warning) { navigate(6) })
        val allFollowUps = store.pendingFollowUps()
        if (allFollowUps.isNotEmpty())
            l.addView(infoCard("Follow-up tasks", "${allFollowUps.size} pending — tap to view", surfaceGold, R.drawable.ic_bell) { navigate(7) })

        val frame = FrameLayout(this).apply {
            addView(ImageView(this@MainActivity).apply {
                setImageResource(R.drawable.aria_hero); adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_START
            }, FrameLayout.LayoutParams(-1, -2))
            addView(l, FrameLayout.LayoutParams(-1, -2))
        }
        show(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(bg)
            addView(frame, LinearLayout.LayoutParams(-1, -2))
        })
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SCREEN 1 — CHATS
    // ══════════════════════════════════════════════════════════════════════════
    private fun chats() {
        var searchRef: EditText? = null
        val l = shell("Chats", menu = true, right = R.drawable.ic_search to {
            searchRef?.let { it.requestFocus(); (getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).showSoftInput(it, 0) }
            Unit
        })
        val searchBox = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), 0, dp(14), 0); background = shape(surface, 14)
            layoutParams = LinearLayout.LayoutParams(-1, dp(46)).apply { setMargins(0, dp(6), 0, dp(10)) }
        }
        searchBox.addView(icon(R.drawable.ic_search, muted, 18), LinearLayout.LayoutParams(dp(18), dp(18)).apply { setMargins(0, 0, dp(10), 0) })
        val search = EditText(this).apply {
            hint = "Search or filter…"; setText(chatQuery)
            setTextColor(ink); setHintTextColor(muted); textSize = 14f; isSingleLine = true
            background = null; setPadding(0, 0, 0, 0)
        }
        searchRef = search
        searchBox.addView(search, LinearLayout.LayoutParams(0, -1, 1f))
        l.addView(searchBox)
        val chips = LinearLayout(this).apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 0, 0, dp(10)) } }
        val listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        l.addView(chips); l.addView(listBox)

        fun fill() {
            chips.removeAllViews()
            listOf("All", "Handled", "Ignored", "Starred").forEach { f ->
                val on = f == chatFilter
                chips.addView(tv(f, 12f, if (on) bg else ink).apply {
                    typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
                    setPadding(dp(16), dp(7), dp(16), dp(7))
                    background = shape(if (on) sage else surface, 18, if (on) sage else border)
                    setOnClickListener { chatFilter = f; fill() }
                }, LinearLayout.LayoutParams(-2, -2).apply { setMargins(0, 0, dp(8), 0) })
            }
            listBox.removeAllViews()
            val q = chatQuery.trim().lowercase()
            val tasks = store.pendingFollowUps()
            val all = store.conversations()
            val rows = all.filter { name ->
                val replied = store.history(name).any { it.role == "assistant" }
                val okFilter = when (chatFilter) {
                    "Handled" -> replied
                    "Ignored" -> !replied
                    "Starred" -> store.isStarred(name)
                    else -> true
                }
                okFilter && (q.isEmpty() || store.resolvedName(name).lowercase().contains(q) || name.lowercase().contains(q))
            }.sortedByDescending { store.history(it).lastOrNull()?.timestamp ?: 0L }

            if (rows.isEmpty()) {
                listBox.background = null
                listBox.setPadding(0, 0, 0, 0)
                listBox.addView(infoCard(
                    if (all.isEmpty()) "No conversations yet" else "Nothing here",
                    if (all.isEmpty()) "Receive a WhatsApp message, run a System Test, or tap here to load demo chats." else "No chats match this filter.",
                    surface, R.drawable.ic_chat,
                    if (all.isEmpty()) ({ store.loadDemo(); toast("Demo chats loaded"); render() }) else null))
            } else {
                listBox.background = shape(surface, 16)
                listBox.setPadding(dp(12), dp(4), dp(12), dp(4))
                rows.forEachIndexed { idx, name ->
                    if (idx > 0) listBox.addView(View(this).apply { setBackgroundColor(border); alpha = .6f }, LinearLayout.LayoutParams(-1, 1))
                    val h = store.history(name)
                    val last = h.lastOrNull()
                    val display = store.resolvedName(name)
                    val starred = store.isStarred(name)
                    val nTasks = tasks.count { it.sender == name }
                    val row = LinearLayout(this).apply {
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(12), 0, dp(12))
                        setOnClickListener { selectedChat = name; navigate(5) }
                        setOnLongClickListener { store.toggleStar(name); fill(); true }
                    }
                    row.addView(avatar(display), LinearLayout.LayoutParams(dp(46), dp(46)).apply { setMargins(0, 0, dp(12), 0) })
                    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                    col.addView(tv(display, 15f, ink).apply {
                        typeface = Typeface.DEFAULT_BOLD; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
                    })
                    val preview = if (last == null) "" else if (last.role == "assistant") cleanReply(last.text) else last.text
                    col.addView(tv(preview.replace("\n", " ").take(60), 13f, muted).apply {
                        maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(0, dp(3), 0, 0)
                    })
                    if (last != null && last.role == "assistant") {
                        col.addView(autoTag(9f).apply { setPadding(dp(8), dp(3), dp(8), dp(3)) },
                            LinearLayout.LayoutParams(-2, -2).apply { setMargins(0, dp(6), 0, 0) })
                    }
                    row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
                    val side = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END }
                    if (last != null) side.addView(tv(ago(last.timestamp), 11f, muted))
                    if (starred) side.addView(icon(R.drawable.ic_star, sage, 20), LinearLayout.LayoutParams(dp(20), dp(20)).apply { setMargins(0, dp(8), 0, 0) })
                    else if (last != null && last.role == "assistant")
                        side.addView(ImageView(this).apply { setImageResource(R.drawable.ic_whatsapp) }, LinearLayout.LayoutParams(dp(24), dp(24)).apply { setMargins(0, dp(8), 0, 0) })
                    if (nTasks > 0) side.addView(tv("$nTasks task", 10f, gold).apply { setPadding(0, dp(4), 0, 0) })
                    row.addView(side)
                    listBox.addView(row)
                }
            }
        }
        fill()
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) { chatQuery = s?.toString().orEmpty(); fill() }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })
        show(l)
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SCREEN 5 — CHAT DETAIL
    // ══════════════════════════════════════════════════════════════════════════
    private fun chatDetail() {
        val resolved = store.resolvedName(selectedChat)
        val history = store.history(selectedChat)
        val l = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(24)); setBackgroundColor(bg)
        }

        // ── Header: back, avatar, name, menu ──────────────────────────────────
        val head = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = shape(surfaceGreen, 16, Color.rgb(26, 92, 66))
            setPadding(dp(6), dp(8), dp(6), dp(8))
        }
        head.addView(barButton(R.drawable.ic_back) { navigate(1) }, LinearLayout.LayoutParams(dp(40), dp(40)))
        head.addView(avatar(resolved, 38), LinearLayout.LayoutParams(dp(38), dp(38)).apply { setMargins(dp(2), 0, dp(10), 0) })
        val hcol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        hcol.addView(tv(resolved, 16f, ink).apply { typeface = Typeface.DEFAULT_BOLD; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        val autoCount = history.count { it.role == "assistant" }
        hcol.addView(tv("${history.size} messages · $autoCount auto-replies", 11f, muted).apply { setPadding(0, dp(2), 0, 0) })
        head.addView(hcol, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(barButton(R.drawable.ic_more) { chatMenu(resolved) }, LinearLayout.LayoutParams(dp(40), dp(40)))
        l.addView(head)

        // ── Messages ──────────────────────────────────────────────────────────
        if (history.isEmpty()) {
            l.addView(infoCard("Empty", "No messages captured yet.", surface, R.drawable.ic_chat))
        } else {
            val dayFmt = SimpleDateFormat("yyyyMMdd", Locale.US)
            val todayKey = dayFmt.format(Date())
            val yesterdayKey = dayFmt.format(Date(System.currentTimeMillis() - 86_400_000L))
            val clock = SimpleDateFormat("HH:mm", Locale.getDefault())
            var lastDay = ""
            history.forEach { m ->
                val k = dayFmt.format(Date(m.timestamp))
                if (k != lastDay) {
                    lastDay = k
                    val dayLabel = when (k) {
                        todayKey -> "Today"
                        yesterdayKey -> "Yesterday"
                        else -> SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(m.timestamp))
                    }
                    l.addView(tv(dayLabel, 11f, muted).apply {
                        gravity = Gravity.CENTER; setPadding(dp(14), dp(5), dp(14), dp(5)); background = shape(surface, 12)
                    }, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL; setMargins(0, dp(14), 0, dp(8)) })
                }
                val mine = m.role == "assistant"
                val bubble = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), dp(9), dp(12), dp(8))
                    background = shape(if (mine) surfaceGreen else surface2, 14, if (mine) Color.rgb(26, 92, 66) else border)
                }
                bubble.addView(tv(if (mine) cleanReply(m.text) else m.text, 14f, ink))
                val foot = LinearLayout(this).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL; setPadding(0, dp(4), 0, 0) }
                foot.addView(tv(clock.format(Date(m.timestamp)), 10f, muted))
                if (mine) foot.addView(tv("  ✓✓", 10f, teal))
                bubble.addView(foot)
                if (mine) bubble.addView(autoTag(9f).apply { setPadding(dp(8), dp(3), dp(8), dp(3)) },
                    LinearLayout.LayoutParams(-2, -2).apply { setMargins(0, dp(6), 0, 0) })
                l.addView(bubble, LinearLayout.LayoutParams(-2, -2).apply {
                    gravity = if (mine) Gravity.END else Gravity.START
                    setMargins(if (mine) dp(48) else 0, dp(3), if (mine) 0 else dp(48), dp(3))
                })
            }
        }

        // ── Per-sender follow-ups ─────────────────────────────────────────────
        val tasks = store.pendingFollowUps().filter { it.sender == selectedChat }
        if (tasks.isNotEmpty()) {
            l.addView(sec("Pending follow-ups"))
            tasks.forEach { task ->
                val c = card(surfaceGold) {
                    val row = LinearLayout(this@MainActivity).apply { gravity = Gravity.CENTER_VERTICAL }
                    row.addView(tv("□  ", 17f, gold))
                    row.addView(tv(task.commitment, 13f, ink), LinearLayout.LayoutParams(0, -2, 1f))
                    addView(row)
                }
                c.setOnClickListener { store.markFollowUpDone(task.id); FollowUpNotifier.refresh(this); toast("Done ✓"); render() }
                l.addView(c)
            }
        }
        show(l)
    }

    private fun chatMenu(resolved: String) {
        sheet(resolved, { dismiss ->
            fun item(text: String, color: Int = ink, tap: () -> Unit) = addView(tv(text, 15f, color).apply {
                setPadding(dp(4), dp(12), dp(4), dp(12)); setOnClickListener { dismiss(); tap() }
            })
            item(if (store.isStarred(selectedChat)) "Remove star" else "Star chat") { store.toggleStar(selectedChat); render() }
            item("Use in API Lab") { navigate(2) }
            item("Clear conversation", terracotta) { store.clearConversation(selectedChat); toast("Cleared"); navigate(1) }
        }, positive = null, negative = "Close")
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SCREEN 2 — API LAB
    // ══════════════════════════════════════════════════════════════════════════
    private fun lab() {
        val l = shell("API Lab", "Test the AI pipeline directly. Nothing is sent to WhatsApp.", back = { navigate(3) })

        l.addView(infoCard("Heads up",
            "This only tests the AI prompt/response. It skips dedupe and group/contact filters — those only run on real WhatsApp notifications. Use System Test in Settings to exercise the full real path.",
            surfaceGold, R.drawable.ic_info))

        // Provider badge
        val provRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(12))
            background = shape(surfaceTeal, 14)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(4), 0, dp(12)) }
        }
        provRow.addView(icon(R.drawable.ic_api, sage, 19), LinearLayout.LayoutParams(dp(19), dp(19)).apply { setMargins(0, 0, dp(10), 0) })
        provRow.addView(tv("${store.provider.uppercase()} • ${activeModel()}", 13f, ink).apply { typeface = Typeface.DEFAULT_BOLD }, LinearLayout.LayoutParams(0, -2, 1f))
        l.addView(provRow)

        // Inputs
        l.addView(sec("Message"))
        val senderField  = field("Sender name", selectedChat.ifBlank { "TestUser" })
        val messageField = field("Type a message…", "", multi = true)
        l.addView(senderField); l.addView(messageField)

        // Context toggle
        val hasCtx = selectedChat.isNotBlank() && store.history(selectedChat).isNotEmpty()
        val ctxSwitch = Switch(this).apply {
            text = if (hasCtx) "Context: ${selectedChat.take(20)}" else "No context loaded"
            setTextColor(if (hasCtx) ink else muted); textSize = 13f; isChecked = hasCtx
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(4), 0, dp(4)) }
        }
        l.addView(ctxSwitch)
        if (!ctxSwitch.isChecked) {
            l.addView(tv("No real history loaded here, so this always simulates a brand-new conversation — that's why the introduction appears every time. To test the greeting/gap logic for real, open a real chat → \"Use in API Lab\" with Context ON, or use Home → \"Test AI pipeline\".", 11f, muted).apply { setPadding(0, dp(2), 0, dp(4)) })
        }

        // Run button
        val runBtn = LinearLayout(this).apply {
            gravity = Gravity.CENTER; setPadding(dp(14), dp(14), dp(14), dp(14))
            background = shape(surfaceGreen, 14)
            layoutParams = LinearLayout.LayoutParams(-1, dp(54)).apply { setMargins(0, dp(8), 0, dp(8)) }
        }
        val runLabel = tv("RUN  →", 14f, ink).apply { typeface = Typeface.DEFAULT_BOLD }
        runBtn.addView(runLabel)
        runBtn.setOnClickListener {
            val who = senderField.text.toString().trim().ifBlank { "TestUser" }
            val msg = messageField.text.toString().trim()
            if (msg.isBlank()) { toast("Enter a message first"); return@setOnClickListener }
            if (!store.hasApiKey()) { toast("No API key — go to Settings"); navigate(3); return@setOnClickListener }
            val ctx = if (ctxSwitch.isChecked && selectedChat.isNotBlank()) store.recentContext(selectedChat) else emptyList()
            runLabel.text = "Calling ${store.provider.uppercase()}…"
            runBtn.background = shape(surface2, 14)
            Thread {
                val r = AriaApi.generate(store, who, msg, ctx)
                runOnUiThread {
                    if (r.ok) {
                        val (cleaned, commitment) = FollowUpDetector.extractAndStrip(r.reply)
                        lastApiResult = cleaned
                        lastApiFollowUpPreview = commitment.orEmpty()
                        lastApiError  = ""
                        lastApiRaw    = r.raw
                        store.lastReply = cleaned
                        store.lastError = ""
                        store.logEvent("Lab API test passed", true)
                    } else {
                        lastApiResult = ""
                        lastApiFollowUpPreview = ""
                        lastApiError  = "${r.error} (HTTP ${r.code})"
                        lastApiRaw    = r.raw.take(600)
                        store.lastError = lastApiError
                        store.logEvent("Lab API test failed: HTTP ${r.code}", false)
                    }
                    render()
                }
            }.start()
        }
        l.addView(runBtn)

        // Result
        if (lastApiResult.isNotBlank()) {
            l.addView(sec("Reply"))
            l.addView(card(surfaceGreen) {
                addView(tv(lastApiResult, 15f, ink))
            })
            if (lastApiFollowUpPreview.isNotBlank()) {
                l.addView(card(surfaceGold) {
                    addView(tv("FOLLOW-UP DETECTED — preview only, Lab doesn't save it", 10f, gold).apply { typeface = Typeface.DEFAULT_BOLD })
                    addView(tv(lastApiFollowUpPreview, 13f, ink).apply { setPadding(0, dp(4), 0, 0) })
                })
            }
        }
        if (lastApiError.isNotBlank()) {
            l.addView(sec("Error"))
            l.addView(card(surfaceRed) {
                addView(tv(lastApiError, 13f, terracotta).apply { typeface = Typeface.DEFAULT_BOLD })
                if (lastApiRaw.isNotBlank()) {
                    addView(divider())
                    addView(tv(lastApiRaw.take(400), 11f, muted))
                }
            })
        }

        show(l)
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SCREEN 3 — SETTINGS
    // ══════════════════════════════════════════════════════════════════════════
    private fun settings() {
        val l = shell("Settings", back = { navigate(0) }, right = R.drawable.ic_settings to { navigate(8) })
        val gem = store.provider.equals("GEMINI", true)
        val provName = if (gem) "Gemini" else "Groq"
        val autoSwitch = Switch(this).apply {
            isChecked = store.autoReply
            setOnCheckedChangeListener { _, c -> store.autoReply = c }
        }
        val delayText = if (store.minDelay == store.maxDelay) "${store.minDelay} seconds" else "${store.minDelay}–${store.maxDelay} seconds"

        l.addView(sec("AI Configuration"))
        l.addView(group(
            settingRow(R.drawable.ic_key, "$provName API Key", if (store.hasApiKey()) "••••••••••••" else "Not set", tap = { editKey(gem) }),
            settingRow(R.drawable.ic_api, "Model", if (gem) store.geminiModel else store.model, tap = { editModel(gem) }),
            settingRow(R.drawable.ic_doc, "System Prompt", "Customize Aria's behavior", tap = { editPrompt() }),
            settingRow(R.drawable.ic_chat, "Reply Style", store.replyStyle, tap = { editStyle() }),
            settingRow(R.drawable.ic_clock, "Reply Delay", delayText, tap = { editDelay() }),
            settingRow(R.drawable.ic_bolt, "Auto Reply", chevron = false, trailing = autoSwitch)
        ))

        val na = hasNotifAccess()
        val bi = battIgnored()
        l.addView(sec("WhatsApp"))
        l.addView(group(
            settingRow(R.drawable.ic_bell, "Notification Access", value = if (na) "Granted" else "Not granted",
                valueColor = if (na) sage else terracotta, tap = { openNotifAccess() }),
            settingRow(R.drawable.ic_bolt, "Battery Optimization", value = if (bi) "Disabled" else "Enabled",
                valueColor = if (bi) sage else terracotta, tap = { reqBattery() }),
            settingRow(R.drawable.ic_play, "Auto Launch", "Starts after reboot", value = "Enabled", valueColor = sage, tap = {
                runCatching {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                }
            })
        ))

        l.addView(sec("More"))
        l.addView(group(
            settingRow(R.drawable.ic_settings, "Advanced Settings", "Provider, filters, routine, timing", tap = { navigate(8) }),
            settingRow(R.drawable.ic_activity, "System Test", tap = { navigate(6) }),
            settingRow(R.drawable.ic_api, "API Lab", tap = { navigate(2) }),
            settingRow(R.drawable.ic_bell, "Follow-up Tasks", tap = { navigate(7) }),
            settingRow(R.drawable.ic_info, "About", tap = { navigate(4) }),
            settingRow(R.drawable.ic_palette, if (store.demoLoaded()) "Remove demo data" else "Load demo data",
                "Preview the UI with fake chats", tap = {
                    if (store.demoLoaded()) { store.clearDemo(); toast("Demo data removed") } else { store.loadDemo(); toast("Demo data loaded") }
                    render()
                })
        ))
        show(l)
    }

    private fun editKey(gem: Boolean) {
        lateinit var f: EditText
        sheet("${if (gem) "Gemini" else "Groq"} API Key", { f = field("Paste API key", "", password = true); addView(f) },
            positive = "Save", onPositive = {
                val v = f.text.toString().trim()
                if (v.isNotBlank()) {
                    if (gem) store.setGeminiApiKey(v) else store.setApiKey(v)
                    store.logEvent("API key updated", true); toast("Saved ✓"); render()
                }
            },
            neutral = "Clear", onNeutral = {
                if (gem) store.clearGeminiApiKey() else store.clearApiKey()
                toast("Key cleared"); render()
            })
    }

    private fun editModel(gem: Boolean) {
        lateinit var f: EditText
        sheet("Model", { f = field("Model name", if (gem) store.geminiModel else store.model); addView(f) },
            positive = "Save", onPositive = {
                val v = f.text.toString().trim()
                if (v.isNotBlank()) { if (gem) store.geminiModel = v else store.model = v; toast("Saved ✓"); render() }
            })
    }

    private fun editPrompt() {
        lateinit var f: EditText
        sheet("System Prompt", { f = field("System prompt", store.systemPrompt, multi = true); addView(f) },
            positive = "Save", onPositive = {
                store.systemPrompt = f.text.toString().trim().ifBlank { AriaStore.DEFAULT_PROMPT }; toast("Saved ✓"); render()
            },
            neutral = "Reset", onNeutral = { store.systemPrompt = AriaStore.DEFAULT_PROMPT; toast("Reset"); render() })
    }

    private fun editStyle() {
        sheet("Reply Style", { dismiss ->
            AriaStore.REPLY_STYLES.keys.forEach { name ->
                val on = name == store.replyStyle
                addView(tv(if (on) "✓  $name" else "     $name", 15f, if (on) sage else ink).apply {
                    setPadding(dp(4), dp(12), dp(4), dp(12))
                    setOnClickListener { store.replyStyle = name; dismiss(); toast("Style: $name"); render() }
                })
            }
        }, positive = null)
    }

    private fun editDelay() {
        lateinit var minF: EditText
        lateinit var maxF: EditText
        sheet("Reply Delay", {
            addView(tv("Aria waits a few seconds before replying, so it feels natural.", 12f, muted).apply { setPadding(0, 0, 0, dp(6)) })
            minF = field("Min delay (seconds)", store.minDelay.toString()).apply { inputType = InputType.TYPE_CLASS_NUMBER }
            maxF = field("Max delay (seconds)", store.maxDelay.toString()).apply { inputType = InputType.TYPE_CLASS_NUMBER }
            addView(minF); addView(maxF)
        }, positive = "Save", onPositive = {
            store.minDelay = (minF.text.toString().toIntOrNull() ?: 2).coerceAtLeast(0)
            store.maxDelay = (maxF.text.toString().toIntOrNull() ?: 5).coerceAtLeast(store.minDelay)
            toast("Saved ✓"); render()
        })
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SCREEN 8 — ADVANCED SETTINGS (provider, filters, routine, timing, permissions)
    // ══════════════════════════════════════════════════════════════════════════
    private fun advancedSettings() {
        val l = shell("Advanced Settings", back = { navigate(3) })

        // ── Automation ────────────────────────────────────────────────────────
        l.addView(sec("Automation"))
        val sw = Switch(this).apply {
            text = if (store.autoReply) "Auto Reply  ON" else "Auto Reply  OFF"
            setTextColor(ink); textSize = 14f; isChecked = store.autoReply
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(4), 0, dp(4)) }
            setOnCheckedChangeListener { _, c ->
                store.autoReply = c; text = if (c) "Auto Reply  ON" else "Auto Reply  OFF"
            }
        }
        l.addView(sw)

        val supSw = Switch(this).apply {
            text = if (store.suppressWaNotifications) "Suppress WA notifications  ON" else "Suppress WA notifications  OFF"
            setTextColor(muted); textSize = 13f; isChecked = store.suppressWaNotifications
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(4), 0, dp(4)) }
            setOnCheckedChangeListener { _, c ->
                store.suppressWaNotifications = c
                text = if (c) "Suppress WA notifications  ON" else "Suppress WA notifications  OFF"
            }
        }
        l.addView(supSw)

        val groupSw = Switch(this).apply {
            text = if (store.replyToGroups) "Reply to Groups  ON" else "Reply to Groups  OFF"
            setTextColor(muted); textSize = 13f; isChecked = store.replyToGroups
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(4), 0, dp(4)) }
            setOnCheckedChangeListener { _, c ->
                store.replyToGroups = c
                text = if (c) "Reply to Groups  ON" else "Reply to Groups  OFF"
            }
        }
        l.addView(groupSw)

        // ── Contact filter ───────────────────────────────────────────────────────
        l.addView(sec("Contact Filter"))
        l.addView(tv("Choose who Aria is allowed to auto-reply to.", 12f, muted).apply { setPadding(0, 0, 0, dp(6)) })
        val filterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = shape(surface, 13)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { setMargins(0, dp(4), 0, dp(4)) }
        }
        val allBtn   = tv("ALL", 12f, ink).apply { typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(0, -1, 1f) }
        val blockBtn = tv("BLOCKLIST", 12f, muted).apply { typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(0, -1, 1f) }
        val whiteBtn = tv("WHITELIST", 12f, muted).apply { typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(0, -1, 1f) }
        fun syncFilterMode() {
            val mode = store.contactFilterMode
            allBtn.background   = shape(if (mode == "NONE") surfaceGreen else surface, 10)
            blockBtn.background = shape(if (mode == "BLOCKLIST") surfaceRed else surface, 10)
            whiteBtn.background = shape(if (mode == "WHITELIST") surfaceTeal else surface, 10)
            allBtn.setTextColor(if (mode == "NONE") ink else muted)
            blockBtn.setTextColor(if (mode == "BLOCKLIST") ink else muted)
            whiteBtn.setTextColor(if (mode == "WHITELIST") ink else muted)
        }
        allBtn.setOnClickListener   { store.contactFilterMode = "NONE";      render() }
        blockBtn.setOnClickListener { store.contactFilterMode = "BLOCKLIST"; render() }
        whiteBtn.setOnClickListener { store.contactFilterMode = "WHITELIST"; render() }
        filterRow.addView(allBtn); filterRow.addView(blockBtn); filterRow.addView(whiteBtn); syncFilterMode()
        l.addView(filterRow)

        if (store.contactFilterMode != "NONE") {
            val label = if (store.contactFilterMode == "BLOCKLIST") "Never reply to:" else "Only reply to:"
            l.addView(tv(label, 11f, muted).apply { setPadding(0, dp(6), 0, dp(2)) })
            store.contactExceptions().sorted().forEach { name ->
                val c = card(surface2) {
                    val row = LinearLayout(this@MainActivity).apply { gravity = Gravity.CENTER_VERTICAL }
                    row.addView(tv(name, 13f, ink), LinearLayout.LayoutParams(0, -2, 1f))
                    row.addView(tv("✕", 15f, terracotta))
                    addView(row)
                }
                c.setOnClickListener { store.removeContactException(name); toast("Removed"); render() }
                l.addView(c)
            }
            val exceptionField = field("Contact name (exactly as it appears in Chats)")
            l.addView(exceptionField)
            l.addView(actionRow("Pick from Contacts", R.drawable.ic_info, surfaceTeal) { pickContact() })
            l.addView(actionRow("Add typed name to list", R.drawable.ic_save, surface2) {
                val n = exceptionField.text.toString().trim()
                if (n.isBlank()) { toast("Enter a name"); return@actionRow }
                store.addContactException(n); toast("Added"); render()
            })
        }

        // ── Routine ───────────────────────────────────────────────────────────────
        l.addView(sec("Routine"))
        l.addView(tv("Tell Aria what you're usually doing at certain times, so it can decide whether to say you're busy.", 12f, muted).apply { setPadding(0, 0, 0, dp(6)) })
        store.routines().forEach { r ->
            val c = card(surface) {
                val row = LinearLayout(this@MainActivity).apply { gravity = Gravity.CENTER_VERTICAL }
                val col = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                }
                col.addView(tv(r.label, 14f, ink).apply { typeface = Typeface.DEFAULT_BOLD })
                col.addView(tv("${minToHHmm(r.startMinutes)} – ${minToHHmm(r.endMinutes)}", 12f, muted).apply { setPadding(0, dp(2), 0, 0) })
                row.addView(col)
                row.addView(tv("✕", 16f, terracotta))
                addView(row)
            }
            c.setOnClickListener { store.removeRoutine(r.id); toast("Removed"); render() }
            l.addView(c)
        }
        var newStart = 9 * 60
        var newEnd = 17 * 60
        val routineLabelField = field("Routine label (e.g. College, Sleep, Gym)")
        val startBtn = tv("Start: ${minToHHmm(newStart)}", 13f, ink).apply {
            background = shape(surface2, 12); setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        val endBtn = tv("End: ${minToHHmm(newEnd)}", 13f, ink).apply {
            background = shape(surface2, 12); setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        startBtn.setOnClickListener {
            TimePickerDialog(this, { _, hh, mm -> newStart = hh * 60 + mm; startBtn.text = "Start: ${minToHHmm(newStart)}" },
                newStart / 60, newStart % 60, true).show()
        }
        endBtn.setOnClickListener {
            TimePickerDialog(this, { _, hh, mm -> newEnd = hh * 60 + mm; endBtn.text = "End: ${minToHHmm(newEnd)}" },
                newEnd / 60, newEnd % 60, true).show()
        }
        l.addView(routineLabelField)
        val timeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(4), 0, dp(4)) }
        }
        timeRow.addView(startBtn, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(0, 0, dp(6), 0) })
        timeRow.addView(endBtn, LinearLayout.LayoutParams(0, -2, 1f))
        l.addView(timeRow)
        l.addView(actionRow("Add routine", R.drawable.ic_save, surfaceTeal) {
            val label = routineLabelField.text.toString().trim()
            if (label.isBlank()) { toast("Enter a label"); return@actionRow }
            store.addRoutine(label, newStart, newEnd)
            toast("Routine added"); render()
        })

        // ── Provider ──────────────────────────────────────────────────────────
        l.addView(sec("AI Provider"))
        val provRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = shape(surface, 13)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { setMargins(0, dp(4), 0, dp(4)) }
        }
        val groqBtn = tv("GROQ", 13f, ink).apply {
            typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
        }
        val gemBtn = tv("GEMINI", 13f, muted).apply {
            typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
        }
        fun syncProv() {
            val g = store.provider.equals("GROQ", true)
            groqBtn.background = shape(if (g) surfaceGreen else surface, 10)
            gemBtn.background  = shape(if (!g) surfaceTeal else surface, 10)
            groqBtn.setTextColor(if (g) ink else muted)
            gemBtn.setTextColor(if (!g) ink else muted)
        }
        groqBtn.setOnClickListener { store.provider = "GROQ";   syncProv() }
        gemBtn.setOnClickListener  { store.provider = "GEMINI"; syncProv() }
        provRow.addView(groqBtn); provRow.addView(gemBtn); syncProv(); l.addView(provRow)

        // Groq fields
        l.addView(sec("Groq"))
        val epField    = field("Endpoint URL", store.endpoint)
        val modelField = field("Model", store.model)
        val keyField   = field("API key", if (store.apiKey().isBlank()) "" else "••••••••••••", true)
        l.addView(epField); l.addView(modelField); l.addView(keyField)

        // Gemini fields
        l.addView(sec("Gemini"))
        val gmModel = field("Model", store.geminiModel)
        val gmKey   = field("API key", if (store.geminiApiKey().isBlank()) "" else "••••••••••••", true)
        l.addView(gmModel); l.addView(gmKey)

        // Reply behaviour
        l.addView(sec("Reply Behavior"))
        val promptField = field("System prompt", store.systemPrompt, multi = true)
        val markerField = field("Reply marker", store.marker)
        val minField    = field("Min delay (s)", store.minDelay.toString()).apply { inputType = InputType.TYPE_CLASS_NUMBER }
        val maxField    = field("Max delay (s)", store.maxDelay.toString()).apply { inputType = InputType.TYPE_CLASS_NUMBER }
        l.addView(promptField); l.addView(markerField); l.addView(minField); l.addView(maxField)

        // ── Conversation timing ──────────────────────────────────────────────────
        l.addView(sec("Conversation Timing"))
        l.addView(tv("If nobody has messaged in longer than the gap below, Aria opens with the introduction. Otherwise it just replies normally.", 12f, muted).apply { setPadding(0, 0, 0, dp(6)) })
        val introField = field("Introduction message", store.introMessage, multi = true)
        val gapField   = field("Re-intro gap (hours)", store.reIntroGapHours.toString()).apply { inputType = InputType.TYPE_CLASS_NUMBER }
        l.addView(introField); l.addView(gapField)

        // Save
        l.addView(sec("Save"))
        l.addView(actionRow("Save all settings", R.drawable.ic_save, surfaceGreen) {
            store.autoReply            = sw.isChecked
            store.suppressWaNotifications = supSw.isChecked
            store.endpoint             = epField.text.toString().trim().ifBlank { AriaStore.DEFAULT_ENDPOINT }
            store.model                = modelField.text.toString().trim().ifBlank { "openai/gpt-oss-120b" }
            if (!keyField.text.toString().startsWith("••")) store.setApiKey(keyField.text.toString())
            store.geminiModel          = gmModel.text.toString().trim().ifBlank { "gemini-2.5-flash" }
            if (!gmKey.text.toString().startsWith("••")) store.setGeminiApiKey(gmKey.text.toString())
            store.systemPrompt         = promptField.text.toString().trim().ifBlank { AriaStore.DEFAULT_PROMPT }
            store.marker               = markerField.text.toString()
            store.minDelay             = (minField.text.toString().toIntOrNull() ?: 2).coerceAtLeast(0)
            store.maxDelay             = (maxField.text.toString().toIntOrNull() ?: 5).coerceAtLeast(store.minDelay)
            store.replyToGroups        = groupSw.isChecked
            store.introMessage         = introField.text.toString().trim().ifBlank { AriaStore.DEFAULT_INTRO }
            store.reIntroGapHours      = (gapField.text.toString().toIntOrNull() ?: 5).coerceAtLeast(0)
            store.logEvent("Settings saved", true); toast("Saved ✓"); render()
        })
        l.addView(actionRow("Reset system prompt", R.drawable.ic_reset, surface2) {
            store.systemPrompt = AriaStore.DEFAULT_PROMPT; toast("Reset"); render()
        })
        l.addView(actionRow("Clear API keys", R.drawable.ic_trash, surfaceRed) {
            store.clearApiKey(); store.clearGeminiApiKey(); toast("Keys cleared"); render()
        })

        // Permissions
        l.addView(sec("Permissions"))
        l.addView(actionRow("Notification Access", R.drawable.ic_bell, surface2) { openNotifAccess() })
        l.addView(actionRow("Battery Optimization", R.drawable.ic_bolt, surface2) { reqBattery() })
        l.addView(actionRow("Contacts (${if (store.contactsPermissionGranted) "granted" else "not granted"})", R.drawable.ic_info, surface2) { reqContacts() })
        l.addView(actionRow("Restart Notification Listener", R.drawable.ic_reset, surface2) {
            AriaNotificationListener.rebind(this); toast("Requested — give it a few seconds")
        })
        l.addView(tv("If messages stop being captured (common on some phones' battery savers, or with the ringer on silent), tap the restart above, or open your phone's App Info → Battery for Aria and WhatsApp and allow unrestricted background activity / autostart.", 11f, muted).apply { setPadding(0, dp(6), 0, 0) })

        show(l)
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SCREEN 6 — DIAGNOSTICS (sub-page from Settings)
    // ══════════════════════════════════════════════════════════════════════════
    private fun diagnostics() {
        val l = shell("System Test", "Run each layer independently", back = { navigate(3) }, right = R.drawable.ic_info to { navigate(4) })

        val checks: List<Triple<Int, String, Pair<Boolean, () -> Unit>>> = listOf(
            Triple(R.drawable.ic_bell, "Notification Access", hasNotifAccess() to { openNotifAccess() }),
            Triple(R.drawable.ic_bolt, "Battery Optimization", battIgnored() to { reqBattery() }),
            Triple(R.drawable.ic_chat, "WhatsApp Listener", (hasNotifAccess() && store.lastTargetAt > 0L) to { AriaNotificationListener.rebind(this); toast("Listener restart requested") }),
            Triple(R.drawable.ic_api, "${if (store.provider.equals("GEMINI", true)) "Gemini" else "Groq"} API Connection",
                (store.hasApiKey() && store.lastError.isBlank()) to { navigate(2) }),
            Triple(R.drawable.ic_doc, "Response Generation",
                (store.lastReply != "No reply sent yet." && store.lastError.isBlank()) to { navigate(2) }),
            Triple(R.drawable.ic_reply, "Remote Reply (Simulated)", store.lastTargetReady to { directReplyTest() })
        )
        val rows = checks.map { (iconRes, name, state) ->
            val ok = state.first
            val trailing = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(tv(if (ok) "✓ " else "! ", 14f, if (ok) sage else terracotta).apply { typeface = Typeface.DEFAULT_BOLD })
                addView(tv(if (ok) "OK" else "Fix", 12f, if (ok) sage else terracotta).apply { typeface = Typeface.DEFAULT_BOLD })
            }
            settingRow(iconRes, name, chevron = false, trailing = trailing, tap = state.second)
        }
        l.addView(group(*rows.toTypedArray()))

        // ── Run Full Test ─────────────────────────────────────────────────────
        val groupSw = Switch(this).apply {
            text = "Simulate as a group message"
            setTextColor(muted); textSize = 12f
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(2), dp(6), 0, dp(2)) }
        }
        val msgField = EditText(this).apply {
            setText("Hi Aria, this is a test message."); setTextColor(ink); textSize = 14f
            isSingleLine = true; background = null; setPadding(0, 0, 0, 0)
        }
        fun runTest() = runSyntheticTest("TestUser", groupSw.isChecked,
            msgField.text.toString().trim().ifBlank { "Hi Aria, this is a test message." })

        l.addView(tv("Run Full Test", 15f, bg).apply {
            typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
            background = shape(sage, 14, sage)
            layoutParams = LinearLayout.LayoutParams(-1, dp(50)).apply { setMargins(0, dp(14), 0, dp(4)) }
            setOnClickListener { runTest() }
        })

        // ── Test message ──────────────────────────────────────────────────────
        l.addView(label("Test Message"))
        val sendRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = shape(surface, 14); setPadding(dp(14), dp(4), dp(6), dp(4))
            layoutParams = LinearLayout.LayoutParams(-1, dp(52)).apply { setMargins(0, dp(2), 0, dp(4)) }
        }
        sendRow.addView(msgField, LinearLayout.LayoutParams(0, -2, 1f))
        sendRow.addView(barButton(R.drawable.ic_send) { runTest() }.apply { setColorFilter(sage) }, LinearLayout.LayoutParams(dp(40), dp(40)))
        l.addView(sendRow)
        l.addView(groupSw)

        // ── Test result ───────────────────────────────────────────────────────
        l.addView(label("Test Result"))
        fun step(state: Int, text: String) {
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(2), dp(5), 0, dp(5)) }
            row.addView(tv(when (state) { 1 -> "✓"; -1 -> "✕"; else -> "…" }, 15f,
                when (state) { 1 -> sage; -1 -> terracotta; else -> muted }).apply { typeface = Typeface.DEFAULT_BOLD },
                LinearLayout.LayoutParams(dp(26), -2))
            row.addView(tv(text, 14f, ink))
            l.addView(row)
        }
        if (testStartedAt == 0L) {
            l.addView(tv("Run the test to see the result here.", 13f, muted).apply { setPadding(dp(2), dp(2), 0, dp(4)) })
        } else {
            val evs = store.events().mapNotNull { raw ->
                val p = raw.split('|', limit = 3)
                val ts = p.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
                if (ts < testStartedAt) null else Triple(ts, p.getOrElse(1) { "INFO" }, p.getOrElse(2) { "" })
            }
            val cap = evs.filter { it.third.startsWith("Captured synthetic") }.minByOrNull { it.first }
            val rep = evs.filter { it.third.startsWith("Reply delivered") }.minByOrNull { it.first }
            val fail = evs.firstOrNull { it.second == "FAIL" }
            val failed = fail != null && rep == null
            step(if (cap != null) 1 else 0, "Message captured")
            if (failed) {
                step(-1, "API failed: ${fail!!.third}")
            } else {
                val took = if (rep != null && cap != null) " (${String.format(Locale.getDefault(), "%.1fs", (rep.first - cap.first) / 1000.0)})" else ""
                step(if (rep != null) 1 else 0, "API response generated$took")
                step(if (rep != null) 1 else 0, "Reply sent (simulated)")
            }
            val replyMsg = store.history().filter { it.role == "assistant" && it.timestamp >= testStartedAt }.maxByOrNull { it.timestamp }
            if (replyMsg != null) {
                l.addView(card(surface, 14) {
                    addView(tv("“${cleanReply(replyMsg.text)}”", 14f, ink))
                    addView(autoTag(), LinearLayout.LayoutParams(-2, -2).apply { setMargins(0, dp(8), 0, 0) })
                })
            }
        }

        // ── Details ───────────────────────────────────────────────────────────
        l.addView(label("Details"))
        l.addView(infoCard("RemoteInput",
            if (store.lastTargetReady) store.lastTargetDescription else "No reply target captured yet",
            if (store.lastTargetReady) surfaceGreen else surface, R.drawable.ic_reply))
        l.addView(infoCard("Capture", store.lastCapture, surface, R.drawable.ic_bell))
        val err = store.lastError
        l.addView(infoCard("Last API Error",
            if (err.isBlank()) "None" else err,
            if (err.isBlank()) surface else surfaceRed, R.drawable.ic_warning))

        show(l)
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SCREEN 7 — FOLLOW-UPS (sub-page)
    // ══════════════════════════════════════════════════════════════════════════
    private val testSenderNames = setOf("testuser", "aria test contact")
    private fun isTestSender(name: String) = name.trim().lowercase() in testSenderNames

    private fun followUps() {
        val l = shell("Follow-ups", "", back = { navigate(0) })
        val tasks = store.followUps()

        if (tasks.isEmpty()) {
            l.addView(infoCard("None", "Aria has made no commitments yet.", surface, R.drawable.ic_bell))
        } else {
            val pending = tasks.filter { !it.done }
            val done    = tasks.filter { it.done }

            val realPending = pending.filter { !isTestSender(it.sender) }
            val testPending = pending.filter { isTestSender(it.sender) }

            fun renderContactBox(sender: String, contactTasks: List<AriaStore.FollowUpTask>) {
                val resolved = store.resolvedName(sender)
                val display = if (resolved != sender) resolved else sender
                val newest = contactTasks.maxByOrNull { it.createdAt }
                val c = card(surfaceGold) {
                    val row = LinearLayout(this@MainActivity).apply { gravity = Gravity.CENTER_VERTICAL }
                    val col = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                    }
                    col.addView(tv(display, 15f, ink).apply { typeface = Typeface.DEFAULT_BOLD })
                    col.addView(tv("${contactTasks.size} follow-up${if (contactTasks.size == 1) "" else "s"} pending", 11f, muted).apply { setPadding(0, dp(2), 0, 0) })
                    if (newest != null) col.addView(tv(newest.commitment, 13f, ink).apply { setPadding(0, dp(4), 0, 0) })
                    row.addView(col)
                    row.addView(tv("›", 18f, muted))
                    addView(row)
                }
                c.setOnClickListener { selectedChat = sender; navigate(5) }
                l.addView(c)
            }

            if (realPending.isNotEmpty()) {
                l.addView(sec("Pending (${realPending.size}) — tap a contact to view/complete"))
                realPending.groupBy { it.sender }.toSortedMap(compareBy { it.lowercase() }).forEach { (sender, contactTasks) ->
                    renderContactBox(sender, contactTasks)
                }
            }

            if (testPending.isNotEmpty()) {
                l.addView(sec("Test data — from Lab / synthetic tests, not real contacts"))
                testPending.groupBy { it.sender }.forEach { (sender, contactTasks) ->
                    renderContactBox(sender, contactTasks)
                }
            }

            if (done.isNotEmpty()) {
                l.addView(sec("Done (${done.size})"))
                done.takeLast(5).reversed().forEach { task ->
                    l.addView(card(surfaceGreen) {
                        val row = LinearLayout(this@MainActivity).apply { gravity = Gravity.CENTER_VERTICAL }
                        row.addView(tv("✓  ", 16f, sage))
                        val col = LinearLayout(this@MainActivity).apply {
                            orientation = LinearLayout.VERTICAL
                            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                        }
                        col.addView(tv(task.sender, 10f, muted).apply { typeface = Typeface.DEFAULT_BOLD })
                        col.addView(tv(task.commitment, 13f, muted).apply { setPadding(0, dp(2), 0, 0) })
                        row.addView(col)
                        addView(row)
                    })
                }
            }
        }

        l.addView(sec("Actions"))
        l.addView(actionRow("Clear completed", R.drawable.ic_trash, surface2) {
            store.clearDoneFollowUps(); FollowUpNotifier.refresh(this); toast("Cleared"); render()
        })
        show(l)
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SCREEN 4 — SYSTEM
    // ══════════════════════════════════════════════════════════════════════════
    private fun systemPage() {
        val l = shell("About", back = { navigate(3) })
        val ver = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: ""
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(0, dp(18), 0, dp(14)) }
        box.addView(ImageView(this).apply { setImageResource(R.drawable.ic_aria) }, LinearLayout.LayoutParams(dp(88), dp(88)))
        box.addView(tv("ARIA", 24f, ink).apply { typeface = Typeface.DEFAULT_BOLD; letterSpacing = .2f; setPadding(0, dp(10), 0, 0) })
        box.addView(tv("Your Silent Response System", 13f, muted).apply { setPadding(0, dp(4), 0, 0) })
        box.addView(tv("v$ver", 12f, muted).apply { setPadding(0, dp(2), 0, 0) })
        box.addView(tv("Built for You.", 13f, sage).apply { setPadding(0, dp(8), 0, 0) })
        l.addView(box, LinearLayout.LayoutParams(-1, -2))
        l.addView(infoCard("Security",    "API keys encrypted with Android Keystore AES-256-GCM. Notification text is untrusted input — never executed as instructions.", surface, R.drawable.ic_key))
        l.addView(infoCard("Pipeline",    "WA notification → dedup (key + content) → contact resolve → group/contact filter → burst engine → context window → AI generation → RemoteInput delivery → follow-up tag extraction.", surfaceGreen, R.drawable.ic_bolt))
        l.addView(infoCard("Compatibility","Android 8+ (API 26+). WA direct replies require WhatsApp to expose a RemoteInput action on the notification.", surface, R.drawable.ic_info))
        l.addView(sec("Actions"))
        l.addView(actionRow("System Test", R.drawable.ic_activity, surface2) { navigate(6) })
        show(l)
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SCREEN 9 — LOGS
    // ══════════════════════════════════════════════════════════════════════════
    private fun logsPage() {
        val l = shell("Logs", menu = true, right = R.drawable.ic_info to { navigate(4) })
        val chips = LinearLayout(this).apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(6), 0, dp(10)) } }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        l.addView(chips); l.addView(box)

        data class LogItem(val ts: Long, val kind: String, val title: String, val detail: String)
        val capRe = Regex("^Captured (?:synthetic|WhatsApp) notification from (.*?)(?: \\u2014 (.*))?$", RegexOption.DOT_MATCHES_ALL)
        val repRe = Regex("^Reply delivered through RemoteInput(?: to (.*))?$")

        fun fill() {
            chips.removeAllViews()
            listOf("All", "Captured", "Replied", "Errors").forEach { f ->
                val on = f == logFilter
                chips.addView(tv(f, 12f, if (on) bg else ink).apply {
                    typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
                    setPadding(dp(16), dp(7), dp(16), dp(7))
                    background = shape(if (on) sage else surface, 18, if (on) sage else border)
                    setOnClickListener { logFilter = f; fill() }
                }, LinearLayout.LayoutParams(-2, -2).apply { setMargins(0, 0, dp(8), 0) })
            }
            box.removeAllViews()
            val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
            val items = store.events().mapNotNull { raw ->
                val p = raw.split('|', limit = 3)
                val ts = p.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
                val tag = p.getOrElse(1) { "INFO" }
                val msg = p.getOrElse(2) { raw }
                val capM = capRe.find(msg)
                val repM = repRe.find(msg)
                when {
                    tag == "FAIL" -> LogItem(ts, "Errors", "Error", msg)
                    capM != null -> LogItem(ts, "Captured", "Message captured",
                        "From: ${capM.groupValues[1]}" + (capM.groupValues[2].takeIf { it.isNotBlank() }?.let { "\n$it" } ?: ""))
                    repM != null -> LogItem(ts, "Replied", "Reply sent", repM.groupValues[1].takeIf { it.isNotBlank() }?.let { "To: $it" } ?: "")
                    msg.startsWith("Direct reply sent") -> LogItem(ts, "Replied", "Reply sent", "Direct test")
                    msg.startsWith("RemoteInput target detected") -> LogItem(ts, "Success", "Reply target ready", "RemoteInput detected")
                    msg.startsWith("Skipped auto-reply") -> LogItem(ts, "Other", "Skipped", msg.removePrefix("Skipped auto-reply \u2014 ").trim())
                    tag == "OK" -> LogItem(ts, "Success", "Event", msg)
                    else -> LogItem(ts, "Other", "Event", msg)
                }
            }.filter { logFilter == "All" || it.kind == logFilter }.take(80)

            if (items.isEmpty()) {
                box.addView(infoCard("No events", "Nothing logged here yet. Messages and replies show up as they happen.", surface, R.drawable.ic_activity))
            } else {
                val list = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = shape(surface, 16); setPadding(dp(14), dp(4), dp(14), dp(4))
                }
                items.forEachIndexed { idx, item ->
                    if (idx > 0) list.addView(View(this).apply { setBackgroundColor(border); alpha = .6f }, LinearLayout.LayoutParams(-1, 1))
                    val row = LinearLayout(this).apply { setPadding(0, dp(12), 0, dp(12)) }
                    row.addView(tv(timeFmt.format(Date(item.ts)), 12f, muted), LinearLayout.LayoutParams(dp(46), -2))
                    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                    col.addView(tv(item.title, 14f, if (item.kind == "Errors") terracotta else ink).apply { typeface = Typeface.DEFAULT_BOLD })
                    if (item.detail.isNotBlank()) col.addView(tv(item.detail, 12f, muted).apply { setPadding(0, dp(3), 0, 0) })
                    row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
                    if (item.kind != "Other") row.addView(pill(if (item.kind == "Errors") "Error" else item.kind, item.kind != "Errors"),
                        LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(8), 0, 0, 0) })
                    list.addView(row)
                }
                box.addView(list)
            }
            box.addView(actionRow("Clear logs", R.drawable.ic_trash, surface2) { store.clearEvents(); toast("Cleared"); fill() })
        }
        fill()
        show(l)
    }

    // ── Helpers ───────────────────────────────────────────────────────────────
    private fun ago(ts: Long): String {
        val m = ((System.currentTimeMillis() - ts) / 60000L).coerceAtLeast(0L)
        return when {
            m < 1L -> "now"
            m < 60L -> "$m min"
            m < 1440L -> "${m / 60L} hr"
            else -> "${m / 1440L} d"
        }
    }

    /** Aria's stored replies start with the "Automated Response" marker; hide it in the UI. */
    private fun cleanReply(t: String) = t.removePrefix(store.marker).trim()

    private fun avatar(name: String, size: Int = 44): TextView = TextView(this).apply {
        text = name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "?"
        textSize = 16f; setTextColor(sage); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
        val tints = intArrayOf(Color.rgb(16, 60, 46), Color.rgb(18, 50, 62), Color.rgb(50, 52, 28), Color.rgb(58, 36, 50), Color.rgb(28, 44, 66))
        background = GradientDrawable().apply {
            this.shape = GradientDrawable.OVAL
            setColor(tints[(name.hashCode() and 0x7fffffff) % tints.size])
            setStroke(dp(1), border)
        }
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    }

    private fun runSyntheticTest(sender: String = "TestUser", isGroup: Boolean = false,
                                 message: String = "Hello Aria, this is a synthetic capture test.") {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
            toast("Allow notifications then try again"); return
        }
        if (!hasNotifAccess()) { openNotifAccess(); toast("Grant Notification Access then try again"); return }
        if (!store.hasApiKey()) { navigate(3); toast("Add an API key first"); return }
        store.lastError = ""; store.lastTargetReady = false
        testStartedAt = System.currentTimeMillis()
        store.logEvent("Synthetic test posted${if (isGroup) " (simulated group)" else ""} — sender: $sender", null)
        AriaTestNotification.post(this, sender, message, isGroup)
        toast("Test message posted")
        render()
        // the real pipeline answers asynchronously; refresh the result a few times
        listOf(1500L, 3500L, 7000L, 12000L).forEach { ms ->
            page.postDelayed({ if (screen == 6) render() }, ms)
        }
    }

    private fun directReplyTest() {
        if (!store.lastTargetReady) { toast("No RemoteInput target captured yet"); return }
        Thread {
            val ok = AriaNotificationListener.sendDirectReply(this, "Aria direct responder test")
            runOnUiThread {
                if (ok) { store.lastReply = "Aria direct responder test"; store.logEvent("Direct reply sent", true); toast("Sent") }
                else { store.lastError = "No active RemoteInput target"; toast("Failed") }
                render()
            }
        }.start()
    }

    private fun activeModel()    = if (store.provider.equals("GEMINI", true)) store.geminiModel else store.model
    private fun hasNotifAccess() = (Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: "").contains(packageName)
    private fun openNotifAccess()= startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
    private fun battIgnored()    = (getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(packageName)
    private fun reqBattery() {
        runCatching { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }
            .onFailure { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
    }
    private fun reqContacts() = ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.READ_CONTACTS), REQ_CONTACTS)
    private fun formatTime(ts: Long) = SimpleDateFormat("dd MMM • HH:mm", Locale.getDefault()).format(Date(ts))
    private fun minToHHmm(m: Int) = String.format(Locale.getDefault(), "%02d:%02d", (m / 60) % 24, m % 60)
    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()
}
