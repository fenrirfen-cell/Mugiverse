mkdir -p out
adb install -r -g sharebench/build/outputs/apk/debug/sharebench-debug.apk
adb logcat -c; adb logcat -v time > out/log.txt 2>&1 &
sleep 2; adb shell am start -n bench.share/bench.BenchActivity
for i in $(seq 1 26); do sleep 3; adb exec-out screencap -p > out/s$i.png; grep -q "BENCH.*DONE" out/log.txt && break; done
echo "== bench"; grep -a "BENCH" out/log.txt | cut -c1-420
echo "== trouble"; grep -aE "FATAL EXCEPTION|SIGSEGV|SIGABRT|has died|Fatal signal" -A25 out/log.txt | head -80
