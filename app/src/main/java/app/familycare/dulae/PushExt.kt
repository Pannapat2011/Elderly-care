package app.familycare.dulae
import com.onesignal.notifications.INotificationReceivedEvent
import com.onesignal.notifications.INotificationServiceExtension

/* แจ้งเตือนจากหลังบ้าน: อัปเดตวิดเจ็ตทันที และไม่ให้เตือนยาซ้อนกับนาฬิกาปลุกในเครื่องที่เพิ่งดัง */
class PushExt : INotificationServiceExtension {
  override fun onNotificationReceived(event: INotificationReceivedEvent) {
    val c = event.context; if (event.notification.additionalData?.optString("type") == "pill_due" && System.currentTimeMillis() - Alarms.lastRing(c) < 12 * 60000L) { event.preventDefault(); return }
    Widgets.sync(c)
  }
}
