#!/bin/bash
# จำลองเครื่องเพิ่งเปิดแล้วปลุกยา เหมือนชุดเต็มทุกขั้น เก็บบันทึกไว้ดูถ้าไม่ดัง
P=app.familycare.dulae; O=out; bc(){ adb shell am broadcast -n $P/.DbgReceiver "$@" >/dev/null; }; now(){ adb shell date +%s | tr -d '\r'; }; L(){ echo "$@" >> $O/alarm.txt; adb shell log -t fcstep "$*"; }
chk(){ L "$1: $(adb shell dumpsys power | grep -o "mWakefulness=[A-Za-z]*" | head -1 | tr -d '\r') notif=$(adb shell dumpsys notification --noredact | grep -c "NotificationRecord.*pkg=$P.*id=10[0-3]") full=$(adb shell dumpsys activity activities | grep -c "ResumedActivity.*AlarmActivity") by=$(adb logcat -d -s fcalarm:I -v raw | grep "^fire.*round" | tail -1 | tr -d '\r')"; }
adb install -r app-debug.apk; adb shell settings put system time_12_24 24; adb logcat -G 16M; adb logcat -c; adb shell pm grant $P android.permission.POST_NOTIFICATIONS
adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 14
adb shell am start -n $P/.DbgActivity; bc --es do slots --es t 08:00; sleep 1; adb shell am force-stop $P; adb shell am start -n $P/.DbgActivity; sleep 3
adb shell cmd uimode night yes; adb shell am force-stop $P; adb shell am start -n $P/.DbgActivity; sleep 3; adb exec-out screencap -p > /dev/null; adb shell cmd uimode night no
for i in 1 2 3; do
  T=$(adb shell date -d "@$(( $(now) + 75 ))" +%H:%M | tr -d '\r'); bc --es do slots --es t "$T"; sleep 1; L "== $i alarm $T now $(adb shell date +%T | tr -d '\r')"; adb shell input keyevent HOME; adb shell am kill $P; adb shell input keyevent SLEEP; sleep 85; chk "round $i"; sleep 62; chk "round $i +1min"; adb shell input keyevent WAKEUP; adb shell wm dismiss-keyguard; bc --es do taken; sleep 1; adb shell input keyevent HOME
done
T=$(adb shell date -d "@$(( $(now) + 150 ))" +%H:%M | tr -d '\r'); bc --es do slots --es t "$T"; sleep 1; L "== reboot alarm $T now $(adb shell date +%T | tr -d '\r')"; adb logcat -d -v time > /tmp/a.txt; adb shell sync; adb reboot; sleep 8; adb wait-for-device; for i in $(seq 60); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 3; done
E=$(adb shell date -d "$T" +%s | tr -d '\r'); while [ $(now) -lt $((E+12)) ]; do sleep 3; done; chk "after reboot"; adb logcat -d -v time > /tmp/b.txt
grep -hE "fcalarm|fcstep" /tmp/a.txt /tmp/b.txt | cut -c7-200 > $O/fc.txt; grep -hE "$P|AlarmManager|TIME_SET|TIMEZONE|timedetector|time_detector|Freez|Killing" /tmp/a.txt | grep -vE "Icing|AiAi|ziparchive|AppWidget" | cut -c1-240 | tail -900 > $O/log.txt
exit 0
