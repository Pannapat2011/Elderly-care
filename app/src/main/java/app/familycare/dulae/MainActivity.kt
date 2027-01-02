package app.familycare.dulae
import android.Manifest.permission.*
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlarmManager
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioAttributes
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import android.view.*
import android.webkit.*
import android.widget.*
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.onesignal.OneSignal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.util.Locale

class MainActivity : Activity() {
  companion object { @Volatile private var shown = false; @Volatile private var ready = false; val front get() = shown && ready }
  private lateinit var root: FrameLayout; private lateinit var web: WebView
  private var page: JavaScriptReplyProxy? = null; private var go: String? = null
  private var tts: TextToSpeech? = null; private var ttsOk = false; private val waitSay = ArrayList<JSONObject>()
  private var onPerm: ((Boolean) -> Unit)? = null; private var files: ValueCallback<Array<Uri>>? = null; private var shot: Uri? = null
  private var full: View? = null; private var fullCb: WebChromeClient.CustomViewCallback? = null; private var err: View? = null; private val h = Handler(Looper.getMainLooper())

  override fun onCreate(b: Bundle?) {
    super.onCreate(b); WindowCompat.setDecorFitsSystemWindows(window, false); if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
    root = FrameLayout(this); root.setBackgroundColor(getColor(R.color.wall)); setContentView(root)
    ViewCompat.setOnApplyWindowInsetsListener(root) { v, i -> val s = i.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime()); if (full == null) v.setPadding(s.left, s.top, s.right, s.bottom) else v.setPadding(0, 0, 0, 0); WindowInsetsCompat.CONSUMED }
    make(); take(intent); web.loadUrl(link(intent) ?: HOME)
  }
  /* เปิดเฉพาะลิงก์ของเว็บเราเอง เช่น QR ตั้งเครื่อง */
  private fun link(i: Intent?): String? { val u = i?.data ?: return null; return if (i.action == Intent.ACTION_VIEW && u.scheme == "https" && u.host == HOST && u.port == -1) u.toString() else null }
  private fun take(i: Intent?) { val g = i?.getStringExtra("go") ?: return; if (g in setOf("pill", "sos")) { go = g; if (ready) flush() }; i.removeExtra("go"); if (g == "pill") i.getStringExtra("k")?.let { Alarms.clear(this, it) } }
  private fun flush() { val g = go ?: return; go = null; send("go", g) }
  override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); link(i)?.let { ready = false; web.loadUrl("about:blank"); web.loadUrl(it) }; take(i) }

  @SuppressLint("SetJavaScriptEnabled") private fun make() {
    web = WebView(this); web.setBackgroundColor(Color.TRANSPARENT); web.overScrollMode = View.OVER_SCROLL_NEVER; root.addView(web, 0, FrameLayout.LayoutParams(-1, -1))
    web.settings.apply { javaScriptEnabled = true; domStorageEnabled = true; databaseEnabled = true; mediaPlaybackRequiresUserGesture = false; setGeolocationEnabled(true); setSupportMultipleWindows(true); javaScriptCanOpenWindowsAutomatically = true; allowFileAccess = false; allowContentAccess = false; textZoom = 100; mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW; userAgentString += " FamilyCareApp/" + BuildConfig.VERSION_NAME }
    WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
    // สะพานคุยกับเครื่อง ใช้ได้เฉพาะเว็บของเรา หน้าอื่นที่ฝังมา เช่น YouTube มองไม่เห็น
    if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) WebViewCompat.addWebMessageListener(web, "FCNative", setOf("https://$HOST")) { _, m, _, main, r -> if (main) { page = r; try { call(JSONObject(m.data ?: "{}"), r) } catch (e: Exception) { android.util.Log.w("fc", "bridge", e) } } }
    web.webViewClient = object : WebViewClient() {
      override fun shouldOverrideUrlLoading(v: WebView, q: WebResourceRequest): Boolean { if (!q.isForMainFrame || (q.url.scheme == "https" && q.url.host == HOST)) return false; out(q.url); return true }
      override fun onPageStarted(v: WebView, u: String?, f: android.graphics.Bitmap?) { ready = false }
      override fun onPageFinished(v: WebView, u: String?) { if (err?.tag != true) hideErr() }
      override fun onReceivedError(v: WebView, q: WebResourceRequest, e: WebResourceError) { if (q.isForMainFrame) showErr() }
      override fun onRenderProcessGone(v: WebView, d: RenderProcessGoneDetail): Boolean { root.removeView(web); web.destroy(); page = null; ready = false; make(); web.loadUrl(HOME); return true }
    }
    web.webChromeClient = object : WebChromeClient() {
      override fun onPermissionRequest(q: PermissionRequest) { if (q.origin.host != HOST) return q.deny(); val need = q.resources.mapNotNull { when (it) { PermissionRequest.RESOURCE_VIDEO_CAPTURE -> CAMERA; PermissionRequest.RESOURCE_AUDIO_CAPTURE -> RECORD_AUDIO; else -> null } }; if (need.isEmpty()) return q.deny(); ask(need) { ok -> if (ok) q.grant(q.resources.filter { it == PermissionRequest.RESOURCE_VIDEO_CAPTURE || it == PermissionRequest.RESOURCE_AUDIO_CAPTURE }.toTypedArray()) else q.deny() } }
      override fun onGeolocationPermissionsShowPrompt(o: String, cb: GeolocationPermissions.Callback) { if (Uri.parse(o).host != HOST) return cb.invoke(o, false, false); ask(listOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION), any = true) { cb.invoke(o, it, false) } }
      override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean { files?.onReceiveValue(null); files = cb; pick(p); return true }
      override fun onCreateWindow(v: WebView, d: Boolean, g: Boolean, m: Message): Boolean { val t = WebView(this@MainActivity); t.webViewClient = object : WebViewClient() { override fun shouldOverrideUrlLoading(x: WebView, q: WebResourceRequest): Boolean { out(q.url); h.post { t.destroy() }; return true } }; (m.obj as WebView.WebViewTransport).webView = t; m.sendToTarget(); return true }
      override fun onShowCustomView(v: View, cb: CustomViewCallback) { if (full != null) return cb.onCustomViewHidden(); full = v; fullCb = cb; root.addView(v, FrameLayout.LayoutParams(-1, -1)); root.setPadding(0, 0, 0, 0); WindowCompat.getInsetsController(window, root).hide(WindowInsetsCompat.Type.systemBars()) }
      override fun onHideCustomView() { val v = full ?: return; root.removeView(v); full = null; fullCb = null; WindowCompat.getInsetsController(window, root).show(WindowInsetsCompat.Type.systemBars()); ViewCompat.requestApplyInsets(root) }
    }
  }
  private fun out(u: Uri) { if (u.scheme !in setOf("https", "http", "tel", "mailto", "sms", "geo", "line")) return; try { startActivity(Intent(if (u.scheme == "tel") Intent.ACTION_DIAL else Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: ActivityNotFoundException) { Toast.makeText(this, "ไม่มีแอปสำหรับเปิดลิงก์นี้", Toast.LENGTH_LONG).show() } }

  /* ---------- คำสั่งจากหน้าเว็บ ---------- */
  private fun send(ev: String, d: Any?) { try { page?.postMessage(JSONObject().put("ev", ev).put("d", d).toString()) } catch (e: Exception) {} }
  private fun call(q: JSONObject, r: JavaScriptReplyProxy) {
    val id = q.optInt("id"); val a = q.optJSONObject("a") ?: JSONObject(); fun ok(x: JSONObject = JSONObject()) = runOnUiThread { try { r.postMessage(JSONObject().put("id", id).put("r", x).toString()) } catch (e: Exception) {} }
    when (q.optString("f")) {
      "ready" -> { ready = true; hideErr(); ok(info()); flush() }
      "info" -> ok(info())
      "pushOn" -> { CoroutineScope(Dispatchers.Main).launch { try { OneSignal.Notifications.requestPermission(true) } catch (e: Exception) {}; OneSignal.User.pushSubscription.optIn(); ok(info()) } }
      "say" -> { say(a); ok() }
      "hush" -> { waitSay.clear(); tts?.stop(); ok() }
      "keep" -> { if (a.optBoolean("on")) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); ok() }
      "bar" -> { try { root.setBackgroundColor(Color.parseColor(a.optString("c"))) } catch (e: Exception) {}; WindowCompat.getInsetsController(window, root).apply { isAppearanceLightStatusBars = a.optBoolean("dark"); isAppearanceLightNavigationBars = a.optBoolean("dark") }; ok() }
      "mode" -> { val m = a.optString("m"); val p = fc(); val same = p.getString("mode", "") == m && p.getString("id", "") == a.optString("id"); val e = p.edit().putString("mode", m).putString("id", a.optString("id")).putString("token", if (m == "family") a.optString("token") else "").putString("url", a.optString("url")); if (!same) e.remove("slots").remove("day").remove("board").remove("boardAt").remove("boardErr"); e.commit(); if (m != "elder") listOf("m", "n", "e", "b").forEach { Alarms.clear(this, it) }; Alarms.schedule(this); Widgets.all(this); if (m == "family") Widgets.sync(this); ok() }
      "pills" -> { Alarms.save(this, a); ok() }
      "board" -> { val b = a.optJSONObject("b"); if (b != null && fc().getString("mode", "") == "family") { fc().edit().putString("board", b.toString()).putLong("boardAt", System.currentTimeMillis()).putString("boardErr", "").commit(); Widgets.family(this) }; ok() }
      "pin" -> { val m = getSystemService(AppWidgetManager::class.java); val can = m.isRequestPinAppWidgetSupported; if (can) m.requestPinAppWidget(ComponentName(this, if (a.optString("w") == "elder") ElderWidget::class.java else FamilyWidget::class.java), null, null); ok(JSONObject().put("ok", can)) }
      "loc" -> ask(listOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION), any = true) { g -> ok(JSONObject().put("ok", g)) }
      "fsi" -> { if (Build.VERSION.SDK_INT >= 34) try { startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName"))) } catch (e: Exception) {}; ok() }
      "save" -> save(a) { u -> ok(JSONObject().put("ok", u != null)) }
      "share" -> { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, a.optString("t")), null)); ok() }
      "ride" -> ok(JSONObject().put("ok", ride(a.optString("q"))))
      "store" -> ok(JSONObject().put("ok", try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.grabtaxi.passenger"))); true } catch (e: Exception) { false }))
      "testAlarm" -> { val s = Alarms.slots(this).firstOrNull(); if (s != null) Alarms.ring(this, s); ok(JSONObject().put("ok", s != null)) }
      else -> ok(JSONObject().put("error", "unknown"))
    }
  }
  /* เปิดแอป Grab พร้อมจุดรับส่ง ส่งได้เฉพาะตัวเลขพิกัด และเปิดได้เฉพาะแอป Grab */
  private fun ride(q: String): Boolean {
    val p = BuildConfig.GRAB_PKG; val u = Uri.parse("grab://open?$q"); val b = Uri.Builder().scheme("grab").authority("open").appendQueryParameter("screenType", "BOOKING")
    listOf("pickUpLatitude", "pickUpLongitude", "dropOffLatitude", "dropOffLongitude").forEach { k -> u.getQueryParameter(k)?.toDoubleOrNull()?.takeIf { it in -180.0..180.0 }?.let { b.appendQueryParameter(k, String.format(Locale.US, "%.6f", it)) } }
    try { startActivity(Intent(Intent.ACTION_VIEW, b.build()).setPackage(p).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true } catch (e: Exception) {}
    return try { startActivity(packageManager.getLaunchIntentForPackage(p)!!); true } catch (e: Exception) { false }
  }
  private fun info(): JSONObject { val s = OneSignal.User.pushSubscription; val nm = getSystemService(NotificationManager::class.java); return JSONObject().put("v", BuildConfig.VERSION_CODE).put("push", s.id).put("on", s.optedIn && nm.areNotificationsEnabled()).put("fsi", Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent()).put("exact", Build.VERSION.SDK_INT < 31 || getSystemService(AlarmManager::class.java).canScheduleExactAlarms()).put("widget", getSystemService(AppWidgetManager::class.java).isRequestPinAppWidgetSupported) }

  /* ---------- เสียงพูดของเครื่อง ---------- */
  private fun say(a: JSONObject) {
    if (tts == null) { waitSay.add(a); tts = TextToSpeech(this) { s -> h.post { ttsOk = s == TextToSpeech.SUCCESS; if (ttsOk) { tts?.language = Locale("th", "TH"); tts?.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()); tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() { override fun onStart(i: String?) { h.post { send("say1", i) } }; override fun onDone(i: String?) { h.post { send("say0", i) } }; @Deprecated("") override fun onError(i: String?) { h.post { send("say0", i) } }; override fun onStop(i: String?, x: Boolean) { h.post { send("say0", i) } } }); waitSay.toList().forEach { talk(it) } } else waitSay.forEach { send("say0", it.optString("u")) }; waitSay.clear() } }; return }
    if (!ttsOk) waitSay.add(a) else talk(a)
  }
  private fun talk(a: JSONObject) { tts?.setSpeechRate(a.optDouble("rate", .9).toFloat().coerceIn(.5f, 1.5f)); val t = a.optString("t").take(3900); if (tts?.speak(t, TextToSpeech.QUEUE_FLUSH, null, a.optString("u")) != TextToSpeech.SUCCESS) send("say0", a.optString("u")) }

  /* ---------- ไฟล์ ---------- */
  private fun save(a: JSONObject, done: (Uri?) -> Unit) {
    try { val n = a.optString("name").replace(Regex("[^\\p{L}\\p{M}\\p{N}._ -]"), "_").take(80).ifBlank { "FamilyCare.pdf" }; val d = File(cacheDir, "share"); d.mkdirs(); val f = File(d, n); f.writeBytes(Base64.decode(a.optString("b64"), Base64.DEFAULT)); val u = FileProvider.getUriForFile(this, "$packageName.files", f); val ty = a.optString("mime").ifBlank { "application/pdf" }
      startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(ty).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri("", u) }, n)); done(u)
    } catch (e: Exception) { done(null) }
  }
  private fun camIntent(): Intent { val d = File(cacheDir, "share"); d.mkdirs(); d.listFiles { x -> x.name.startsWith("cam") }?.forEach { it.delete() }; shot = FileProvider.getUriForFile(this, "$packageName.files", File(d, "cam${System.currentTimeMillis()}.jpg")); return Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, shot).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION) }
  private fun pick(p: WebChromeClient.FileChooserParams) {
    val img = p.acceptTypes.any { it.startsWith("image") }; fun fail() { files?.onReceiveValue(null); files = null }
    val get = { cam: Boolean -> try { val g = Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType(if (img) "image/*" else "*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, p.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE); val c = Intent.createChooser(g, null); if (cam) c.putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(camIntent())) else shot = null; startActivityForResult(c, 21) } catch (e: Exception) { fail() } }
    if (!img) return get(false); ask(listOf(CAMERA)) { ok -> if (ok && p.isCaptureEnabled) try { startActivityForResult(camIntent(), 21) } catch (e: Exception) { get(false) } else get(ok) }
  }
  @Deprecated("Deprecated in Java") override fun onActivityResult(q: Int, r: Int, d: Intent?) {
    super.onActivityResult(q, r, d); if (q != 21) return; val cb = files ?: return; files = null; if (r != RESULT_OK) return cb.onReceiveValue(null)
    val c = d?.clipData; val l = if (c != null && c.itemCount > 0) (0 until c.itemCount).mapNotNull { c.getItemAt(it).uri } else listOfNotNull(d?.data ?: shot); cb.onReceiveValue(l.filter { it.scheme == "content" }.toTypedArray())
  }
  private fun ask(p: List<String>, any: Boolean = false, f: (Boolean) -> Unit) {
    fun has() = p.map { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }.let { l -> if (any) l.any { it } else l.all { it } }
    if (has()) return f(true); val old = onPerm; onPerm = { old?.invoke(has()); f(has()) }; if (old == null) requestPermissions(p.toTypedArray(), 31) else h.postDelayed({ if (onPerm != null) requestPermissions(p.toTypedArray(), 31) }, 400)
  }
  override fun onRequestPermissionsResult(q: Int, p: Array<out String>, g: IntArray) { super.onRequestPermissionsResult(q, p, g); if (q == 31) { val f = onPerm; onPerm = null; f?.invoke(true) } }

  /* ---------- ต่อเน็ตไม่ได้ตั้งแต่เปิดครั้งแรก ---------- */
  private fun showErr() {
    err?.let { root.removeView(it) }; val dp = resources.displayMetrics.density; val l = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setBackgroundColor(getColor(R.color.wall)); setPadding((28 * dp).toInt(), 0, (28 * dp).toInt(), 0); isClickable = true; tag = true }
    l.addView(ImageView(this).apply { setImageResource(R.drawable.i_phone) }, LinearLayout.LayoutParams((150 * dp).toInt(), (150 * dp).toInt())); l.addView(TextView(this).apply { text = "ต่ออินเทอร์เน็ตไม่ได้"; textSize = 26f; setTypeface(typeface, android.graphics.Typeface.BOLD); setTextColor(getColor(R.color.ink)); gravity = Gravity.CENTER })
    l.addView(TextView(this).apply { text = "ตรวจไวไฟหรือเน็ตมือถือ แล้วแตะลองใหม่\nเหตุฉุกเฉินโทร 1669 ได้ทันที"; textSize = 18f; setTextColor(getColor(R.color.ink2)); gravity = Gravity.CENTER; setPadding(0, (8 * dp).toInt(), 0, (20 * dp).toInt()) })
    fun bt(t: String, bg: Int, f: () -> Unit) = Button(this).apply { text = t; isAllCaps = false; textSize = 20f; setTextColor(Color.WHITE); setBackgroundResource(bg); stateListAnimator = null; minHeight = (68 * dp).toInt(); setOnClickListener { f() } }
    l.addView(bt("ลองใหม่", R.drawable.btn_go) { err?.tag = false; web.loadUrl(HOME) }, LinearLayout.LayoutParams(-1, -2)); l.addView(bt("โทร 1669", R.drawable.btn_sos) { out(Uri.parse("tel:1669")) }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (12 * dp).toInt() }); err = l; root.addView(l, FrameLayout.LayoutParams(-1, -1))
  }
  private fun hideErr() { err?.let { root.removeView(it) }; err = null }

  override fun onResume() { super.onResume(); shown = true; web.onResume() }
  override fun onPause() { shown = false; super.onPause() }          // ไม่หยุดเว็บ เพื่อให้สายสนทนาและการเชื่อมต่อไม่หลุดตอนสลับแอป
  override fun onDestroy() { shown = false; ready = false; tts?.shutdown(); root.removeAllViews(); web.destroy(); super.onDestroy() }
  @Deprecated("Deprecated in Java") override fun onBackPressed() {
    if (full != null) { web.webChromeClient?.onHideCustomView(); return }; if (!ready) { moveTaskToBack(true); return }
    web.evaluateJavascript("(window.fcBack&&window.fcBack())?1:0") { if (it != "1") moveTaskToBack(true) }
  }
}
