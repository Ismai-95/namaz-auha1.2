package ru.sakura.namaz
import android.app.*
import android.appwidget.*
import android.content.*
import android.media.*
import android.net.Uri
import android.os.*
import android.widget.RemoteViews
import java.util.*

val NAMES = listOf("Фаджр", "Зухр", "Аср", "Магриб", "Иша")
fun Context.prefs() = getSharedPreferences("p", 0)
const val AZAN = "adhan_Азан АУХ.mp3"
fun Context.seed() {
    if (prefs().getBoolean("seeded", false)) return
    assets.open("azan.mp3").use { a -> java.io.File(filesDir, AZAN).outputStream().use { a.copyTo(it) } }
    prefs().edit().putBoolean("seeded", true).apply()
}
fun Context.mode(i: Int): String {
    seed()
    return prefs().getString("m$i", null)
        ?: if (java.io.File(filesDir, AZAN).exists()) "a:$AZAN" else "content://settings/system/notification_sound"
}
// фон, карточка, выделение, текст, акцент, логотип, тёмный
fun Context.palette(): IntArray {
    val color = prefs().getInt("color", 1)
    val t = prefs().getInt("theme", 0)
    val dark = color == 3 || color == 6 || color != 2 && (t == 2 || t == 0 && resources.configuration.uiMode and 48 == 32)
    val s = when (color) {
        1 -> if (dark) "121A2A 1C2840 2A3F5F E8F4FF 7FD4FF 7FD4FF" else "EEF5FF FFFFFF D3E5FF 1E2E45 2F6BC0 204C8C"
        2 -> "FFFFFF F3F3F5 E2E2E6 18181B 3F3F46 18181B"
        3 -> "000000 141414 2C2C2C F2F2F2 D4D4D4 9A9A9A"
        4 -> if (dark) "17121F 241C31 3D2D57 EDE5FA BFA0F0 9670D0" else "F5F0FF FFFFFF E4D8FA 32254A 7047B8 533292"
        5 -> if (dark) "2B2C2F 37383C 4A4B51 EDEDEF C4C5CC 9A9BA3" else "E9E9EC F7F7F9 D3D3D9 2C2C30 55555E 46464E"
        6 -> "1C2F52 2EFFFFFF 55FFFFFF FFFFFF CDEBFF CDEBFF"
        else -> if (dark) "1A1318 2A1F26 4B2D3A F6E4EA F29BB5 D4668A" else "FFF0F4 FFFFFF F9D3DE 4A2E38 B8476C 9E2F55"
    }
    return (s.split(" ").map { (if (it.length == 6) "FF$it" else it).toLong(16).toInt() } + if (dark) 1 else 0).toIntArray()
}
// расписание Хасавюрта — по московскому времени
fun cal(): Calendar = Calendar.getInstance(TimeZone.getTimeZone("Europe/Moscow"))

fun Context.day(c: Calendar): List<String> = assets.open("t.csv").bufferedReader().readLines()
    .map { it.split(",") }
    .first { it[0].toInt() == c[Calendar.MONTH] + 1 && it[1].toInt() == c[Calendar.DATE] }.drop(2)

data class Next(val i: Int, val at: Long, val times: List<String>)
fun Context.next(): Next {
    val now = System.currentTimeMillis()
    for (d in 0..1) {
        val c = cal().apply { add(Calendar.DATE, d) }
        val t = day(c)
        t.forEachIndexed { i, s ->
            val (h, m) = s.split(":").map { it.toInt() }
            c.set(Calendar.HOUR_OF_DAY, h); c.set(Calendar.MINUTE, m); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
            if (c.timeInMillis > now) return Next(i, c.timeInMillis, t)
        }
    }
    error("Нет расписания")
}

fun Context.open(): PendingIntent = PendingIntent.getActivity(this, 0, Intent(this, Main::class.java), PendingIntent.FLAG_IMMUTABLE)
fun Context.note(channel: String, importance: Int): Notification.Builder {
    getSystemService(NotificationManager::class.java).createNotificationChannel(
        NotificationChannel(channel, "Азан", importance).apply { setSound(null, null); enableVibration(false) })
    return Notification.Builder(this, channel).setSmallIcon(R.drawable.ic).setContentIntent(open()).setVisibility(Notification.VISIBILITY_PUBLIC)
}

