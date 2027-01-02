#!/bin/bash
P=app.familycare.dulae; O=out; s(){ adb exec-out screencap -p > $O/$1.png; }; bc(){ adb shell am broadcast -n $P/.DbgReceiver "$@" >/dev/null; }
adb install -r app/build/outputs/apk/debug/app-debug.apk; adb shell settings put system time_12_24 24; adb shell cmd locale set-app-locales $P --locales th-TH || true; adb shell setprop persist.sys.timezone Asia/Bangkok
adb logcat -G 8M; adb logcat -c; adb shell pm grant $P android.permission.POST_NOTIFICATIONS
adb shell am start -W -n $P/.MainActivity > $O/start.txt; sleep 14; s 1-gate
adb shell am start -n $P/.DbgActivity; bc --es do slots --es t 08:00; sleep 1; adb shell am force-stop $P; adb shell am start -n $P/.DbgActivity; sleep 3; s 2-widgets
adb shell cmd uimode night yes; adb shell am force-stop $P; adb shell am start -n $P/.DbgActivity; sleep 3; s 3-widgets-night; adb shell cmd uimode night no
# ปลุกจริง: ตั้งเวลาอีก 1 นาที ปิดแอป ล็อกจอ
T=$(adb shell date -d "@$(( $(adb shell date +%s | tr -d '\r') + 75 ))" +%H:%M | tr -d '\r'); bc --es do slots --es t "$T"; sleep 1; echo "alarm at $T" > $O/alarm.txt; adb shell dumpsys alarm | grep -A3 "$P" | head -60 >> $O/alarm.txt
adb shell input keyevent HOME; adb shell am kill $P; adb shell input keyevent SLEEP; sleep 85; adb shell dumpsys power | grep mWakefulness= >> $O/alarm.txt; s 4-alarm-locked; adb shell dumpsys notification --noredact | grep -B2 -A25 "pkg=$P" | head -60 >> $O/alarm.txt; adb shell dumpsys activity top | grep ACTIVITY >> $O/alarm.txt
adb shell input keyevent WAKEUP; adb shell wm dismiss-keyguard; sleep 2; s 5-alarm-unlocked; adb shell input keyevent HOME
tap(){ adb shell input keyevent 0; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; XY=$(adb shell cat /sdcard/u.xml | python3 -c "import re,sys;s=sys.stdin.read();m=[x for x in re.findall(r'<node[^>]*>',s) if re.search(sys.argv[1],x)];b=re.findall(r'\d+',re.search(r'bounds=\"([^\"]*)',m[-1]).group(1)) if m else [];print((int(b[0])+int(b[2]))//2,(int(b[1])+int(b[3]))//2) if b else print('')" "$1"); echo "tap [$1] -> $XY" >> $O/alarm.txt; [ -z "$XY" ] && adb shell cat /sdcard/u.xml | grep -oE '(text|package)="[^"]+"' | sort | uniq -c | head -30 >> $O/alarm.txt; [ -n "$XY" ] && adb shell input tap $XY; }
pg(){ adb shell input keyevent HOME; sleep 2; adb shell input swipe 950 1000 120 1000 220; sleep 2; }
# ยกเลิกนาฬิกาตัวหลัก ตัวสำรองต้องดังใน 1 นาที
ring(){ echo "$1: notif=$(adb shell dumpsys notification --noredact | grep -c "NotificationRecord.*pkg=$P.*id=10[0-3]") $(adb logcat -d -s fcalarm:I -v raw | grep "^fire.*round" | tail -1 | tr -d '\r')" >> $O/alarm.txt; }
ring "main"; bc --es do taken; T=$(adb shell date -d "@$(( $(adb shell date +%s | tr -d '\r') + 75 ))" +%H:%M | tr -d '\r'); bc --es do slots --es t "$T"; bc --es do nomain; sleep 1; adb shell input keyevent HOME; adb shell input keyevent SLEEP; sleep 145; ring "spare"; adb shell input keyevent WAKEUP; adb shell wm dismiss-keyguard; bc --es do taken; sleep 1
# หน้าเว็บจริงในแอปคุยกับเครื่องได้จริง
adb shell am start -f 0x10008000 -n $P/.MainActivity >/dev/null; sleep 12; adb forward tcp:9222 localabstract:webview_devtools_remote_$(adb shell pidof $P | tr -d '\r'); echo "== bridge" > $O/bridge.txt
node ci/cdp.js '[["bridge","!!window.FCNative&&Droid.n!==null"],["sw","navigator.serviceWorker.getRegistration().then(r=>!!r)"],["info","Droid.call(\"info\")"],["size","innerWidth+\"x\"+innerHeight+\" \"+devicePixelRatio"],["speech","new Promise(r=>{const u=new SpeechSynthesisUtterance(\"ทดสอบ\");let s=0;u.onstart=()=>s=1;u.onend=()=>r(s?\"spoken\":\"no voice, ended\");speechSynthesis.speak(u);setTimeout(()=>r(\"timeout\"),9000)})"],["mode","Droid.call(\"mode\",{m:\"elder\",id:\"T1\",token:\"\",url:\"\"})"],["pills","Droid.call(\"pills\",{day:\"'$(adb shell date +%Y-%m-%d | tr -d '\r')'\",slots:[{k:\"e\",label:\"เย็น\",time:\"17:30\",names:[\"ยาทดสอบ\"],left:[\"ยาทดสอบ\"]}]})"],["unknown","Droid.call(\"xx\")"],["back","fcBack()"],["iframe cannot see it","new Promise(r=>{const f=document.createElement(\"iframe\");f.src=\"about:blank\";document.body.append(f);setTimeout(()=>r(typeof f.contentWindow.FCNative),800)})"]]' >> $O/bridge.txt 2>&1
adb shell dumpsys alarm | grep -A2 "$P" | grep -oE "origWhen=[0-9-]+ [0-9:.]+" >> $O/bridge.txt; adb shell input keyevent HOME
# เรียกรถ: กดจากหน้าเว็บจริง แล้วดูว่าแอปปลายทางได้พิกัดถูกไหม และค้นหาสถานที่ได้จริง
adb shell am start -n $P/.MainActivity >/dev/null; sleep 3
node ci/cdp.js '[["find","Ride.find(\"โรงพยาบาลชลบุรี\").then(r=>r.slice(0,3).map(x=>[x.n,x.lat,x.lng]))"],["query",Ride0="Ride.q({lat:13.3541,lng:100.9826},{lat:13.36,lng:100.98,acc:20})"],["bad input","Droid.call(\"ride\",{q:\"screenType=HELPCENTER&page=https://evil.example&dropOffLatitude=abc&dropOffLongitude=999\"})"],["open",`Droid.call("ride",{q:${Ride0}})`]]' >> $O/bridge.txt 2>&1
sleep 3; s 13-grab; adb logcat -d -s fcgrab:I -v raw | grep grab: >> $O/bridge.txt; adb shell input keyevent HOME
# วางวิดเจ็ตบนหน้าหลักจริง
bc --es do slots --es t 08:00
for w in elder family; do adb shell am start -f 0x10008000 -n $P/.DbgActivity --es pin $w; sleep 6; [ $w = elder ] && s 6-pin; tap 'text="(Add automatically|Add to home screen|Add to Home screen|Add|เพิ่ม[^"]*)"'; sleep 2; adb shell input keyevent HOME; sleep 1; done
bc --es do slots --es t 08:00; sleep 1; pg; s 7-home
adb shell cmd uimode night yes; sleep 3; pg; s 8-home-night; adb shell cmd uimode night no; sleep 2
adb shell settings put system font_scale 1.3; sleep 4; pg; s 9-home-bigfont; adb shell settings put system font_scale 1.0; sleep 3; pg
tap 'resource-id="app.familycare.dulae:id/sos"'; sleep 9; s 10-sos-tap; adb shell dumpsys appwidget | grep -E 'provider=.*familycare|host.*launcher' | head >> $O/alarm.txt; adb shell dumpsys activity top | grep "ACTIVITY $P" >> $O/alarm.txt
# รีสตาร์ทเครื่องแล้วนาฬิกาปลุกต้องยังอยู่
bc --es do slots --es t 23:30; sleep 2; adb shell sync; adb reboot; sleep 8; adb wait-for-device; for i in $(seq 60); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 3; done; sleep 35; echo "== after reboot" >> $O/alarm.txt; adb shell dumpsys alarm | grep -A2 "$P" | grep -oE "walarm.:(slot|spare|midnight)|origWhen=[0-9-]+ [0-9:]+" | head -16 >> $O/alarm.txt; adb shell input keyevent WAKEUP; adb shell wm dismiss-keyguard; sleep 3; pg; s 11-after-reboot
# ตัวจริงที่จะส่ง (ย่อโค้ดแล้ว) เซ็นชั่วคราวเพื่อทดสอบเปิด
keytool -genkeypair -keystore /tmp/t.jks -storepass android -keypass android -alias t -keyalg RSA -validity 99 -dname CN=test >/dev/null 2>&1; U=$(ls app/build/outputs/apk/release/*unsigned.apk | head -1); BT=$(ls -d $ANDROID_HOME/build-tools/* | tail -1); $BT/zipalign -p -f 4 $U /tmp/r.apk; $BT/apksigner sign --ks /tmp/t.jks --ks-pass pass:android /tmp/r.apk; $BT/apksigner verify /tmp/r.apk && echo "release signed ok" >> $O/alarm.txt
adb uninstall $P; adb install /tmp/r.apk >> $O/alarm.txt 2>&1; adb shell pm grant $P android.permission.POST_NOTIFICATIONS; echo "== release" >> $O/alarm.txt; adb shell am start -W -n $P/.MainActivity | grep -E "Status|Total" >> $O/alarm.txt; sleep 14; s 12-release; adb shell pidof $P >> $O/alarm.txt; adb logcat -d -v brief | grep -iE "onesignal" | tail -15 | cut -c1-200 >> $O/alarm.txt
adb logcat -d -v brief | grep -iE "AndroidRuntime|FATAL|familycare|fc " | tail -80 > $O/log.txt
adb shell dumpsys jobscheduler | grep -A4 "$P" | head -20 >> $O/log.txt
exit 0
