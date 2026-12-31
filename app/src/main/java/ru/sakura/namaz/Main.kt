package ru.sakura.namaz
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.*
import android.graphics.drawable.ColorDrawable
import android.view.animation.OvershootInterpolator
import android.content.*
import android.content.pm.PackageManager
import android.hardware.*
import android.location.*
import android.content.res.ColorStateList
import android.media.AudioManager
import android.graphics.drawable.GradientDrawable
import android.media.RingtoneManager
import android.net.Uri
import android.os.*
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.provider.OpenableColumns
import android.view.*
import android.widget.*
import java.io.File

class Main : Activity() {
    private var prayer = 0
    private var tab = 0
    private var slide = 0
    private var located = false
    private var sensor: SensorEventListener? = null
    private val sensors get() = getSystemService(SENSOR_SERVICE) as SensorManager
    private fun stopCompass() { sensor?.let { sensors.unregisterListener(it) }; sensor = null }
    override fun onPause() { super.onPause(); stopCompass() }
    private val moving = mutableListOf<ObjectAnimator>()
    private val glass get() = prefs().getInt("color", 1) == 6
    private lateinit var p: IntArray
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(b: Bundle?) {
        p = palette()
        setTheme(if (p[6] == 1) android.R.style.Theme_Material_NoActionBar else android.R.style.Theme_Material_Light_NoActionBar)
        super.onCreate(b)
        volumeControlStream = AudioManager.STREAM_RING
        prayer = b?.getInt("p") ?: 0
        tab = b?.getInt("tab") ?: 0
        if (b == null && Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 0)
    }
    override fun onSaveInstanceState(b: Bundle) { super.onSaveInstanceState(b); b.putInt("p", prayer); b.putInt("tab", tab) }
    override fun onResume() { super.onResume(); draw() }
    override fun onRequestPermissionsResult(r: Int, p: Array<String>, g: IntArray) { draw() }

    private fun text(s: CharSequence, size: Float, c: Int = p[3]) = TextView(this).apply { text = s; textSize = size; setTextColor(c) }
    private fun round(c: Int) = GradientDrawable().apply { cornerRadius = dp(if (glass) 34 else 20).toFloat(); setColor(c); if (glass && c != 0) setStroke(dp(1), 0x66FFFFFF) }

