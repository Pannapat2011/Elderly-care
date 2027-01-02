#!/bin/bash
P=app.familycare.dulae; O=out; s(){ adb exec-out screencap -p > $O/$1.png; }; bc(){ adb shell am broadcast -n $P/.DbgReceiver "$@" >/dev/null; }
adb install -r app/build/outputs/apk/debug/app-debug.apk; adb shell settings put system time_12_24 24; adb shell cmd locale set-app-locales $P --locales th-TH || true; adb shell setprop persist.sys.timezone Asia/Bangkok
adb logcat -c; adb shell pm grant $P android.permission.POST_NOTIFICATIONS
adb shell am start -W -n $P/.MainActivity > $O/start.txt; sleep 14; s 1-gate
adb shell am start -n $P/.DbgActivity; bc --es do slots --es t 08:00; sleep 1; adb shell am force-stop $P; adb shell am start -n $P/.DbgActivity; sleep 3; s 2-widgets
adb shell cmd uimode night yes; adb shell am force-stop $P; adb shell am start -n $P/.DbgActivity; sleep 3; s 3-widgets-night; adb shell cmd uimode night no
# ปลุกจริง: ตั้งเวลาอีก 1 นาที ปิดแอป ล็อกจอ
T=$(adb shell date -d "@$(( $(adb shell date +%s | tr -d '\r') + 75 ))" +%H:%M | tr -d '\r'); bc --es do slots --es t "$T"; sleep 1; echo "alarm at $T" > $O/alarm.txt; adb shell dumpsys alarm | grep -A3 "$P" | head -60 >> $O/alarm.txt
adb shell input keyevent HOME; adb shell am kill $P; adb shell input keyevent SLEEP; sleep 85; adb shell dumpsys power | grep mWakefulness= >> $O/alarm.txt; s 4-alarm-locked; adb shell dumpsys notification --noredact | grep -B2 -A25 "pkg=$P" | head -60 >> $O/alarm.txt; adb shell dumpsys activity top | grep ACTIVITY >> $O/alarm.txt
adb shell input keyevent WAKEUP; adb shell wm dismiss-keyguard; sleep 2; s 5-alarm-unlocked; adb shell input keyevent HOME; sleep 1; bc --es do pin; sleep 4; s 6-pin
adb logcat -d -v brief | grep -iE "AndroidRuntime|FATAL|familycare|fc " | tail -80 > $O/log.txt
adb shell dumpsys jobscheduler | grep -A4 "$P" | head -20 >> $O/log.txt
exit 0
