package com.beso.tv

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AppEntry(val pkg: String, val label: String, val launch: Intent, val info: ResolveInfo)

class MainActivity : Activity() {

    private lateinit var s: Scale
    private val handler = Handler(Looper.getMainLooper())
    private var apps: List<AppEntry> = emptyList()
    private var builtSignature = ""

    private lateinit var dateText: TextView
    private lateinit var hijriText: TextView
    private lateinit var wifiIcon: WifiIcon
    private lateinit var wifiText: TextView
    private lateinit var ramText: TextView
    private lateinit var cityText: TextView
    private lateinit var adhanText: TextView
    private val prayerCards = ArrayList<LinearLayout>()
    private val prayerTimes = ArrayList<TextView>()
    private val prayerNames = ArrayList<TextView>()
    private val prayerNotes = ArrayList<TextView>()
    private lateinit var favRow: LinearLayout
    private lateinit var favEmpty: TextView
    private lateinit var appsGrid: LinearLayout
    private lateinit var appsCount: TextView

    private val tick = object : Runnable {
        override fun run() {
            refreshStatus()
            handler.postDelayed(this, 20_000L)
        }
    }

    private val pkgReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { loadApps(); rebuildApps(force = true) }
    }

    // ---------------------------------------------------------------- lifecycle

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        s = Scale(this)
        setContentView(buildRoot())
        if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), 1)
        }
        AdhanScheduler.scheduleNext(this)
        registerReceiver(pkgReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED); addDataScheme("package")
        })
    }

    override fun onResume() {
        super.onResume()
        loadApps()
        rebuildApps(force = false)
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        super.onPause()
    }

    override fun onDestroy() {
        try { unregisterReceiver(pkgReceiver) } catch (e: Exception) { }
        super.onDestroy()
    }

    @Deprecated("Launcher: Back does nothing on the home screen")
    override fun onBackPressed() { }

    // ---------------------------------------------------------------- helpers

    private fun px(v: Float) = s.px(v)
    private fun tv(t: CharSequence, size: Float, color: Int = Color.WHITE, bold: Boolean = false) = TextView(this).apply {
        text = t; setTextColor(color); setTextSize(TypedValue.COMPLEX_UNIT_PX, s.pxf(size))
        includeFontPadding = false
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        setShadowLayer(s.pxf(8f), 0f, s.pxf(2f), Color.argb(110, 0, 0, 0))
    }
    private fun lp(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)
    private fun LinearLayout.LayoutParams.margins(l: Float = 0f, t: Float = 0f, r: Float = 0f, b: Float = 0f) =
        apply { setMargins(px(l), px(t), px(r), px(b)) }

    /** Focus look for any focusable box: grow a bit and get a golden border + glow. */
    private fun focusable(v: View, normal: Drawable, focused: Drawable) {
        v.isFocusable = true; v.isClickable = true
        v.background = normal
        v.setOnFocusChangeListener { view, has ->
            view.background = if (has) focused else normal
            view.animate().scaleX(if (has) 1.07f else 1f).scaleY(if (has) 1.07f else 1f).setDuration(140).start()
            view.elevation = if (has) s.pxf(18f) else 0f
        }
    }

    // ---------------------------------------------------------------- layout

    private fun buildRoot(): View {
        val root = FrameLayout(this)
        root.addView(ImageView(this).apply {
            setImageResource(R.drawable.bg_marble); scaleType = ImageView.ScaleType.CENTER_CROP
        }, FrameLayout.LayoutParams(-1, -1))
        root.addView(View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.argb(160, 6, 10, 24), Color.argb(80, 6, 10, 24), Color.argb(140, 6, 10, 24), Color.argb(210, 6, 10, 24))
            )
        }, FrameLayout.LayoutParams(-1, -1))

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(80f), px(44f), px(80f), 0)
        }
        content.addView(topBar(), lp(-1, px(88f)))
        content.addView(prayerPanel(), lp(-1, px(150f)).margins(t = 26f))

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false; isFillViewport = true; clipToPadding = false
            setPadding(0, px(10f), 0, px(40f))
        }
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false }
        inner.addView(tv("Favorites", 24f, bold = true), lp(-2, -2).margins(t = 16f, b = 12f))
        favRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; clipChildren = false }
        inner.addView(favRow, lp(-1, px(150f)))
        favEmpty = tv("Hold OK on any app below to add it here", 18f, Pal.MUTED)
        inner.addView(favEmpty, lp(-2, -2).margins(t = 4f))

        val appsHead = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM }
        appsHead.addView(tv("All Apps", 24f, bold = true))
        appsCount = tv("", 17f, Pal.MUTED)
        appsHead.addView(appsCount, lp(-2, -2).margins(l = 14f))
        inner.addView(appsHead, lp(-1, -2).margins(t = 26f, b = 12f))
        appsGrid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; clipChildren = false }
        inner.addView(appsGrid, lp(-1, -2))
        scroll.addView(inner, FrameLayout.LayoutParams(-1, -2))
        content.addView(scroll, lp(-1, 0, 1f))

        root.addView(content, FrameLayout.LayoutParams(-1, -1))
        return root
    }

    private fun topBar(): View {
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }

        val logoBox = FrameLayout(this).apply { background = gradient(s.pxf(16f), Pal.RED, Pal.YELLOW, Pal.TEAL) }
        logoBox.addView(tv("B", 28f, Color.rgb(10, 15, 31), true).apply { gravity = Gravity.CENTER; setShadowLayer(0f, 0f, 0f, 0) },
            FrameLayout.LayoutParams(-1, -1))
        bar.addView(logoBox, lp(px(56f), px(56f)))
        val name = SpannableString("BESO TV").apply {
            setSpan(ForegroundColorSpan(Pal.YELLOW), 5, 7, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        bar.addView(tv(name, 36f, bold = true), lp(-2, -2).margins(l = 16f))
        bar.addView(View(this), lp(0, 1, 1f))

        val dates = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END }
        dateText = tv("", 22f, bold = true).apply { gravity = Gravity.END }
        hijriText = tv("", 18f, Pal.MUTED).apply { gravity = Gravity.END }
        dates.addView(dateText); dates.addView(hijriText, lp(-2, -2).margins(t = 6f))
        bar.addView(dates)

        val clock = TextClock(this).apply {
            format24Hour = "HH:mm"; format12Hour = "HH:mm"
            setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_PX, s.pxf(72f))
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL); includeFontPadding = false
            setShadowLayer(s.pxf(10f), 0f, s.pxf(2f), Color.argb(110, 0, 0, 0))
        }
        bar.addView(clock, lp(-2, -2).margins(l = 28f, r = 28f))

        // Wi-Fi pill
        val wifi = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = roundRect(Pal.GLASS, s.pxf(16f), Pal.GLASS_LINE, px(1f))
            setPadding(px(18f), 0, px(18f), 0)
        }
        wifiIcon = WifiIcon(this)
        wifi.addView(wifiIcon, lp(px(30f), px(30f)))
        wifiText = tv("Wi-Fi", 18f)
        wifi.addView(wifiText, lp(-2, -2).margins(l = 10f))
        bar.addView(wifi, lp(-2, px(56f)))

        // Close all apps
        val close = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(px(18f), 0, px(18f), 0)
        }
        focusable(close,
            gradient(s.pxf(16f), Pal.RED, Pal.ORANGE).apply { setStroke(px(2f), Pal.YELLOW) },
            gradient(s.pxf(16f), Pal.RED, Pal.ORANGE).apply { setStroke(px(4f), Color.WHITE) })
        close.addView(CloseAllIcon(this), lp(px(28f), px(28f)))
        ramText = tv("Close all", 18f, bold = true)
        close.addView(ramText, lp(-2, -2).margins(l = 10f))
        close.setOnClickListener { closeAll() }
        bar.addView(close, lp(-2, px(56f)).margins(l = 12f))

        // Settings gear: click = Android settings, hold = BESO settings
        val gear = FrameLayout(this)
        focusable(gear,
            roundRect(Pal.GLASS, s.pxf(16f), Pal.GLASS_LINE, px(1f)),
            roundRect(Color.argb(200, 30, 159, 180), s.pxf(16f), Color.WHITE, px(3f)))
        gear.addView(GearIcon(this), FrameLayout.LayoutParams(px(30f), px(30f), Gravity.CENTER))
        gear.setOnClickListener { openAndroidSettings() }
        gear.setOnLongClickListener { besoSettings(); true }
        bar.addView(gear, lp(px(56f), px(56f)).margins(l = 12f))
        return bar
    }

    private fun prayerPanel(): View {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = roundRect(Color.argb(148, 8, 12, 26), s.pxf(24f), Color.argb(30, 255, 255, 255), px(1f))
            setPadding(px(20f), px(16f), px(20f), px(16f))
        }
        val label = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL }
        label.addView(tv("Prayer Times", 24f, bold = true))
        cityText = tv("", 16f, Pal.MUTED); label.addView(cityText, lp(-2, -2).margins(t = 8f))
        adhanText = tv("", 15f, Pal.YELLOW, true); label.addView(adhanText, lp(-2, -2).margins(t = 6f))
        panel.addView(label, lp(px(210f), -1).margins(l = 8f))

        for (i in 0 until 6) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(px(18f), px(8f), px(18f), px(8f))
            }
            val n = tv(PrayerTimes.NAMES[i], 18f, Pal.MUTED, true)
            val t = tv("--:--", 38f).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
            val note = tv("", 15f, bold = true)
            card.addView(n); card.addView(t, lp(-2, -2).margins(t = 4f)); card.addView(note, lp(-2, -2).margins(t = 2f))
            panel.addView(card, lp(0, -1, 1f).margins(l = 14f))
            prayerCards.add(card); prayerNames.add(n); prayerTimes.add(t); prayerNotes.add(note)
        }
        return panel
    }

    // ---------------------------------------------------------------- status (clock, prayers, wifi, RAM)

    private fun refreshStatus() {
        dateText.text = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.US).format(Date())
        hijriText.text = PrayerTimes.hijri()
        val city = Prefs.city(this)
        cityText.text = city.name
        adhanText.text = if (Prefs.adhanOn(this)) "Adhan sound on" else "Adhan off"

        val times = PrayerTimes.today(this)
        val (nextIdx, nextTime) = PrayerTimes.next(this)
        val fmt = SimpleDateFormat("HH:mm", Locale.US)
        val nextIsToday = times.contains(nextTime)
        for (i in 0 until 6) {
            prayerTimes[i].text = fmt.format(Date(times[i]))
            val hot = i == nextIdx && (nextIsToday || i == 0)
            prayerCards[i].background = if (hot)
                gradient(s.pxf(18f), Pal.RED, Pal.ORANGE, Pal.AMBER).apply { setStroke(px(2f), Color.rgb(255, 224, 138)) }
            else roundRect(Color.argb(16, 255, 255, 255), s.pxf(18f), Color.argb(26, 255, 255, 255), px(1f))
            prayerNames[i].setTextColor(if (hot) Color.WHITE else Pal.MUTED)
            prayerNotes[i].text = if (hot) "Next · " + PrayerTimes.countdown(nextTime) else ""
            prayerNotes[i].visibility = if (hot) View.VISIBLE else View.GONE
        }
        refreshWifi()
        ramText.text = "Close all · ${freeMb()} MB free"
    }

    @Suppress("DEPRECATION")
    private fun refreshWifi() {
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val ni = cm.activeNetworkInfo
            when {
                ni == null || !ni.isConnected -> { wifiIcon.level = -1; wifiText.text = "Offline" }
                ni.type == ConnectivityManager.TYPE_ETHERNET -> { wifiIcon.level = 9; wifiText.text = "Ethernet" }
                else -> {
                    val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                    val info = wm.connectionInfo
                    wifiIcon.level = WifiManager.calculateSignalLevel(info.rssi, 5)
                    val ssid = (info.ssid ?: "").trim('"')
                    wifiText.text = if (ssid.isBlank() || ssid.contains("unknown")) "Wi-Fi" else ssid
                }
            }
        } catch (e: Exception) {
            wifiText.text = "Wi-Fi"
        }
    }

    private fun freeMb(): Long {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo(); am.getMemoryInfo(mi)
        return mi.availMem / 1_048_576L
    }

    private fun closeAll() {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val before = freeMb()
        for (ai in packageManager.getInstalledApplications(0)) {
            if (ai.packageName == packageName) continue
            try { am.killBackgroundProcesses(ai.packageName) } catch (e: Exception) { }
        }
        ramText.text = "Closing…"
        handler.postDelayed({
            val after = freeMb()
            ramText.text = "Close all · $after MB free"
            val freed = (after - before).coerceAtLeast(0)
            Toast.makeText(this, "Background apps closed · $freed MB freed", Toast.LENGTH_LONG).show()
        }, 1500)
    }

    // ---------------------------------------------------------------- apps

    private fun loadApps() {
        val pm = packageManager
        val map = LinkedHashMap<String, AppEntry>()
        for (cat in listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
            val q = Intent(Intent.ACTION_MAIN).addCategory(cat)
            for (ri in pm.queryIntentActivities(q, 0)) {
                val pkg = ri.activityInfo.packageName
                if (pkg == packageName || map.containsKey(pkg)) continue
                val launch = Intent(Intent.ACTION_MAIN).addCategory(cat)
                    .setClassName(pkg, ri.activityInfo.name)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                map[pkg] = AppEntry(pkg, ri.loadLabel(pm).toString(), launch, ri)
            }
        }
        apps = map.values.sortedBy { it.label.lowercase(Locale.ROOT) }
    }

    private fun rebuildApps(force: Boolean) {
        val favs = Prefs.favorites(this)
        val hidden = Prefs.hidden(this)
        val showHidden = Prefs.showHidden(this)
        val sig = apps.joinToString(",") { it.pkg } + "|" + favs + "|" + hidden + "|" + showHidden
        if (!force && sig == builtSignature) return
        builtSignature = sig

        // favorites
        favRow.removeAllViews()
        val byPkg = apps.associateBy { it.pkg }
        val favApps = favs.mapNotNull { byPkg[it] }.take(6)
        favApps.forEachIndexed { i, a ->
            val tile = bigTile(a, Pal.TILE_COLORS[i % Pal.TILE_COLORS.size])
            favRow.addView(tile, lp(0, -1, 1f).margins(r = if (i < 5) 24f else 0f))
        }
        for (k in favApps.size until 6) favRow.addView(View(this), lp(0, -1, 1f).margins(r = if (k < 5) 24f else 0f))
        favRow.visibility = if (favApps.isEmpty()) View.GONE else View.VISIBLE
        favEmpty.visibility = if (favApps.isEmpty()) View.VISIBLE else View.GONE

        // grid
        appsGrid.removeAllViews()
        val shown = apps.filter { showHidden || it.pkg !in hidden }
        appsCount.text = "${shown.size} apps · hold OK for options · hold ⚙ for BESO settings"
        val cols = 8
        var row: LinearLayout? = null
        shown.forEachIndexed { i, a ->
            if (i % cols == 0) {
                row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; clipChildren = false }
                appsGrid.addView(row, lp(-1, px(124f)).margins(b = 14f))
            }
            row!!.addView(smallTile(a, a.pkg in hidden), lp(0, -1, 1f).margins(r = if (i % cols < cols - 1) 14f else 0f))
        }
        val left = shown.size % cols
        if (left > 0) for (k in left until cols) row!!.addView(View(this), lp(0, -1, 1f).margins(r = if (k < cols - 1) 14f else 0f))

        val first: View? = if (favRow.childCount > 0 && favApps.isNotEmpty()) favRow.getChildAt(0)
            else (appsGrid.getChildAt(0) as? ViewGroup)?.getChildAt(0)
        if (currentFocus == null || currentFocus?.isAttachedToWindow != true) first?.requestFocus()
    }

    private fun banner(a: AppEntry): Drawable? = try {
        a.info.activityInfo.loadBanner(packageManager) ?: a.info.activityInfo.applicationInfo.loadBanner(packageManager)
    } catch (e: Exception) { null }

    private fun bigTile(a: AppEntry, color: Int): View {
        val tile = FrameLayout(this).apply { setPadding(px(10f), px(10f), px(10f), px(10f)) }
        focusable(tile,
            gradient(s.pxf(22f), color, Color.argb(255, Color.red(color) / 2 + 40, Color.green(color) / 2 + 30, Color.blue(color) / 2 + 40))
                .apply { setStroke(px(1f), Color.argb(46, 255, 255, 255)) },
            gradient(s.pxf(22f), color, Pal.AMBER).apply { setStroke(px(4f), Pal.YELLOW) })
        val b = banner(a)
        if (b != null) {
            tile.addView(ImageView(this).apply { setImageDrawable(b); scaleType = ImageView.ScaleType.FIT_CENTER },
                FrameLayout.LayoutParams(-1, -1))
        } else {
            tile.addView(ImageView(this).apply { setImageDrawable(a.info.loadIcon(packageManager)) },
                FrameLayout.LayoutParams(px(64f), px(64f), Gravity.TOP or Gravity.START))
            tile.addView(tv(a.label, 22f, bold = true).apply { maxLines = 1 },
                FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM or Gravity.START).apply { setMargins(px(6f), 0, 0, px(4f)) })
        }
        tile.setOnClickListener { launch(a) }
        tile.setOnLongClickListener { appMenu(a); true }
        return tile
    }

    private fun smallTile(a: AppEntry, isHidden: Boolean): View {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setPadding(px(8f), px(8f), px(8f), px(8f))
            alpha = if (isHidden) 0.5f else 1f
        }
        focusable(tile,
            roundRect(Color.argb(140, 8, 12, 26), s.pxf(18f), Color.argb(30, 255, 255, 255), px(1f)),
            roundRect(Color.argb(220, 21, 94, 140), s.pxf(18f), Pal.YELLOW, px(3f)))
        val b = banner(a)
        if (b != null) {
            tile.addView(ImageView(this).apply { setImageDrawable(b); scaleType = ImageView.ScaleType.FIT_CENTER }, lp(-1, 0, 1f))
        } else {
            tile.addView(ImageView(this).apply { setImageDrawable(a.info.loadIcon(packageManager)) }, lp(px(56f), px(56f)))
            tile.addView(tv(a.label, 16f).apply { maxLines = 1; gravity = Gravity.CENTER }, lp(-1, -2).margins(t = 8f))
        }
        tile.setOnClickListener { launch(a) }
        tile.setOnLongClickListener { appMenu(a); true }
        return tile
    }

    private fun launch(a: AppEntry) {
        try { startActivity(a.launch) } catch (e: Exception) {
            packageManager.getLaunchIntentForPackage(a.pkg)?.let { startActivity(it) }
                ?: Toast.makeText(this, "Can't open ${a.label}", Toast.LENGTH_SHORT).show()
        }
    }

    // ---------------------------------------------------------------- menus

    private class Item(val label: String, val action: () -> Unit)

    private fun dialog(title: String, items: List<Item>) {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title)
            .setItems(items.map { it.label }.toTypedArray()) { _, w -> items[w].action() }
            .show()
    }

    private fun appMenu(a: AppEntry) {
        val favs = Prefs.favorites(this)
        val hidden = Prefs.hidden(this)
        val idx = favs.indexOf(a.pkg)
        val items = ArrayList<Item>()
        if (idx >= 0) {
            items.add(Item("Remove from Favorites") { favs.remove(a.pkg); saveFavs(favs) })
            if (idx > 0) items.add(Item("Move left") { favs.removeAt(idx); favs.add(idx - 1, a.pkg); saveFavs(favs) })
            if (idx < favs.size - 1) items.add(Item("Move right") { favs.removeAt(idx); favs.add(idx + 1, a.pkg); saveFavs(favs) })
        } else {
            items.add(Item("Add to Favorites") {
                if (favs.size >= 6) Toast.makeText(this, "Favorites are full (6). Remove one first.", Toast.LENGTH_LONG).show()
                else { favs.add(a.pkg); saveFavs(favs) }
            })
        }
        if (a.pkg in hidden) items.add(Item("Unhide app") { hidden.remove(a.pkg); Prefs.setHidden(this, hidden); rebuildApps(true) })
        else items.add(Item("Hide app") { hidden.add(a.pkg); Prefs.setHidden(this, hidden); rebuildApps(true) })
        items.add(Item("App info") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.pkg}")))
        })
        items.add(Item("Uninstall") { startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${a.pkg}"))) })
        dialog(a.label, items)
    }

    private fun saveFavs(favs: List<String>) {
        Prefs.setFavorites(this, favs); rebuildApps(true)
    }

    private fun openAndroidSettings() {
        try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (e: Exception) {
            Toast.makeText(this, "Settings not available", Toast.LENGTH_SHORT).show()
        }
    }

    private fun besoSettings() {
        val c = this
        val items = listOf(
            Item("City: ${Prefs.city(c).name}") {
                dialog("Prayer times city", Cities.list.map { city ->
                    Item(city.name) { Prefs.setCity(c, city.name); AdhanScheduler.scheduleNext(c); refreshStatus() }
                })
            },
            Item("Adhan sound: ${if (Prefs.adhanOn(c)) "On" else "Off"}") {
                Prefs.setAdhan(c, !Prefs.adhanOn(c)); AdhanScheduler.scheduleNext(c); refreshStatus()
            },
            Item("Test adhan now") {
                startActivity(Intent(c, AdhanActivity::class.java).putExtra("idx", PrayerTimes.next(c).first))
            },
            Item("Show hidden apps: ${if (Prefs.showHidden(c)) "On" else "Off"}") {
                Prefs.setShowHidden(c, !Prefs.showHidden(c)); rebuildApps(true)
            },
            Item("Screensaver settings") {
                try { startActivity(Intent(Settings.ACTION_DREAM_SETTINGS)) } catch (e: Exception) { openAndroidSettings() }
            },
            Item("Android settings") { openAndroidSettings() },
            Item("About BESO TV") {
                val f = AdhanScheduler.adhanFile()
                AlertDialog.Builder(c, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("BESO TV 1.0")
                    .setMessage(
                        "Adhan file: " + (f?.absolutePath ?: "not found — put adhan.mp3 in the BESO folder") +
                            "\nScreensaver videos: BESO/screensaver/*.mp4"
                    )
                    .setPositiveButton("OK", null).show()
            },
        )
        dialog("BESO TV settings", items)
    }
}
