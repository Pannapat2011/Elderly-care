package app.familycare.dulae
import android.app.*
import android.content.*
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

/* ตารางยาที่หน้าเว็บส่งมาให้ เก็บในเครื่อง จึงปลุกได้แม้ไม่มีเน็ตและปิดแอป */
data class Slot(val k: String, val label: String, val time: String, val names: List<String>, val left: List<String>)
object Alarms {
  private val GAP = intArrayOf(15, 15, 30)                       // ย้ำครบ 15, 30 และ 60 นาที
  fun day(ms: Long = System.currentTimeMillis()): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))
  fun isElder(c: Context) = c.fc().getString("mode", "") == "elder"
  fun save(c: Context, d: JSONObject) { c.fc().edit().putString("slots", d.optJSONArray("slots")?.toString() ?: "[]").putString("day", d.optString("day")).commit(); slots(c).forEach { if (it.left.isEmpty()) clear(c, it.k) }; schedule(c); Widgets.elder(c) }
  fun slots(c: Context): List<Slot> {
    if (!isElder(c)) return emptyList(); val fresh = c.fc().getString("day", "") == day(); val a = try { JSONArray(c.fc().getString("slots", "[]")) } catch (e: Exception) { JSONArray() }
    return (0 until a.length()).mapNotNull { i -> val o = a.optJSONObject(i) ?: return@mapNotNull null; val n = list(o.optJSONArray("names")); if (n.isEmpty() || !Regex("\\d\\d:\\d\\d").matches(o.optString("time"))) null else Slot(o.optString("k"), o.optString("label"), o.optString("time"), n, if (fresh) list(o.optJSONArray("left")) else n) }
  }
  private fun list(a: JSONArray?) = (0 until (a?.length() ?: 0)).map { a!!.optString(it) }.filter { it.isNotBlank() }
  fun at(time: String, plusDays: Int = 0): Long { val x = Calendar.getInstance(); x.set(Calendar.HOUR_OF_DAY, time.substring(0, 2).toInt()); x.set(Calendar.MINUTE, time.substring(3, 5).toInt()); x.set(Calendar.SECOND, 0); x.set(Calendar.MILLISECOND, 0); x.add(Calendar.DAY_OF_YEAR, plusDays); return x.timeInMillis }
  private fun code(k: String) = 100 + "mneb".indexOf(k.ifEmpty { "x" })
  private fun pi(c: Context, k: String, round: Int): PendingIntent = PendingIntent.getBroadcast(c, code(k) + if (round == 0) 0 else 50, Intent(c, AlarmReceiver::class.java).setAction(if (round == 0) "slot" else "again").putExtra("k", k).putExtra("round", round), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  /* นาฬิกาสำรองของแต่ละมื้อ: ช้ากว่าตัวหลัก 1 นาที ดังเฉพาะเมื่อตัวหลักไม่ได้ทำงาน */
  private fun spare(c: Context, k: String) = PendingIntent.getBroadcast(c, code(k) + 70, Intent(c, AlarmReceiver::class.java).setAction("spare").putExtra("k", k), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  private fun setSpare(c: Context, t: Long, k: String) { val am = c.getSystemService(AlarmManager::class.java); try { if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t + 60000L, spare(c, k)) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t + 60000L, spare(c, k)) } catch (e: SecurityException) {} }
  private fun set(c: Context, t: Long, p: PendingIntent) {
    val am = c.getSystemService(AlarmManager::class.java); val show = PendingIntent.getActivity(c, 1, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
    try { if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setAlarmClock(AlarmManager.AlarmClockInfo(t, show), p) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, p) } catch (e: SecurityException) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, p) }
  }
  private fun log(s: String) { android.util.Log.i("fcalarm", s) }        // บันทึกเฉพาะรหัสมื้อ ไม่มีชื่อยา
  private fun rangKey(s: Slot) = day() + " " + s.time
  private fun rang(c: Context, s: Slot) = c.fc().getString("rang_" + s.k, "") == rangKey(s)
  fun schedule(c: Context) {
    val due = ArrayList<String>()
    val am = c.getSystemService(AlarmManager::class.java); val now = System.currentTimeMillis(); val on = slots(c).associateBy { it.k }
    listOf("m", "n", "e", "b").forEach { k -> val s = on[k]; if (s == null) { am.cancel(pi(c, k, 0)); am.cancel(pi(c, k, 1)); am.cancel(spare(c, k)); return@forEach }; if (s.left.isEmpty()) am.cancel(pi(c, k, 1)); val t = at(s.time); val wait = t > now && s.left.isNotEmpty(); val nx = if (wait) t else at(s.time, 1); set(c, nx, pi(c, k, 0)); if (wait || s.left.isEmpty() || rang(c, s) || now - t > 120000L) setSpare(c, nx, k)   // มื้อที่เพิ่งถึงเวลาและยังไม่ได้ปลุก ห้ามเลื่อนตัวสำรองหนี
      // เลยเวลามาไม่ถึง 1 ชั่วโมงแต่ยังไม่เคยปลุก เช่น เครื่องเพิ่งเปิด นาฬิกาถูกปรับ หรือจัดตารางใหม่ตรงเวลาพอดี: ปลุกเลย อย่าข้ามไปพรุ่งนี้
      if (!wait && s.left.isNotEmpty() && now - t < 60 * 60000L && !rang(c, s)) due.add(k); log("set $k ${s.time} " + if (wait) "today" else "tomorrow") }
    val mid = PendingIntent.getBroadcast(c, 90, Intent(c, AlarmReceiver::class.java).setAction("midnight"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    if (isElder(c)) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at("00:00", 1) + 20000, mid) else am.cancel(mid)
    due.forEach { fire(c, it, 0, "late") }
  }
  fun fire(c: Context, k: String, round: Int, by: String = "main") {
    val s = slots(c).find { it.k == k }; if (s == null) { log("fire $k: no slot, elder=${isElder(c)}"); return }
    if (round == 0) { if (rang(c, s)) { log("fire $k: already ($by)"); return }; if (s.left.isNotEmpty() && System.currentTimeMillis() >= at(s.time)) c.fc().edit().putString("rang_$k", rangKey(s)).commit() }
    schedule(c); log("fire $k by=$by round=$round left=${s.left.size} front=${MainActivity.front}"); if (s.left.isEmpty()) return
    if (round < GAP.size) set(c, System.currentTimeMillis() + GAP[round] * 60000L, pi(c, k, round + 1))
    Widgets.elder(c); if (MainActivity.front) return             // แอปเปิดอยู่และหน้าเว็บพร้อม หน้าเว็บเตือนเอง ถ้าเว็บโหลดไม่ขึ้นให้ปลุกตามปกติ
    ring(c, s)
  }
  fun later(c: Context, k: String) { clear(c, k); set(c, System.currentTimeMillis() + 10 * 60000L, pi(c, k, 2)) }
  fun clear(c: Context, k: String) { c.getSystemService(NotificationManager::class.java).cancel(code(k)) }
  fun lastRing(c: Context) = c.fc().getLong("ring", 0)
  fun ring(c: Context, s: Slot) {
    c.fc().edit().putLong("ring", System.currentTimeMillis()).apply()
    val full = PendingIntent.getActivity(c, code(s.k), Intent(c, AlarmActivity::class.java).putExtra("k", s.k).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    val open = PendingIntent.getActivity(c, code(s.k) + 20, Intent(c, MainActivity::class.java).setAction("pill").putExtra("go", "pill").putExtra("k", s.k), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    val later = PendingIntent.getBroadcast(c, code(s.k) + 30, Intent(c, AlarmReceiver::class.java).setAction("later").putExtra("k", s.k), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    val n = Notification.Builder(c, CH_PILL).setSmallIcon(R.drawable.ic_stat).setColor(0xFF0E6657.toInt()).setContentTitle("ถึงเวลากินยามื้อ${s.label}").setContentText(s.left.joinToString(", ")).setStyle(Notification.BigTextStyle().bigText(s.left.joinToString("\n")))
      .setCategory(Notification.CATEGORY_ALARM).setVisibility(Notification.VISIBILITY_PUBLIC).setOngoing(true).setAutoCancel(true).setTimeoutAfter(5 * 60000L).setContentIntent(open).setFullScreenIntent(full, true)
      .addAction(Notification.Action.Builder(null, "ดูยา", open).build()).addAction(Notification.Action.Builder(null, "อีก 10 นาที", later).build()).build()
    n.flags = n.flags or Notification.FLAG_INSISTENT
    try { c.getSystemService(NotificationManager::class.java).notify(code(s.k), n) } catch (e: SecurityException) { log("no permission") }
    log("ring ${s.k} on=" + c.getSystemService(NotificationManager::class.java).areNotificationsEnabled())
  }
}
class AlarmReceiver : BroadcastReceiver() {
  override fun onReceive(c: Context, i: Intent) {
    val k = i.getStringExtra("k") ?: ""
    when (i.action) { "slot" -> Alarms.fire(c, k, 0); "spare" -> Alarms.fire(c, k, 0, "spare"); "again" -> Alarms.fire(c, k, i.getIntExtra("round", 3)); "later" -> Alarms.later(c, k); "midnight" -> { Alarms.schedule(c); Widgets.elder(c) } }
  }
}
class BootReceiver : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { if (i.action in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)) { Alarms.schedule(c); Widgets.all(c) } } }
