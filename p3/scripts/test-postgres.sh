#!/usr/bin/env bash
# Run database integration tests in a disposable local PostgreSQL cluster.
set -euo pipefail
cd "$(dirname "$0")/.."

PG_BIN="${PG_BIN:-$(pg_config --bindir)}"
PG_TEST_PORT="${PG_TEST_PORT:-55432}"
STADIUM_TEST_DIR="$(mktemp -d /tmp/stadium-monitor-test.XXXXXX)"

cleanup() {
    "$PG_BIN/pg_ctl" -D "$STADIUM_TEST_DIR/data" -m immediate -w stop >/dev/null 2>&1 || true
    python3 - "$STADIUM_TEST_DIR" <<'PY'
import shutil
import sys
shutil.rmtree(sys.argv[1])
PY
}
trap cleanup EXIT

"$PG_BIN/initdb" -D "$STADIUM_TEST_DIR/data" -U stadium -A trust --no-locale > "$STADIUM_TEST_DIR/init.log"
"$PG_BIN/pg_ctl" -D "$STADIUM_TEST_DIR/data" -l "$STADIUM_TEST_DIR/server.log" \
    -o "-p $PG_TEST_PORT -h 127.0.0.1 -k $STADIUM_TEST_DIR" -w start

for database in measurements analyses; do
    "$PG_BIN/createdb" -h 127.0.0.1 -p "$PG_TEST_PORT" -U stadium "$database"
done

PG_TEST_BASE_URL="jdbc:postgresql://127.0.0.1:$PG_TEST_PORT" ./mvnw -B -ntp verify