fun Context.refresh() {
    seed()
    val n = next()
    val am = getSystemService(AlarmManager::class.java)
    val pi = PendingIntent.getBroadcast(this, 0, Intent(this, Alarm::class.java).putExtra("i", n.i).putExtra("at", n.at),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setAlarmClock(AlarmManager.AlarmClockInfo(n.at, open()), pi)
    else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, n.at, pi)
    val title = "${NAMES[n.i]}  ${n.times[n.i]}"
    val v = RemoteViews(packageName, R.layout.widget)
    v.setTextViewText(R.id.next, "☾ $title")
    val p = palette()
    v.setTextColor(R.id.next, p[4]); 
    val names = intArrayOf(R.id.n0, R.id.n1, R.id.n2, R.id.n3, R.id.n4)
    val times = intArrayOf(R.id.t0, R.id.t1, R.id.t2, R.id.t3, R.id.t4)
    val rows = intArrayOf(R.id.r0, R.id.r1, R.id.r2, R.id.r3, R.id.r4)
    for (i in 0..4) {
        v.setTextViewText(names[i], NAMES[i]); v.setTextViewText(times[i], n.times[i])
        v.setTextColor(names[i], p[3]); v.setTextColor(times[i], p[4])
        v.setInt(rows[i], "setBackgroundResource", if (i == n.i) R.drawable.hl else 0)
    }
    if (Build.VERSION.SDK_INT >= 31) v.setColorStateList(R.id.root, "setBackgroundTintList", android.content.res.ColorStateList.valueOf(p[1]))
    v.setOnClickPendingIntent(R.id.root, open())
    AppWidgetManager.getInstance(this).updateAppWidget(ComponentName(this, Widget::class.java), v)
    val left = RemoteViews(packageName, R.layout.left)
    left.setTextViewText(R.id.name, "до: ${NAMES[n.i]}")
    left.setChronometerCountDown(R.id.value, true)
    left.setChronometer(R.id.value, SystemClock.elapsedRealtime() + n.at - System.currentTimeMillis(), null, true)
    val right = RemoteViews(packageName, R.layout.right)
    right.setTextViewText(R.id.name, "☾ ${NAMES[n.i]}")
    right.setTextViewText(R.id.value, n.times[n.i])
    listOf(Left::class.java to left, Right::class.java to right).forEach { (cls, small) ->
        small.setOnClickPendingIntent(R.id.root, open())
        AppWidgetManager.getInstance(this).updateAppWidget(ComponentName(this, cls), small)
    }
}

class Left : Widget()
class Right : Widget()

open class Widget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = c.refresh()
}

class Alarm : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val p = i.getIntExtra("i", -1)
        if (p >= 0 && System.currentTimeMillis() - i.getLongExtra("at", 0) < 600000 && c.mode(p) != "off")
            c.startForegroundService(Intent(c, Player::class.java).putExtra("i", p))
        c.refresh()
    }
}

class Player : Service() {
    private var mp: MediaPlayer? = null
    private val h = Handler(Looper.getMainLooper())
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        if (i == null || i.action == "stop") { stopSelf(); return START_NOT_STICKY }
        val p = i.getIntExtra("i", 0); val m = mode(p)
        val stop = PendingIntent.getService(this, 1, Intent(this, Player::class.java).setAction("stop"), PendingIntent.FLAG_IMMUTABLE)
        startForeground(2, note("azan", NotificationManager.IMPORTANCE_DEFAULT).setContentTitle("Время намаза: ${NAMES[p]}")
            .addAction(Notification.Action.Builder(null, "Остановить", stop).build()).setDeleteIntent(stop).build())
        h.removeCallbacksAndMessages(null); mp?.release(); mp = null
        val adhan = m.startsWith("a:")
        val attr = AudioAttributes.Builder().setUsage(if (adhan) AudioAttributes.USAGE_NOTIFICATION_RINGTONE else AudioAttributes.USAGE_NOTIFICATION).build()
        if (m == "vib") {
            @Suppress("DEPRECATION")
            (getSystemService(Context.VIBRATOR_SERVICE) as Vibrator).vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 300, 600, 300, 900), -1),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            h.postDelayed({ done() }, 4000)
        } else try {
            mp = MediaPlayer().apply {
                setAudioAttributes(attr)
                if (adhan) setDataSource("$filesDir/${m.drop(2)}") else setDataSource(this@Player, Uri.parse(m))
                setWakeMode(this@Player, PowerManager.PARTIAL_WAKE_LOCK)
                setOnCompletionListener { done() }
                prepare()
                val g = prefs().getInt("v$p", 100) / 100f
                setVolume(g * g, g * g)
                start()
            }
        } catch (e: Exception) { done() }
        return START_NOT_STICKY
    }
    // уведомление исчезает вместе с сигналом
    private fun done() { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
    override fun onDestroy() { h.removeCallbacksAndMessages(null); mp?.release() }
}
