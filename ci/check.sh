#!/bin/bash
# ทดสอบปลุกซ้ำหลายรอบ (ชั่วคราว) ชุดเต็มอยู่ใน ci/full.sh
P=app.familycare.dulae; O=out; bc(){ adb shell am broadcast -n $P/.DbgReceiver "$@" >/dev/null; }; now(){ adb shell date +%s | tr -d '\r'; }
adb install -r app/build/outputs/apk/debug/app-debug.apk; adb root; sleep 4; adb wait-for-device; adb shell settings put system time_12_24 24; adb shell setprop persist.sys.timezone Asia/Bangkok; adb logcat -G 16M; adb logcat -c; adb shell pm grant $P android.permission.POST_NOTIFICATIONS
L(){ echo "$@" >> $O/alarm.txt; adb shell log -t fcstep "$*"; }
chk(){ W=$(adb shell dumpsys power | grep -o "mWakefulness=[A-Za-z]*" | head -1 | tr -d '\r'); N=$(adb shell dumpsys notification --noredact | grep -c "NotificationRecord.*pkg=$P.*id=10[0-3]"); F=$(adb shell dumpsys activity activities | grep -c "ResumedActivity.*AlarmActivity"); L "$1: $W notif=$N full=$F"; [ "$N" = 0 ] && adb exec-out screencap -p > $O/miss-$2.png; }
next(){ n=$(now); d=$(( (n/60+1)*60 )); [ $((d-n)) -lt 14 ] && d=$((d+60)); echo $d; }
adb shell am start -W -n $P/.DbgActivity >/dev/null; sleep 4
for i in 1 2 3 4 5 6 7; do
  [ $((i%2)) = 1 ] && { adb shell cmd uimode night yes; sleep 1; adb shell am force-stop $P; adb shell am start -n $P/.DbgActivity >/dev/null; sleep 3; adb shell cmd uimode night no; }
  d=$(next); T=$(adb shell date -d @$d +%H:%M | tr -d '\r'); L "== round $i alarm $T now $(adb shell date +%T | tr -d '\r')"; bc --es do slots --es t $T; sleep 1; adb shell input keyevent HOME; adb shell am kill $P; adb shell input keyevent SLEEP
  while [ $(now) -lt $((d+12)) ]; do sleep 2; done; chk "round $i" $i; adb shell input keyevent WAKEUP; adb shell wm dismiss-keyguard; bc --es do taken; sleep 1
done
# นาฬิกาเครื่องถูกปรับข้ามเวลายา
adb shell settings put global auto_time 0; d=$(next); T=$(adb shell date -d @$d +%H:%M | tr -d '\r'); L "== clock jump alarm $T"; bc --es do slots --es t $T; adb shell input keyevent HOME; adb shell input keyevent SLEEP; sleep 1; adb shell "date @$((d+20)) >/dev/null; am broadcast -a android.intent.action.TIME_SET -p $P >/dev/null"; sleep 9; chk "clock jump" j
adb shell input keyevent WAKEUP; bc --es do taken; sleep 1
# ปิดเครื่องคร่อมเวลายา: ตั้งเวลาไว้อีก 30 วินาทีแล้วรีสตาร์ท
d=$(next); T=$(adb shell date -d @$d +%H:%M | tr -d '\r'); L "== reboot over alarm $T"; bc --es do slots --es t $T; sleep 1; adb shell sync; adb logcat -d -v time -s fcalarm fcstep > $O/fc1.txt; adb logcat -d -v time > /tmp/all.txt; grep -iE "$P|AlarmManager|Killing|freez" /tmp/all.txt | grep -vE "Icing|AiAi|ziparchive" | tail -700 | cut -c1-260 > $O/log.txt
adb reboot; sleep 8; adb wait-for-device; for i in $(seq 60); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 3; done; while [ $(now) -lt $((d+15)) ]; do sleep 2; done; sleep 25; chk "reboot over alarm" r; adb logcat -d -v time -s fcalarm fcstep > $O/fc2.txt
exit 0
