package app.familycare.dulae
import android.app.Activity
import android.content.*
import android.os.Bundle
import android.view.ViewGroup
import android.widget.*
import org.json.*

/* ใช้ตรวจบนเครื่องจำลองเท่านั้น ไม่อยู่ในแอปจริง */
class DbgActivity : Activity() {
  override fun onCreate(b: Bundle?) {
    super.onCreate(b); val l = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 140, 40, 40); setBackgroundColor(0xFF6E7F8D.toInt()) }; val d = resources.displayMetrics.density; val now = System.currentTimeMillis()
    fun add(v: android.widget.RemoteViews) { l.addView(v.apply(applicationContext, l).apply { clipToOutline = true }, LinearLayout.LayoutParams(-1, (150 * d).toInt()).apply { bottomMargin = 26 }) }
    fun mode(m: String) = fc().edit().putString("mode", m).commit()
    mode("elder"); add(Widgets.elderView(this)); mode("family"); val o = JSONObject().put("name", "คุณยายสมจิตร").put("seen", now).put("in", "06:40").put("done", 2).put("total", 4).put("water", 3).put("bp", "133/79").put("warn", 0).put("sos", JSONObject.NULL)
    fun fam(x: JSONObject) { fc().edit().putString("board", x.toString()).putLong("boardAt", now).commit(); add(Widgets.familyView(this)) }
    fam(o); fam(JSONObject(o.toString()).put("warn", 2)); fam(JSONObject(o.toString()).put("sos", JSONObject().put("type", "SOS"))); mode("elder"); setContentView(ScrollView(this).apply { addView(l) }); intent.getStringExtra("pin")?.let { w -> if (w == "family") { mode("family"); fam(o) }; l.postDelayed({ getSystemService(android.appwidget.AppWidgetManager::class.java).requestPinAppWidget(ComponentName(this, if (w == "elder") ElderWidget::class.java else FamilyWidget::class.java), null, null) }, 900) }
  }
}
class DbgReceiver : BroadcastReceiver() {
  override fun onReceive(c: Context, i: Intent) { when (i.getStringExtra("do")) {
    "slots" -> { c.fc().edit().putString("mode", "elder").commit(); val t = i.getStringExtra("t") ?: "08:00"; Alarms.save(c, JSONObject("""{"day":"${Alarms.day()}","slots":[{"k":"m","label":"เช้า","time":"$t","names":["เมตฟอร์มิน 500 มก.","แอมโลดิปีน 5 มก."],"left":["เมตฟอร์มิน 500 มก.","แอมโลดิปีน 5 มก."]},{"k":"b","label":"ก่อนนอน","time":"23:55","names":["ซิมวาสแตติน"],"left":["ซิมวาสแตติน"]}]}""")) }
    "taken" -> Alarms.save(c, JSONObject("""{"day":"${Alarms.day()}","slots":[{"k":"m","label":"เช้า","time":"08:00","names":["เมตฟอร์มิน"],"left":[]}]}"""))
    "nomain" -> c.getSystemService(android.app.AlarmManager::class.java).cancel(android.app.PendingIntent.getBroadcast(c, 100, Intent(c, AlarmReceiver::class.java).setAction("slot"), android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE))
    "mode" -> c.fc().edit().putString("mode", i.getStringExtra("t") ?: "").commit().also { Widgets.all(c) }
  } }
}
/* ตัวรับแทนแอป Grab ตอนทดสอบ: แสดงลิงก์ที่ได้รับ */
class DbgGrab : Activity() { override fun onCreate(b: Bundle?) { super.onCreate(b); android.util.Log.i("fcgrab", intent.dataString ?: ""); setContentView(TextView(this).apply { textSize = 22f; setPadding(60, 300, 60, 60); text = "ตัวทดสอบแทน Grab\n\n" + (intent.dataString ?: "").replace("&", "\n&") }) } }
