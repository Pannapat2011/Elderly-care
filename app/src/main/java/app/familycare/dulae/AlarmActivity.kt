package app.familycare.dulae
import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.media.AudioAttributes
import android.os.*
import android.speech.tts.TextToSpeech
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import java.util.Locale

class AlarmActivity : Activity() {
  private var tts: TextToSpeech? = null; private val h = Handler(Looper.getMainLooper()); private var k = ""
  override fun onCreate(b: Bundle?) {
    super.onCreate(b); if (Build.VERSION.SDK_INT < 27) @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); setContentView(R.layout.alarm)
    if (Build.VERSION.SDK_INT >= 30) findViewById<android.view.View>(R.id.box).setOnApplyWindowInsetsListener { v, i -> val s = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()); val p = (24 * resources.displayMetrics.density).toInt(); v.setPadding(p + s.left, p + s.top, p + s.right, p + s.bottom); i }
    fill(intent)
  }
  override fun onNewIntent(i: Intent) { super.onNewIntent(i); fill(i) }
  private fun fill(i: Intent) {
    k = i.getStringExtra("k") ?: ""; val s = Alarms.slots(this).find { it.k == k }; if (s == null || s.left.isEmpty()) return finish()
    findViewById<TextView>(R.id.title).text = "ถึงเวลากินยามื้อ${s.label}"; findViewById<TextView>(R.id.names).text = s.left.joinToString("\n")
    findViewById<Button>(R.id.go).setOnClickListener { Alarms.clear(this, k); val n = Intent(this, MainActivity::class.java).putExtra("go", "pill").putExtra("k", k); val km = getSystemService(KeyguardManager::class.java); if (Build.VERSION.SDK_INT >= 26 && km.isKeyguardLocked) km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() { override fun onDismissSucceeded() { startActivity(n); finish() } }) else { startActivity(n); finish() } }
    findViewById<Button>(R.id.later).setOnClickListener { Alarms.later(this, k); finish() }
    h.removeCallbacksAndMessages(null); h.postDelayed({ finish() }, 5 * 60000L)
    tts?.shutdown(); tts = TextToSpeech(this) { ok -> if (ok == TextToSpeech.SUCCESS) { tts?.language = Locale("th", "TH"); tts?.setSpeechRate(.9f); tts?.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()); val say = object : Runnable { override fun run() { tts?.speak("ถึงเวลาทานยามื้อ${s.label}แล้วค่ะ " + s.left.joinToString(" "), TextToSpeech.QUEUE_FLUSH, null, "a"); h.postDelayed(this, 25000) } }; h.postDelayed(say, 4500) } }
  }
  override fun onDestroy() { h.removeCallbacksAndMessages(null); tts?.shutdown(); super.onDestroy() }
}
