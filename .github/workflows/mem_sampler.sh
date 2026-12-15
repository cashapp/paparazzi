#!/usr/bin/env bash
# Samples memory, swap and Java process RSS every 10s into $1 until killed.
out="$1"; mkdir -p "$out"
{ sysctl hw.memsize hw.ncpu hw.physicalcpu machdep.cpu.brand_string; sw_vers; } > "$out/hw.txt" 2>&1
while true; do
  ts=$(date -u +%H:%M:%S)
  phys=$(top -l 1 -n 0 | grep -E '^PhysMem')
  load=$(sysctl -n vm.loadavg)
  echo "$ts swap[$(sysctl -n vm.swapusage)] $phys load$load" >> "$out/summary.log"
  { echo "== $ts"; vm_stat; } >> "$out/vm_stat.log"
  echo "== $ts" >> "$out/java.log"
  ps -axo pid=,rss=,%cpu=,command= | awk '/[j]ava/ {
    kind="java";
    if ($0 ~ /GradleDaemon/) kind = ($0 ~ /testkit|test-kit/ ? "testkit-daemon" : "gradle-daemon");
    else if ($0 ~ /GradleWorkerMain|Gradle Test Executor/) kind="test-worker";
    else if ($0 ~ /KotlinCompileDaemon/) kind="kotlin-daemon";
    else if ($0 ~ /GradleWrapperMain/) kind="wrapper";
    printf "%s %s %dMB cpu=%s\n", $1, kind, $2/1024, $3 }' >> "$out/java.log"
  total=$(ps -axo rss=,command= | awk '/[j]ava/ {s+=$1} END {printf "%d", s/1024}')
  n=$(ps -axo command= | grep -c '[j]ava')
  echo "$ts java_procs=$n java_rss_total=${total}MB" >> "$out/java_totals.log"
  sleep 10
done
