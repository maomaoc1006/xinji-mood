#!/usr/bin/env bash
# 心迹日志抓取脚本：手机上「心迹」每次进程启动，自动新建一份日志文件并持续记录到进程结束。
# 用法见同目录 README.md，或在 Git Bash 里执行 ./tools/capture-log.sh --help
set -u

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ADB="${ADB:-C:/Users/Lenovo/Android/Sdk/platform-tools/adb.exe}"
if [ ! -f "$ADB" ]; then
  ADB="$(command -v adb 2>/dev/null || true)"
fi
if [ -z "$ADB" ] || [ ! -f "$ADB" ]; then
  echo "[错误] 找不到 adb。请设置环境变量 ADB 指向 adb.exe，例如：" >&2
  echo "       export ADB='C:/Users/Lenovo/Android/Sdk/platform-tools/adb.exe'" >&2
  exit 1
fi

PKG="com.xinji.mood"
ACTIVITY="$PKG/.MainActivity"
OUT_DIR="$ROOT/logs"
MODE="smart"   # smart=只抓应用进程；full=抓整机日志
ONCE=0
LAUNCH=0

usage() {
  cat <<'EOF'
心迹日志抓取脚本

用法：capture-log.sh [选项]

选项：
  --launch      启动后若手机已连接，自动打开一次「心迹」（相当于 adb shell am start）
  --full        抓整机日志（包含系统、通知、闹钟等，用于排查提醒不到、系统杀进程等问题）
                默认只抓「心迹」进程日志 + 会话结束时的 crash 缓冲区与退出原因
  --once        只抓一次启动会话，进程结束后脚本退出（默认一直守着，每次启动都抓）
  --out <目录>  日志输出目录，默认是 <项目根目录>/logs
  -h, --help    显示本帮助

说明：
  * 脚本运行期间，只要手机上的「心迹」进程启动，就会在输出目录新建
    xinji-YYYYMMDD-HHMMSS-pid<PID>.log 并持续写入，直到进程退出。
  * 应用在后台存活期间重新切回前台不会再建新文件，日志仍在同一份里。
  * 按 Ctrl+C 结束脚本；当前这份日志会写上「抓取被手动停止」。
  * Windows 下可直接双击 tools/capture-log.cmd 使用。
EOF
}

while [ $# -gt 0 ]; do
  case "$1" in
    --full) MODE="full"; shift ;;
    --once) ONCE=1; shift ;;
    --launch) LAUNCH=1; shift ;;
    --out)
      if [ $# -lt 2 ]; then echo "[错误] --out 需要一个目录参数" >&2; exit 1; fi
      OUT_DIR="$2"; shift 2 ;;
    -h|--help) usage; exit 0 ;;
    *) echo "[警告] 未知参数：$1（用 --help 查看用法）" >&2; shift ;;
  esac
done

mkdir -p "$OUT_DIR" || { echo "[错误] 无法创建日志目录：$OUT_DIR" >&2; exit 1; }

SERIAL="${ANDROID_SERIAL:-}"
LAST_STATE=""
LOGCAT_PID=""
CUR_FILE=""
CUR_PID=""

say() { printf '[%s] %s\n' "$(date '+%H:%M:%S')" "$*"; }

# ---------- 停止 logcat 流 ----------
stop_logcat() {
  if [ -n "$LOGCAT_PID" ]; then
    kill "$LOGCAT_PID" 2>/dev/null || true
    sleep 0.3
    if kill -0 "$LOGCAT_PID" 2>/dev/null; then
      local winpid
      winpid="$(cat "/proc/$LOGCAT_PID/winpid" 2>/dev/null | tr -d '\r\n')"
      if [ -n "$winpid" ]; then
        taskkill //F //PID "$winpid" >/dev/null 2>&1 || true
      fi
    fi
    wait "$LOGCAT_PID" 2>/dev/null || true
    LOGCAT_PID=""
  fi
}

# ---------- 设备连接状态 ----------
ensure_device() {
  if [ -n "$SERIAL" ] && "$ADB" -s "$SERIAL" get-state >/dev/null 2>&1; then
    if [ "$LAST_STATE" != "ok:$SERIAL" ]; then
      say "已连接手机：$SERIAL"
      LAST_STATE="ok:$SERIAL"
    fi
    return 0
  fi
  SERIAL=""
  local out dev unauth
  out="$("$ADB" devices 2>/dev/null | tr -d '\r')"
  dev="$(printf '%s\n' "$out" | awk 'NR>1 && $2=="device"{print $1; exit}')"
  unauth="$(printf '%s\n' "$out" | awk 'NR>1 && $2=="unauthorized"{print $1; exit}')"
  if [ -n "$dev" ]; then
    SERIAL="$dev"
    LAST_STATE="ok:$SERIAL"
    say "已连接手机：$SERIAL"
    return 0
  fi
  if [ -n "$unauth" ]; then
    if [ "$LAST_STATE" != "unauth:$unauth" ]; then
      say "检测到手机 $unauth，但还未授权：请在手机上勾选「一律允许」并点确定。"
      LAST_STATE="unauth:$unauth"
    fi
  else
    if [ "$LAST_STATE" != "none" ]; then
      say "等待手机连接（请用数据线连接并开启 USB 调试）…"
      LAST_STATE="none"
    fi
  fi
  return 1
}

