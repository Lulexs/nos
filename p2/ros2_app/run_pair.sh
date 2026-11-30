#!/usr/bin/env bash
set -euo pipefail

python3 /app/motion_controller.py &
controller_pid=$!
python3 /app/distance_sensor.py &
simulator_pid=$!

cleanup() {
    kill -TERM "$controller_pid" "$simulator_pid" 2>/dev/null || true
    wait "$controller_pid" "$simulator_pid" 2>/dev/null || true
}

trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
wait -n "$controller_pid" "$simulator_pid"
