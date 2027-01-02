package app.familycare.dulae
import android.app.PendingIntent
import android.app.job.*
import android.appwidget.*
import android.content.*
import android.view.View
import android.widget.RemoteViews
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.*
import kotlin.concurrent.thread

object Widgets {
  private val TH = Locale("th", "TH")
  private fun ids(c: Context, k: Class<*>) = AppWidgetManager.getInstance(c).getAppWidgetIds(ComponentName(c, k))
  fun all(c: Context) { elder(c); family(c) }
  private fun go(c: Context, go: String, code: Int) = PendingIntent.getActivity(c, code, Intent(c, MainActivity::class.java).setAction("w_$go").putExtra("go", go), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  fun dateText(): String = "วัน" + SimpleDateFormat("EEEE", TH).format(Date()).removePrefix("วัน") + "ที่ " + SimpleDateFormat("d MMMM", TH).format(Date())
  /* คืน [ภาพ, ข้อความ] ของยามื้อถัดไป */
  fun next(c: Context): Pair<Int, String> {
    if (!Alarms.isElder(c)) return R.drawable.i_sun to "เปิดแอปและเข้าระบบก่อน"; val L = Alarms.slots(c).sortedBy { it.time }; if (L.isEmpty()) return R.drawable.i_ok to "วันนี้ไม่มียา"; val now = System.currentTimeMillis()
    L.lastOrNull { it.left.isNotEmpty() && Alarms.at(it.time) <= now && now - Alarms.at(it.time) < 3 * 3600000L }?.let { return R.drawable.i_pill to "ถึงเวลายามื้อ${it.label}แล้ว" }
    L.firstOrNull { it.left.isNotEmpty() && Alarms.at(it.time) > now }?.let { return R.drawable.i_pill to "ยา${it.label} ${it.time} น." }
    return if (L.all { it.left.isEmpty() }) R.drawable.i_ok to "วันนี้กินยาครบแล้ว" else R.drawable.i_pill to "ยา${L[0].label} พรุ่งนี้ ${L[0].time} น."
  }
  fun elderView(c: Context) = RemoteViews(c.packageName, R.layout.w_elder).apply { val n = next(c); setTextViewText(R.id.date, dateText()); setImageViewResource(R.id.icon, n.first); setTextViewText(R.id.next, n.second); setOnClickPendingIntent(R.id.open, go(c, "pill", 201)); setOnClickPendingIntent(R.id.sos, go(c, "sos", 202)); setContentDescription(R.id.sos, "ขอความช่วยเหลือ") }
  fun elder(c: Context) { val i = ids(c, ElderWidget::class.java); if (i.isNotEmpty()) AppWidgetManager.getInstance(c).updateAppWidget(i, elderView(c)) }
  /* บอกเฉพาะสิ่งที่รู้จริง เหมือนหน้า "วันนี้" ในแอป */
  fun state(d: JSONObject, nowMs: Long): Pair<Int, String> {
    val nm = d.optString("name").ifBlank { "ผู้สูงอายุ" }; val seen = d.optLong("seen"); val warn = d.optInt("warn")
    return when { !d.isNull("sos") && d.optJSONObject("sos") != null -> R.drawable.i_phone to nm + "ขอความช่วยเหลือ"; warn > 0 -> R.drawable.i_pill to "$nm มี $warn เรื่องต้องดู"; seen > 0 && nowMs - seen > 30 * 60000L -> R.drawable.i_phone to "หน้าจอของ${nm}ขาดการติดต่อ"; d.optString("in").isNotBlank() -> R.drawable.i_ok to "$nm สบาย\u2060ดี"; else -> R.drawable.i_sun to "วันนี้ยังไม่มีข่าวจาก$nm" }
  }
  fun familyView(c: Context): RemoteViews = RemoteViews(c.packageName, R.layout.w_family).apply {
    val p = c.fc(); val d = try { JSONObject(p.getString("board", "") ?: "") } catch (e: Exception) { null }; val at = p.getLong("boardAt", 0); val inn = p.getString("mode", "") == "family"; val err = p.getString("boardErr", "") ?: ""
    setOnClickPendingIntent(android.R.id.background, go(c, "", 203)); setOnClickPendingIntent(R.id.sync, PendingIntent.getBroadcast(c, 204, Intent(c, FamilyWidget::class.java).setAction("sync"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
    if (!inn || d == null) { setTextViewText(R.id.head, if (inn) "กำลังโหลด" else "เปิดแอปและเข้าระบบก่อน"); setTextViewText(R.id.sub, ""); setImageViewResource(R.id.icon, R.drawable.i_sun); setViewVisibility(R.id.facts, View.GONE); return@apply }
    val s = state(d, at); val sos = d.optJSONObject("sos") != null; setImageViewResource(R.id.icon, s.first); setTextViewText(R.id.head, s.second)
    setTextViewText(R.id.sub, err.ifEmpty { (if (d.optString("in").isNotBlank() && !sos) "บอกเมื่อ ${d.optString("in")} น.  " else "") + "อัปเดต " + SimpleDateFormat("HH:mm", TH).format(Date(at)) + " น." })
    setViewVisibility(R.id.facts, View.VISIBLE); setTextViewText(R.id.f1, if (d.optInt("total") > 0) "ยา ${d.optInt("done")}/${d.optInt("total")}" else "ยา -"); setTextViewText(R.id.f2, "น้ำ ${d.optInt("water")} แก้ว"); setTextViewText(R.id.f3, "ดัน " + d.optString("bp").ifBlank { "-" })
    if (sos) { setImageViewResource(R.id.bg, R.drawable.w_red); setTextColor(R.id.head, -1); setTextColor(R.id.sub, -1); setInt(R.id.sync, "setColorFilter", -1) } else { setImageViewResource(R.id.bg, R.drawable.w_scene); ink(c, R.id.head, "setTextColor", R.color.ink); ink(c, R.id.sub, "setTextColor", R.color.ink2); ink(c, R.id.sync, "setColorFilter", R.color.ink2) }
  }
  /* ให้หน้าหลักเลือกสีเอง จะได้เปลี่ยนตามโหมดกลางวันกลางคืนทันที */
  private fun RemoteViews.ink(c: Context, v: Int, f: String, col: Int) { if (android.os.Build.VERSION.SDK_INT >= 31) setColor(v, f, col) else setInt(v, f, c.getColor(col)) }
  fun family(c: Context) { val i = ids(c, FamilyWidget::class.java); if (i.isNotEmpty()) AppWidgetManager.getInstance(c).updateAppWidget(i, familyView(c)) }
  fun sync(c: Context, done: () -> Unit = {}) {
    val p = c.fc(); val u = p.getString("url", "") ?: ""; val t = p.getString("token", "") ?: ""; val id = p.getString("id", "") ?: ""; if (p.getString("mode", "") != "family" || !u.startsWith("https://script.google.com/") || t.isEmpty() || ids(c, FamilyWidget::class.java).isEmpty()) { done(); return }
    thread { try {
      val h = URL(u).openConnection() as HttpURLConnection; h.requestMethod = "POST"; h.connectTimeout = 15000; h.readTimeout = 25000; h.doOutput = true; h.instanceFollowRedirects = true; h.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
      h.outputStream.use { it.write(("data=" + URLEncoder.encode(JSONObject().put("action", "board").put("token", t).put("forId", id).toString(), "UTF-8")).toByteArray()) }
      val r = JSONObject(h.inputStream.bufferedReader().readText())
      if (r.optString("status") == "success") p.edit().putString("board", r.toString()).putLong("boardAt", System.currentTimeMillis()).putString("boardErr", "").commit() else if (r.optString("code") in setOf("AUTH", "GONE")) p.edit().putString("boardErr", "เปิดแอปเพื่อเข้าระบบใหม่").commit()
    } catch (e: Exception) { p.edit().putString("boardErr", if (System.currentTimeMillis() - p.getLong("boardAt", 0) > 3600000L) "ต่อเน็ตไม่ได้ ข้อมูลเก่า" else "").commit() } finally { family(c); done() } }
  }
  fun job(c: Context) { val js = c.getSystemService(JobScheduler::class.java); if (ids(c, FamilyWidget::class.java).isEmpty()) { js.cancel(7); return }; if (js.getPendingJob(7) == null) js.schedule(JobInfo.Builder(7, ComponentName(c, RefreshJob::class.java)).setPeriodic(15 * 60000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build()) }
}
class RefreshJob : JobService() { override fun onStartJob(p: JobParameters): Boolean { Widgets.sync(this) { jobFinished(p, false) }; return true }; override fun onStopJob(p: JobParameters) = true }
class ElderWidget : AppWidgetProvider() { override fun onUpdate(c: Context, m: AppWidgetManager, i: IntArray) { Widgets.elder(c) } }
class FamilyWidget : AppWidgetProvider() {
  override fun onUpdate(c: Context, m: AppWidgetManager, i: IntArray) { Widgets.family(c); Widgets.job(c); val r = goAsync(); Widgets.sync(c) { r.finish() } }
  override fun onReceive(c: Context, i: Intent) { if (i.action == "sync") { val r = goAsync(); Widgets.sync(c) { r.finish() } } else super.onReceive(c, i) }
  override fun onDisabled(c: Context) { Widgets.job(c) }
}
