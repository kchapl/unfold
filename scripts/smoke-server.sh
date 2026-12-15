#!/usr/bin/env bash
set -euo pipefail

JAR="${1:-server/target/scala-3.9.0/unfold-server.jar}"
PORT="${PORT:-5058}"
BASE_URL="http://127.0.0.1:${PORT}"
LOG="$(mktemp)"

cleanup() {
  if [[ -n "${SERVER_PID:-}" ]] && kill -0 "$SERVER_PID" 2>/dev/null; then
    kill "$SERVER_PID" 2>/dev/null || true
    wait "$SERVER_PID" 2>/dev/null || true
  fi
  rm -f "$LOG"
}
trap cleanup EXIT

PORT="$PORT" HOST="127.0.0.1" java -jar "$JAR" >"$LOG" 2>&1 &
SERVER_PID=$!

READY=0
for _ in $(seq 1 60); do
  if curl -fsS "$BASE_URL/" >/dev/null 2>&1; then
    READY=1
    break
  fi
  if ! kill -0 "$SERVER_PID" 2>/dev/null; then
    echo "Server exited early:" >&2
    cat "$LOG" >&2
    exit 1
  fi
  sleep 0.5
done

if [[ "$READY" -ne 1 ]]; then
  echo "Server did not become ready at $BASE_URL." >&2
  cat "$LOG" >&2
  exit 1
fi

PAGE="$(curl -fsS "$BASE_URL/")"
if ! grep -q 'id="app"' <<<"$PAGE"; then
  echo "Placeholder page did not contain the app container." >&2
  exit 1
fi

HEADERS="$(curl -fsS -D - -o /dev/null "$BASE_URL/assets/main.js")"
if ! grep -iq '^content-type:.*javascript' <<<"$HEADERS"; then
  echo "Web bundle was not served with a JavaScript content type:" >&2
  echo "$HEADERS" >&2
  exit 1
fi

BUNDLE="$(curl -fsS "$BASE_URL/assets/main.js")"
if [[ -z "$BUNDLE" ]]; then
  echo "Web bundle was empty." >&2
  exit 1
fi

echo "Server smoke test passed at $BASE_URL."
