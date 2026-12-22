#!/usr/bin/env bash
# 模拟 adb：让 capture-log.sh 在不连手机的情况下跑通全流程。
# 仅用于离线演示与脚本自测，真实抓日志不要用它。
# 状态目录由环境变量 MOCK_DIR 指定（默认是脚本同目录的 .state），里面的文件：
#   state      none | unauthorized | device
#   pid        当前「应用进程」的 pid；文件不存在表示进程未运行
#   scenario   normal | crash  —— 决定 am start 后使用哪份样例日志
#   exit.txt   模拟 dumpsys activity exit-info 的退出原因
#   crash.txt  模拟系统 crash 缓冲区内容
set -u

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
MOCK_DIR="${MOCK_DIR:-$HERE/.state}"
mkdir -p "$MOCK_DIR"
SERIAL="MOCK123"
STATE_FILE="$MOCK_DIR/state"
[ -f "$STATE_FILE" ] || echo "device" > "$STATE_FILE"

if [ "${1:-}" = "devices" ]; then
  echo "List of devices attached"
  case "$(cat "$STATE_FILE")" in
    none) ;;
    unauthorized) printf '%s\tunauthorized\r\n' "$SERIAL" ;;
    device) printf '%s\tdevice\r\n' "$SERIAL" ;;
  esac
  echo
  exit 0
fi

if [ "${1:-}" = "-s" ]; then shift 2; fi
cmd="${1:-}"; shift || true
sub="$*"

case "$cmd" in
  get-state)
    if [ "$(cat "$STATE_FILE")" = "device" ]; then echo device; else echo "error: device not found" >&2; exit 1; fi
    ;;
  shell)
    case "$sub" in
      pidof*)
        if [ -s "$MOCK_DIR/pid" ]; then cat "$MOCK_DIR/pid"; else exit 1; fi
        ;;
      "getprop ro.product.model") echo "V2502A" ;;
      "getprop ro.build.version.release") echo "16" ;;
      dumpsys\ package*)
        printf 'Package [com.xinji.mood] (mock):\n    versionName=0.1.0\n    versionCode=1\n'
        ;;
      am\ start*)
        next=$(( $(cat "$MOCK_DIR/nextpid" 2>/dev/null || echo 4320) + 1 ))
        echo "$next" > "$MOCK_DIR/nextpid"
        echo "$next" > "$MOCK_DIR/pid"
        cat "$MOCK_DIR/scenario" 2>/dev/null > "$MOCK_DIR/stream_kind" || echo "normal" > "$MOCK_DIR/stream_kind"
        echo "Starting: Intent { cmp=com.xinji.mood/.MainActivity }"
        ;;
      dumpsys\ activity\ exit-info*)
        if [ -s "$MOCK_DIR/exit.txt" ]; then
          echo "ActivityManager:"
          echo "  Application exit info:"
          cat "$MOCK_DIR/exit.txt"
        else
          echo "No exit info for package com.xinji.mood"
        fi
        ;;
      *) : ;;
    esac
    ;;
  logcat)
    case "$sub" in
      *"-b crash -c"*) rm -f "$MOCK_DIR/crash.txt"; exit 0 ;;
      *"-d -b crash"*)
        if [ -s "$MOCK_DIR/crash.txt" ]; then cat "$MOCK_DIR/crash.txt"; fi
        exit 0
        ;;
      *"--pid="*)
        pid="$(cat "$MOCK_DIR/pid" 2>/dev/null || echo 0)"
        kind="$(cat "$MOCK_DIR/stream_kind" 2>/dev/null || echo normal)"
        file="$HERE/sample-app-$kind.log"
        [ -f "$file" ] || file="$HERE/sample-app-normal.log"
        while IFS= read -r line; do
          printf '%s\n' "${line//\{PID\}/$pid}"
          sleep 0.15
        done < "$file"
        # 样例播完后保持「没有新日志」的空闲状态，直到 logcat 被结束
        while :; do sleep 1; done
        ;;
      *)
        while IFS= read -r line; do
          printf '%s\n' "$line"
          sleep 0.15
        done < "$HERE/sample-full.log"
        while :; do sleep 1; done
        ;;
    esac
    ;;
esac
