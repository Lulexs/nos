
#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 1 ]]; then
    printf 'Usage: bash %s PATH_TO_ZEPHYR_EXE\n' "$0" >&2
    exit 2
fi

if ! output=$(timeout 10s "$1" --no-rt --stop_at=8.5 2>&1); then
    printf 'Simulator run failed:\n%s\n' "$output" >&2
    exit 1
fi

expected='Temperature: 28 C | Misses: 0 | Temp GPIO=0 | Fault GPIO=0
Temperature: 30 C | Misses: 0 | Temp GPIO=1 | Fault GPIO=0
Temperature: 32 C | Misses: 0 | Temp GPIO=1 | Fault GPIO=0
No fresh sample: sensor busy | Misses: 1 | Temp GPIO=1 | Fault GPIO=0
No fresh sample: sensor busy | Misses: 2 | Temp GPIO=1 | Fault GPIO=0
No fresh sample: sensor busy | Misses: 3 | Temp GPIO=1 | Fault GPIO=0
No fresh sample: sensor busy | Misses: 4 | Temp GPIO=1 | Fault GPIO=0
No fresh sample: sensor busy | Misses: 5 | Temp GPIO=1 | Fault GPIO=1
Temperature: 29 C | Misses: 0 | Temp GPIO=0 | Fault GPIO=0'

actual=$(printf '%s\n' "$output" |
    sed -n -e '/^Temperature: /p' -e '/^No fresh sample: /p')

diff -u <(printf '%s\n' "$expected") <(printf '%s\n' "$actual")
printf 'PASS: temperature threshold, five-miss fault, and recovery verified.\n'
