mkdir -p out
sudo apt-get install -y -qq imagemagick >/dev/null 2>&1 || true
adb install -r -g sharebench/build/outputs/apk/debug/sharebench-debug.apk
adb logcat -c; adb logcat -v time > out/log.txt 2>&1 &
shot() { adb exec-out screencap -p > out/$1.png; convert out/$1.png -resize 1100x1100 -quality 82 out/$1.jpg || cp out/$1.png out/$1.jpg; rm -f out/$1.png; }
tapon() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull -q /sdcard/u.xml out/u.xml >/dev/null 2>&1; python3 - "$1" <<'P'
import re,sys,subprocess
s=open('out/u.xml').read()
m=re.search(r'content-desc="'+re.escape(sys.argv[1])+r'[^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',s) or re.search(r'text="'+re.escape(sys.argv[1])+r'[^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',s)
print("tap",sys.argv[1],bool(m))
if m:
    a,b,c,d=map(int,m.groups()); subprocess.run(["adb","shell","input","tap",str((a+c)//2),str((b+d)//2)])
P
}
for p in 0 1 2 3 4 5 6 7 8; do
  adb shell am force-stop bench.share; adb shell am start -n bench.share/bench.GalleryActivity --ei page $p >/dev/null; sleep 6; shot g$p
  if [ $p = 2 ]; then tapon "Chat"; sleep 2; shot g2answers; tapon "All messages"; sleep 2; shot g2chat; fi
done
adb shell am force-stop bench.share
if [ "${BENCH:-1}" = 1 ]; then
adb shell am start -n bench.share/bench.BenchActivity
for i in $(seq 1 26); do sleep 3; [ $((i % 4)) = 0 ] && shot s$i; grep -q "BENCH.*DONE" out/log.txt && break; done
fi
echo "== bench"; grep -a "BENCH" out/log.txt | cut -c1-420
echo "== trouble"; grep -aE "FATAL EXCEPTION|SIGSEGV|SIGABRT|has died|Fatal signal" -A25 out/log.txt | head -80
