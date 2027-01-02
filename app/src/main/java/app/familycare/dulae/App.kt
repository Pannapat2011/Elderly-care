package app.familycare.dulae
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.net.Uri
import com.onesignal.OneSignal

const val HOME = "https://dulae.vercel.app/"
const val HOST = "dulae.vercel.app"
const val CH_PILL = "pill_alarm_1"

class App : Application() {
  override fun onCreate() {
    super.onCreate()
    OneSignal.initWithContext(this, "c1642517-6f80-4096-8f3b-b7733b02fe1f")
    val c = NotificationChannel(CH_PILL, "นาฬิกาปลุกกินยา", NotificationManager.IMPORTANCE_HIGH)
    c.description = "ดังตามเวลายา แม้ปิดแอปหรือเปิดโหมดเงียบ"; c.enableVibration(true); c.vibrationPattern = longArrayOf(0, 600, 300, 600, 300, 900)
    c.setSound(Uri.parse("android.resource://$packageName/${R.raw.pill_alarm}"), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
    c.lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC; c.setBypassDnd(true)
    getSystemService(NotificationManager::class.java).createNotificationChannel(c)
    Alarms.schedule(this)
  }
}
fun Context.fc() = getSharedPreferences("fc", Context.MODE_PRIVATE)