pick_pid() {
  "$ADB" -s "$SERIAL" shell pidof "$PKG" 2>/dev/null | tr -d '\r' | awk '{print $1}'
}

# ---------- 一次启动会话 ----------
run_session() {
  local pid="$1"
  local ts base f i crash exitinfo model release ver
  ts="$(date '+%Y%m%d-%H%M%S')"
  base="$OUT_DIR/xinji-$ts-pid$pid"
  [ "$MODE" = "full" ] && base="$base-full"
  f="$base.log"
  i=1
  while [ -e "$f" ]; do f="$base-$i.log"; i=$((i + 1)); done

  model="$("$ADB" -s "$SERIAL" shell getprop ro.product.model 2>/dev/null | tr -d '\r')"
  release="$("$ADB" -s "$SERIAL" shell getprop ro.build.version.release 2>/dev/null | tr -d '\r')"
  ver="$("$ADB" -s "$SERIAL" shell dumpsys package "$PKG" 2>/dev/null | tr -d '\r' | awk -F= '/versionName=/{print $2; exit}')"

  {
    echo "===== 心迹日志会话 ====="
    echo "启动时间：$(date '+%Y-%m-%d %H:%M:%S')"
    echo "设备：${model:-未知}  Android ${release:-未知}  序列号 $SERIAL"
    echo "应用：$PKG  版本 ${ver:-未知}  进程 pid=$pid"
    echo "模式：$([ "$MODE" = "full" ] && echo '整机日志（含系统进程）' || echo '应用进程日志 + 结束时的 crash/退出原因')"
    echo "------------------------"
  } > "$f"

  CUR_FILE="$f"
  CUR_PID="$pid"
  CLEANED_CRASH=0
  if [ "$MODE" = "smart" ]; then
    "$ADB" -s "$SERIAL" logcat -b crash -c >/dev/null 2>&1 || true
    CLEANED_CRASH=1
  fi

  if [ "$MODE" = "full" ]; then
    "$ADB" -s "$SERIAL" logcat -v threadtime >> "$f" 2>&1 &
  else
    "$ADB" -s "$SERIAL" logcat -v threadtime --pid="$pid" >> "$f" 2>&1 &
  fi
  LOGCAT_PID=$!

  say "检测到心迹启动（pid=$pid），开始抓取 → $(basename "$f")"

  # 每秒检查：进程是否还活着、logcat 流是否还活着
  local cur
  while :; do
    sleep 1
    if ! kill -0 "$LOGCAT_PID" 2>/dev/null; then
      break
    fi
    cur="$(pick_pid)"
    if [ "$cur" != "$pid" ]; then
      break
    fi
  done

  sleep 0.3
  stop_logcat

  {
    echo
    echo "===== 会话结束 $(date '+%Y-%m-%d %H:%M:%S') ====="
  } >> "$f"

  # 进程退出后补充 crash 缓冲与系统给出的退出原因（best effort，设备断开时自动跳过）
  if [ "$MODE" = "smart" ] && [ "$CLEANED_CRASH" = "1" ]; then
    crash="$("$ADB" -s "$SERIAL" logcat -d -b crash -v threadtime 2>/dev/null | tr -d '\r' | head -c 262144)"
    if [ -n "$crash" ]; then
      {
        echo
        echo "----- 本会话期间系统 crash 缓冲区 -----"
        printf '%s\n' "$crash"
      } >> "$f"
    fi
  fi
  exitinfo="$("$ADB" -s "$SERIAL" shell dumpsys activity exit-info "$PKG" 2>/dev/null | tr -d '\r' | head -80)"
  if printf '%s' "$exitinfo" | grep -q "Application exit info"; then
    {
      echo
      echo "----- 系统记录的退出原因（dumpsys activity exit-info） -----"
      printf '%s\n' "$exitinfo"
    } >> "$f"
  fi

  CUR_FILE=""
  CUR_PID=""
  say "进程已结束，日志已保存：$(basename "$f")"
}

on_signal() {
  echo
  if [ -n "$CUR_FILE" ]; then
    stop_logcat
    printf '\n===== 抓取被手动停止 %s =====\n' "$(date '+%Y-%m-%d %H:%M:%S')" >> "$CUR_FILE"
    say "已停止抓取，当前日志：$(basename "$CUR_FILE")"
  else
    say "已停止抓取。"
  fi
  exit 0
}
trap on_signal INT TERM

say "心迹日志抓取已启动（模式：$([ "$MODE" = "full" ] && echo '整机日志' || echo '应用进程日志')，输出目录：$OUT_DIR）"
say "每次「心迹」进程启动会自动新建一份日志；按 Ctrl+C 结束。"

while :; do
  if ! ensure_device; then
    sleep 2
    continue
  fi

  if [ "$LAUNCH" = "1" ]; then
    LAUNCH=0
    say "正在打开「心迹」…"
    "$ADB" -s "$SERIAL" shell am start -W -n "$ACTIVITY" >/dev/null 2>&1 || \
      say "自动打开失败，请在手机上手动点开「心迹」。"
  fi

  pid="$(pick_pid)"
  if [ -n "$pid" ]; then
    run_session "$pid"
    if [ "$ONCE" = "1" ]; then
      say "已完成一次抓取（--once），退出。"
      exit 0
    fi
    sleep 0.5
  else
    sleep 1
  fi
done
