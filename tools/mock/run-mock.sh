#!/usr/bin/env bash
# 离线模拟：不连手机，用 tools/mock/mock-adb.sh + 样例日志把 capture-log.sh 完整跑一遍。
# 演示日志输出到 logs/demo/smart 与 logs/demo/full，控制台输出在同目录 console-*.txt。
set -u

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$HERE/../.." && pwd)"
CAP="$ROOT/tools/capture-log.sh"
OUT_ROOT="$ROOT/logs/demo"
SMART_DIR="$OUT_ROOT/smart"
FULL_DIR="$OUT_ROOT/full"
export MOCK_DIR="${MOCK_DIR:-/tmp/xinji-mock-state}"
export ADB="$HERE/mock-adb.sh"

step() { printf '[demo] %s\n' "$*"; }
line() { printf '\n========== %s ==========\n' "$*"; }

CAP_PID=""
cleanup() {
  if [ -n "$CAP_PID" ] && kill -0 "$CAP_PID" 2>/dev/null; then
    kill -TERM "$CAP_PID" 2>/dev/null || true
    wait "$CAP_PID" 2>/dev/null || true
  fi
}
trap cleanup EXIT

reset_mock() {
  mkdir -p "$MOCK_DIR"
  rm -f "$MOCK_DIR"/*
  echo none > "$MOCK_DIR/state"
}

log_count() { ls "$1"/*.log 2>/dev/null | wc -l | tr -d ' '; }

wait_new_log() { # 目录 目标数量；打印最新文件名
  local want="$2" i=0
  while [ "$(log_count "$1")" -lt "$want" ] && [ "$i" -lt 80 ]; do sleep 0.15; i=$((i + 1)); done
  ls "$1"/*.log 2>/dev/null | sort | tail -1
}

wait_msg() { # 文件 关键字
  local f="$1" pat="$2" i=0
  while [ "$i" -lt 80 ]; do
    if [ -f "$f" ] && grep -q "$pat" "$f" 2>/dev/null; then return 0; fi
    sleep 0.15; i=$((i + 1))
  done
  return 1
}

mkdir -p "$SMART_DIR" "$FULL_DIR"
rm -f "$SMART_DIR"/*.log "$FULL_DIR"/*.log "$OUT_ROOT/console-smart.txt" "$OUT_ROOT/console-full.txt"
reset_mock

line "阶段 1：默认模式（持续等待，每次启动新建一份日志）"
step "启动 capture-log.sh，初始状态：未连接手机"
bash "$CAP" --out "$SMART_DIR" > "$OUT_ROOT/console-smart.txt" 2>&1 &
CAP_PID=$!
sleep 2

step "模拟「手机已插上但未授权 USB 调试」"
echo unauthorized > "$MOCK_DIR/state"
sleep 2

step "模拟「手机已授权」"
echo device > "$MOCK_DIR/state"
sleep 2

step "模拟第 1 次启动：正常使用（记心情 → 时间线 → 切后台）"
echo normal > "$MOCK_DIR/scenario"
"$HERE/mock-adb.sh" shell am start -W -n com.xinji.mood/.MainActivity > /dev/null
f1="$(wait_new_log "$SMART_DIR" 1)"
sleep 3
PID1="$(cat "$MOCK_DIR/pid" 2>/dev/null || echo '?')"

step "模拟：进程存活数秒后被系统回收（KILLED），会话应自动收尾"
printf '  timestamp=2026-12-18 09:10:57.000\n  pid=%s\n  process=com.xinji.mood\n  reason=KILLED\n  description=cached process killed by LMK\n' "$PID1" > "$MOCK_DIR/exit.txt"
rm -f "$MOCK_DIR/pid"
wait_msg "$f1" "会话结束"
sleep 1

step "模拟第 2 次启动：进入摘要导出后崩溃（应新建第二份日志）"
rm -f "$MOCK_DIR/exit.txt"
echo crash > "$MOCK_DIR/scenario"
"$HERE/mock-adb.sh" shell am start -W -n com.xinji.mood/.MainActivity > /dev/null
f2="$(wait_new_log "$SMART_DIR" 2)"
sleep 1
PID2="$(cat "$MOCK_DIR/pid" 2>/dev/null || echo '?')"
cat > "$MOCK_DIR/crash.txt" <<CR
12-18 09:12:05.300  $PID2  $PID2 E AndroidRuntime: FATAL EXCEPTION: main
12-18 09:12:05.300  $PID2  $PID2 E AndroidRuntime: Process: com.xinji.mood, PID: $PID2
12-18 09:12:05.300  $PID2  $PID2 E AndroidRuntime: java.lang.NullPointerException: Attempt to invoke virtual method 'int android.graphics.pdf.PdfDocument\$Page.getHeight()' on a null object reference
12-18 09:12:05.300  $PID2  $PID2 E AndroidRuntime: 	at com.xinji.mood.domain.SummaryPdf.build(SummaryPdf.kt:42)
CR
printf '  timestamp=2026-12-18 09:12:05.410\n  pid=%s\n  process=com.xinji.mood\n  reason=CRASH\n  description=crash\n' "$PID2" > "$MOCK_DIR/exit.txt"
sleep 2
rm -f "$MOCK_DIR/pid"
wait_msg "$f2" "会话结束"
sleep 1

step "模拟用户按 Ctrl+C / 关闭窗口结束脚本"
kill -TERM "$CAP_PID" 2>/dev/null || true
wait "$CAP_PID" 2>/dev/null || true
CAP_PID=""

line "阶段 2：整机日志模式（--full --once --launch）"
rm -f "$MOCK_DIR/state" "$MOCK_DIR/pid" "$MOCK_DIR/exit.txt" "$MOCK_DIR/crash.txt"
echo device > "$MOCK_DIR/state"
echo normal > "$MOCK_DIR/scenario"
bash "$CAP" --full --once --launch --out "$FULL_DIR" > "$OUT_ROOT/console-full.txt" 2>&1 &
CAP_PID=$!
ff="$(wait_new_log "$FULL_DIR" 1)"
sleep 3
step "模拟应用退到后台进程结束，--once 应自动收尾并退出"
rm -f "$MOCK_DIR/pid"
wait "$CAP_PID" 2>/dev/null || true
CAP_PID=""

line "生成结果"
printf '输出文件：\n'
find "$OUT_ROOT" -type f \( -name '*.log' -o -name 'console-*.txt' \) | sort | while IFS= read -r f; do
  printf '  %-58s %s 行\n' "${f#"$ROOT/"}" "$(wc -l < "$f" | tr -d ' ')"
done
printf '\n--- 默认模式控制台输出 ---\n'
cat "$OUT_ROOT/console-smart.txt"
printf '\n--- --full 模式控制台输出 ---\n'
cat "$OUT_ROOT/console-full.txt"
printf '\n--- 第 2 次会话日志（崩溃会话，完整） ---\n'
[ -n "${f2:-}" ] && cat "$f2"
printf '\n[完成] 演示日志目录：%s\n' "$OUT_ROOT"