    private fun draw() {
        refresh()
        stopCompass()
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(20), dp(20), dp(20)) }
        fun row(title: String, sub: String?, right: String, hi: Boolean, click: () -> Unit) {
            val left = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(title, 18f))
                if (sub != null) addView(text(sub, 13f, p[3] and 0x00FFFFFF or (0x99 shl 24)))
            }
            val r = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(72)
                setPadding(dp(20), dp(12), dp(20), dp(12))
                background = round(if (hi) p[2] else p[1])
                setOnClickListener { click() }
                setOnTouchListener { v, e ->
                    val down = e.action == MotionEvent.ACTION_DOWN || e.action == MotionEvent.ACTION_MOVE
                    v.animate().scaleX(if (down) .95f else 1f).scaleY(if (down) .92f else 1f).setStartDelay(0).setInterpolator(OvershootInterpolator(3f)).setDuration(220)
                    false
                }
                addView(left, LinearLayout.LayoutParams(0, -2, 1f))
                addView(text(right, 18f, p[4]))
                alpha = 0f; translationY = dp(12).toFloat()
                animate().alpha(1f).translationY(0f).setStartDelay(list.childCount * 50L).setDuration(350)
            }
            list.addView(r, LinearLayout.LayoutParams(-1, if (tab == 0) 0 else -2, if (tab == 0) 1f else 0f).apply { topMargin = dp(12) })
        }
        fun header(title: CharSequence, sub: String) {
            list.addView(text(title, 30f, p[4]))
            list.addView(text(sub, 14f), LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4); bottomMargin = dp(8) })
        }
        if (tab == 0) {
            val n = next()
            val title = SpannableString("☾ ${NAMES[n.i]} ${n.times[n.i]}")
            title.setSpan(ForegroundColorSpan(p[5]), 0, 1, 0)
            header(title, "Хасавюрт · следующий намаз")
            val timer = Chronometer(this).apply {
                textSize = 30f; setTextColor(p[4]); fontFeatureSettings = "tnum"
                isCountDown = true
                base = SystemClock.elapsedRealtime() + n.at - System.currentTimeMillis()
                setOnChronometerTickListener { if (SystemClock.elapsedRealtime() >= it.base) { it.stop(); draw() } }
                start()
            }
            timer.textSize = 44f; timer.setTextColor(p[0]); timer.gravity = Gravity.CENTER
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(20), dp(12), dp(20), dp(12))
                background = round(p[4])
                addView(text("до намаза осталось", 13f, p[0]))
                addView(timer)
            }
            list.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4); bottomMargin = dp(12) })
            NAMES.forEachIndexed { i, name ->
                val md = mode(i)
                val label = when { md == "off" -> "выкл"; md == "vib" -> "вибро"; md.startsWith("a:") -> "азан"; else -> "звук" }
                row(name, label, n.times[i], i == n.i) { prayer = i; choose() }
            }
        } else if (tab == 1) {
            header("Счётчик", "Нажимайте на круг")
            counter(list, ::row)
        } else if (tab == 2) {
            header("Кибла", "Держите телефон горизонтально")
            qibla(list)
        } else {
            header("Оформление", "Цвет и режим")
            val chosen = prefs().getInt("color", 1)
            listOf("Сакура", "Синяя", "Белая", "Чёрная", "Фиолетовая", "Серая", "Стеклянные капли").forEachIndexed { i, name ->
                row(name, null, if (i == chosen) "✓" else "", i == chosen) { prefs().edit().putInt("color", i).apply(); recreate() }
            }
            val t = prefs().getInt("theme", 0)
            if (chosen != 2 && chosen != 3 && chosen != 6) row("Режим", null, listOf("как в системе", "светлый", "тёмный")[t], false) {
                prefs().edit().putInt("theme", (t + 1) % 3).apply(); recreate()
            }
        }
        val bar = LinearLayout(this).apply { setPadding(dp(20), dp(8), dp(20), dp(20)) }
        listOf("Намазы", "Счётчик", "Кибла", "Стиль").forEachIndexed { i, name ->
            val button = text(name, 12f, if (i == tab) p[4] else p[3]).apply {
                gravity = Gravity.CENTER; maxLines = 1
                background = round(if (i == tab) p[2] else p[1])
                setOnClickListener { if (tab != i) { slide = if (i > tab) 1 else -1; tab = i; draw() } }
            }
            bar.addView(button, LinearLayout.LayoutParams(0, dp(52), 1f).apply { if (i > 0) leftMargin = dp(6) })
        }
        if (slide != 0) {
            list.translationX = slide * resources.displayMetrics.widthPixels.toFloat()
            list.animate().translationX(0f).setDuration(350)
            slide = 0
        }
        window.statusBarColor = p[0]
        window.navigationBarColor = p[0]
        window.decorView.systemUiVisibility = if (p[6] == 1) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true }
        page.addView(ScrollView(this).apply { isFillViewport = true; addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))
        page.addView(bar)
        val root = FrameLayout(this)
        root.setBackgroundColor(p[0])
        moving.forEach { it.cancel() }; moving.clear()
        if (glass) {
            root.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF14213D.toInt(), 0xFF2B5C8A.toInt(), 0xFF4B3A7A.toInt()))
            // капли: круг с одним острым углом, повёрнутый остриём вверх
            listOf(Triple(20, 60, 110), Triple(250, 200, 70), Triple(60, 420, 90), Triple(230, 560, 130), Triple(150, 20, 45)).forEachIndexed { i, (x, y, size) ->
                val r = dp(size) / 2f
                val drop = View(this).apply {
                    background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0x99FFFFFF.toInt(), 0x2288CCFF)).apply {
                        cornerRadii = floatArrayOf(0f, 0f, r, r, r, r, r, r); setStroke(dp(1), 0x77FFFFFF)
                    }
                    rotation = 45f; translationX = dp(x).toFloat()
                }
                root.addView(drop, FrameLayout.LayoutParams(dp(size), dp(size)))
                moving.add(ObjectAnimator.ofFloat(drop, "translationY", dp(y).toFloat(), dp(y + 70).toFloat()).apply {
                    duration = 3500L + i * 700; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE; start()
                })
            }
        }
        root.addView(page)
        setContentView(root)
    }

    private fun buzz(vararg t: Long) {
        @Suppress("DEPRECATION")
        (getSystemService(VIBRATOR_SERVICE) as Vibrator).vibrate(VibrationEffect.createWaveform(t, -1))
    }
    private fun counter(list: LinearLayout, row: (String, String?, String, Boolean, () -> Unit) -> Unit) {
        val goal = prefs().getInt("goal", 33)
        fun setGoal(g: Int) { if (g > 0) prefs().edit().putInt("goal", g).putInt("count", 0).apply(); draw() }
        val goals = LinearLayout(this)
        listOf(33, 99, 100, 0).forEachIndexed { i, g ->
            val on = if (g == 0) goal !in listOf(33, 99, 100) else g == goal
            val chip = text(if (g == 0) (if (on) "$goal" else "Своё") else "$g", 15f, if (on) p[4] else p[3]).apply {
                gravity = Gravity.CENTER; background = round(if (on) p[2] else p[1])
                setOnClickListener {
                    if (g != 0) setGoal(g) else {
                        val input = EditText(this@Main).apply { inputType = 2; hint = "Число"; setTextColor(p[3]); setHintTextColor(p[3]) }
                        sheet("Своя цель", listOf("Готово" to { setGoal(input.text.toString().toIntOrNull() ?: 0) }), extra = input)
                    }
                }
            }
            goals.addView(chip, LinearLayout.LayoutParams(0, dp(48), 1f).apply { if (i > 0) leftMargin = dp(6) })
        }
        list.addView(goals)
        val tapVib = prefs().getBoolean("tapVib", true)
        val signal = prefs().getInt("sig", 0)
        val ring = Ring(this, p).apply { this.goal = goal; count = prefs().getInt("count", 0) }
        ring.setOnClickListener {
            ring.count++; prefs().edit().putInt("count", ring.count).apply(); ring.invalidate()
            val hit = ring.count % goal == 0
            if (hit && signal < 2) {
                buzz(0, 400, 150, 400)
                if (signal == 0) RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))?.play()
            } else if (tapVib) buzz(0, 30)
            val k = if (hit) 1.12f else .95f
            ring.animate().scaleX(k).scaleY(k).setDuration(if (hit) 250 else 60).withEndAction { ring.animate().scaleX(1f).scaleY(1f).setDuration(150) }
        }
        list.addView(ring, LinearLayout.LayoutParams(-1, dp(260)))
        row("Сбросить", null, "", false) { prefs().edit().putInt("count", 0).apply(); draw() }
        row("Вибрация при нажатии", null, if (tapVib) "вкл" else "выкл", false) { prefs().edit().putBoolean("tapVib", !tapVib).apply(); draw() }
        row("Сигнал на цели", null, listOf("вибро + звук", "вибро", "выкл")[signal], false) { prefs().edit().putInt("sig", (signal + 1) % 3).apply(); draw() }
    }

    private fun qibla(list: LinearLayout) {
        val perm = "android.permission.ACCESS_COARSE_LOCATION"
        val granted = checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED
        if (!granted && !prefs().getBoolean("asked", false)) {
            prefs().edit().putBoolean("asked", true).apply()
            requestPermissions(arrayOf(perm), 5)
        }
        if (granted && !located) locate()
        val own = granted && prefs().contains("lat")
        val here = Location("").apply {
            latitude = if (own) prefs().getFloat("lat", 0f).toDouble() else 43.25
            longitude = if (own) prefs().getFloat("lon", 0f).toDouble() else 46.59
        }
        val bearing = (here.bearingTo(Location("").apply { latitude = 21.4225; longitude = 39.8262 }) + 360) % 360
        val declination = GeomagneticField(here.latitude.toFloat(), here.longitude.toFloat(), 0f, System.currentTimeMillis()).declination
        val compass = Compass(this, p, bearing)
        list.addView(compass, LinearLayout.LayoutParams(-1, dp(300)))
        val hint = text("", 18f).apply { gravity = Gravity.CENTER }
        list.addView(hint)
        list.addView(text("Кибла: ${bearing.toInt()}° от севера · " + if (own) "по вашему местоположению" else "для Хасавюрта", 13f).apply { gravity = Gravity.CENTER; setPadding(0, dp(12), 0, dp(12)) })
        val vib = prefs().getBoolean("qVib", true)
        fun button(t: String, click: () -> Unit) = list.addView(text(t, 15f).apply {
            gravity = Gravity.CENTER; background = round(p[1]); setOnClickListener { click() }
        }, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(8) })
        button("Вибрация при наведении: " + if (vib) "вкл" else "выкл") { prefs().edit().putBoolean("qVib", !vib).apply(); draw() }
        if (!granted) button("Разрешить местоположение") { requestPermissions(arrayOf(perm), 5) }
        val rotation = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (rotation == null) { hint.text = "На этом телефоне нет компаса"; return }
        var aligned = false
        sensor = object : SensorEventListener {
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
            override fun onSensorChanged(e: SensorEvent) {
                val r = FloatArray(9); val o = FloatArray(3)
                SensorManager.getRotationMatrixFromVector(r, e.values)
                SensorManager.getOrientation(r, o)
                val target = Math.toDegrees(o[0].toDouble()).toFloat() + declination
                compass.heading = (compass.heading + wrap(target - compass.heading) * .15f + 360) % 360
                compass.invalidate()
                val diff = wrap(bearing - compass.heading).toInt()
                val ok = Math.abs(diff) < 5
                if (ok && !aligned && vib) buzz(0, 150)
                aligned = ok
                hint.text = if (ok) "Вы смотрите на киблу ✓" else if (diff > 0) "Поверните вправо на $diff°" else "Поверните влево на ${-diff}°"
            }
        }
        sensors.registerListener(sensor, rotation, SensorManager.SENSOR_DELAY_UI)
    }

    private fun locate() {
        located = true
        val lm = getSystemService(LOCATION_SERVICE) as LocationManager
        fun keep(l: Location) { prefs().edit().putFloat("lat", l.latitude.toFloat()).putFloat("lon", l.longitude.toFloat()).apply() }
        try {
            val providers = lm.getProviders(true).filter { it != "passive" }
            providers.firstNotNullOfOrNull { try { lm.getLastKnownLocation(it) } catch (e: SecurityException) { null } }?.let { keep(it) }
            val provider = if ("network" in providers) "network" else providers.firstOrNull() ?: return
            @Suppress("DEPRECATION")
            lm.requestSingleUpdate(provider, object : LocationListener {
                override fun onLocationChanged(l: Location) { keep(l); if (tab == 2) draw() }
                @Deprecated("") override fun onStatusChanged(p: String?, s: Int, b: Bundle?) {}
                override fun onProviderEnabled(p: String) {}
                override fun onProviderDisabled(p: String) {}
            }, mainLooper)
        } catch (e: SecurityException) {}
    }

    private fun save(m: String) { prefs().edit().putString("m$prayer", m).apply(); draw() }
    private fun adhans() = filesDir.list()!!.filter { it.startsWith("adhan_") }

    private fun sheet(title: String, items: List<Pair<String, () -> Unit>>, selected: Int = -1, volume: Boolean = false, extra: View? = null) {
        val dialog = Dialog(this)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(16))
            background = round(if (glass) 0xF2243456.toInt() else p[1])
        }
        box.addView(text(title, 22f, p[4]).apply { setPadding(dp(12), 0, 0, dp(8)) })
        items.forEachIndexed { i, item ->
            val v = text(item.first + if (i == selected) "   ✓" else "", 17f).apply {
                setPadding(dp(18), dp(15), dp(18), dp(15))
                background = round(if (i == selected) p[2] else 0)
                setOnClickListener { dialog.dismiss(); item.second() }
                alpha = 0f; translationY = dp(14).toFloat()
                animate().alpha(1f).translationY(0f).setStartDelay(80L + i * 40L).setDuration(250)
            }
            box.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        }
        if (extra != null) box.addView(extra, 1)
        if (volume) {
            val key = "v$prayer"
            val start = prefs().getInt(key, 100)
            val label = text("Громкость: $start%", 15f).apply { setPadding(dp(18), dp(14), dp(18), dp(6)) }
            val bar = SeekBar(this).apply {
                max = 100; progress = start
                setPadding(dp(24), dp(8), dp(24), dp(12))
                progressTintList = ColorStateList.valueOf(p[4]); thumbTintList = ColorStateList.valueOf(p[4])
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar, v: Int, user: Boolean) { label.text = "Громкость: $v%"; prefs().edit().putInt(key, v).apply() }
                    override fun onStartTrackingTouch(s: SeekBar) {}
                    override fun onStopTrackingTouch(s: SeekBar) {}
                })
            }
            box.addView(label)
            box.addView(bar, LinearLayout.LayoutParams(-1, -2))
        }
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(ScrollView(this).apply { setPadding(dp(12), 0, dp(12), dp(12)); addView(box) })
        dialog.window!!.apply {
            setBackgroundDrawable(ColorDrawable(0))
            setLayout(-1, -2)
            setGravity(Gravity.BOTTOM)
            attributes.windowAnimations = android.R.style.Animation_InputMethod
        }
        dialog.show()
    }
    private fun choose() {
        val files = adhans()
        val md = mode(prayer)
        val items = mutableListOf<Pair<String, () -> Unit>>(
            "Выключить" to { save("off") },
            "Только вибрация" to { save("vib") },
            "Звук уведомления…" to { startActivityForResult(Intent(RingtoneManager.ACTION_RINGTONE_PICKER).putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION).putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false), 1) })
        files.forEach { f -> items.add("♪ " + f.drop(6) to { save("a:$f") }) }
        items.add("+ Добавить свой азан" to { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*"), 2) })
        items.add("Удалить азан…" to { remove() })
        val selected = when { md == "off" -> 0; md == "vib" -> 1; md.startsWith("a:") -> 3 + files.indexOf(md.drop(2)); else -> 2 }
        sheet(NAMES[prayer], items, selected, true)
    }
    private fun remove() {
        sheet("Удалить азан", adhans().map { f -> f.drop(6) to {
            File(filesDir, f).delete()
            for (i in 0..4) if (mode(i) == "a:$f") prefs().edit().remove("m$i").apply()
            draw()
        } })
    }
    override fun onActivityResult(req: Int, res: Int, d: Intent?) {
        if (res != RESULT_OK || d == null) return
        if (req == 1) {
            @Suppress("DEPRECATION")
            d.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)?.let { save(it.toString()) }
        } else d.data?.let { uri ->
            var name = "азан"
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) name = it.getString(0) }
            val file = "adhan_" + name.replace('/', '_')
            contentResolver.openInputStream(uri)?.use { input -> File(filesDir, file).outputStream().use { input.copyTo(it) } }
            save("a:$file")
        }
    }
}
