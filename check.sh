set -x
P=org.mechagram.preview
adb install old/app.apk
adb shell monkey -p $P -c android.intent.category.LAUNCHER 1; sleep 20
adb exec-out screencap -p > out/old.png
adb install -r new/app.apk
adb logcat -c
adb shell monkey -p $P -c android.intent.category.LAUNCHER 1; sleep 30
adb exec-out screencap -p > out/new1.png
adb shell input keyevent 4; sleep 2
adb shell monkey -p $P -c android.intent.category.LAUNCHER 1; sleep 10
adb exec-out screencap -p > out/new2.png
adb shell dumpsys package $P | grep -E "versionName|versionCode" > out/info.txt
adb shell pidof $P >> out/info.txt
adb shell dumpsys activity activities | grep -m3 -i resumed >> out/info.txt
adb logcat -d > out/logcat.txt
grep -n -E "FATAL EXCEPTION|Fatal signal|UnsatisfiedLink|ANR in" out/logcat.txt >> out/info.txt
cat out/info.txt
exit 0
