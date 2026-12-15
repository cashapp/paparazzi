#!/usr/bin/env bash
# Samples memory, swap, load, Java RSS and per-JVM GC time every 10s into $1 until killed.
out="$1"; mkdir -p "$out"
{ sysctl hw.memsize hw.ncpu hw.physicalcpu machdep.cpu.brand_string; sw_vers; } > "$out/hw.txt" 2>&1
JSTAT="${JAVA_HOME:+$JAVA_HOME/bin/}jstat"
i=0
while true; do
  ts=$(date -u +%H:%M:%S)
  phys=$(top -l 1 -n 0 | grep -E '^PhysMem')
  echo "$ts swap[$(sysctl -n vm.swapusage)] $phys load$(sysctl -n vm.loadavg)" >> "$out/summary.log"
  { echo "== $ts"; vm_stat; } >> "$out/vm_stat.log"
  echo "== $ts" >> "$out/java.log"
  ps -axo pid=,rss=,%cpu=,command= | awk '/[j]ava/ {
    kind="java"; xmx="-";
    if ($0 ~ /GradleDaemon/) kind = ($0 ~ /test-kit|testkit/ ? "testkit-daemon" : "gradle-daemon");
    else if ($0 ~ /GradleWorkerMain|Gradle Test Executor/) kind="test-worker";
    else if ($0 ~ /KotlinCompileDaemon/) kind="kotlin-daemon";
    else if ($0 ~ /GradleWrapperMain/) kind="wrapper";
    if (match($0, /-Xmx[0-9]+[kmgKMG]?/)) xmx=substr($0, RSTART, RLENGTH);
    printf "%s %s %s %dMB cpu=%s\n", $1, kind, xmx, $2/1024, $3 }' >> "$out/java.log"
  for pid in $(pgrep -f java); do
    if [ ! -e "$out/cmd.$pid" ]; then ps -o command= -p "$pid" | cut -c1-2000 > "$out/cmd.$pid"; fi
  done
  if [ $((i % 3)) -eq 0 ]; then
    for pid in $(pgrep -f java); do
      g=$("$JSTAT" -gcutil "$pid" 2>/dev/null | tail -1)
      [ -n "$g" ] && echo "$ts $pid $g" >> "$out/gc.log"
    done
  fi
  total=$(ps -axo rss=,command= | awk '/[j]ava/ {s+=$1} END {printf "%d", s/1024}')
  echo "$ts java_procs=$(pgrep -f java | wc -l | tr -d ' ') java_rss_total=${total}MB" >> "$out/java_totals.log"
  i=$((i+1))
  sleep 10
done
