#!/usr/bin/env bash
set -e

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"

# ── Dev / watch mode ────────────────────────────────────────────────────────
# DEV_MODE=true  → enables devtools (auto-restart on classpath change)
# WATCH_MODE=true → additionally starts a file watcher that auto-compiles
#                    Java sources when src/main/ is modified.
DEV_MODE="${DEV_MODE:-false}"
WATCH_MODE="${WATCH_MODE:-false}"

# ── Cleanup handler ────────────────────────────────────────────────────────────
# All background jobs (mvnw, node, watcher) share the script's process group
# because bash does not enable monitor mode in non-interactive scripts.
# On exit we kill the entire group at once — no need to track individual PIDs.
cleanup() {
  local exit_code=$?
  echo ""
  echo "[start] Shutting down …"

  local my_pid=$$
  local my_pgid
  my_pgid=$(ps -o pgid= "$my_pid" 2>/dev/null | tr -d ' ' || true)

  if [ -n "$my_pgid" ]; then
    # SIGTERM every process in the group except ourselves.
    # This catches mvnw, its forked Java JVM, node, npm, and the
    # file watcher — everything, without tracking individual PIDs.
    ps -o pid= -g "$my_pgid" 2>/dev/null \
      | grep -v "^ *${my_pid} *$" \
      | xargs -r kill 2>/dev/null || true

    sleep 1

    # SIGKILL any stragglers that didn't respond to SIGTERM
    ps -o pid= -g "$my_pgid" 2>/dev/null \
      | grep -v "^ *${my_pid} *$" \
      | xargs -r kill -9 2>/dev/null || true
  fi

  # Final safety net — free the port in case something outside our
  # process group (e.g. wsl-pro-service) is holding it.
  if command -v fuser &>/dev/null; then
    fuser -k "${BACKEND_PORT}/tcp" 2>/dev/null || true
  fi

  echo "[start] Done."
  exit "$exit_code"
}
trap cleanup EXIT INT TERM

# ── Load .env ───────────────────────────────────────────────────────────────
if [ -f "$ROOT_DIR/.env" ]; then
  echo "[start] Loading .env"
  set -a; . "$ROOT_DIR/.env"; set +a
else
  echo "[start] No .env found at $ROOT_DIR/.env — using defaults"
fi

# ── Database (pgvector) ─────────────────────────────────────────────────────
export AGENT_RUN_STORE=jdbc
export AGENT_RAG_STORE=jdbc
export SPRING_DATASOURCE_URL="${SPRING_DATASOURCE_URL:-jdbc:postgresql://localhost:5432/agent_backend}"
export SPRING_DATASOURCE_USERNAME="${SPRING_DATASOURCE_USERNAME:-agent}"
export SPRING_DATASOURCE_PASSWORD="${SPRING_DATASOURCE_PASSWORD:-agent}"

# ── Ports ───────────────────────────────────────────────────────────────────
BACKEND_PORT="${BACKEND_PORT:-8081}"

# Known issue: WSL2's wsl-pro-service intercepts port 5173 and corrupts
# multipart/form-data uploads through the Vite proxy.  We use 5174 to
# bypass it.  See /usr/libexec/wsl-pro-service.
FRONTEND_PORT="${FRONTEND_PORT:-5174}"

# Ensure the backend port is free before starting — stale orphaned JVMs from
# a previous run (or a failed devtools restart) may still hold it.
if command -v fuser &>/dev/null; then
  if fuser "${BACKEND_PORT}/tcp" &>/dev/null; then
    echo "[start] Port $BACKEND_PORT is in use — freeing it …"
    fuser -k "${BACKEND_PORT}/tcp" 2>/dev/null || true
    sleep 1
  fi
else
  # Fallback: kill any leftover Java process that looks like our app
  if pkill -f "agent-backend-demo" 2>/dev/null; then
    echo "[start] Killed stale backend process"
    sleep 1
  fi
fi

# Since the build is already cached (only host-originated src/ changes trigger
# recompile), the first `spring-boot:run` invocation incurs zero Maven overhead
# on warm builds — no separate package step needed.

# ── Backend (Spring Boot) ───────────────────────────────────────────────────
BACKEND_JVM_ARGS="-Xmx512m"
if [ "$DEV_MODE" = "true" ]; then
  BACKEND_JVM_ARGS="$BACKEND_JVM_ARGS -Dspring.devtools.restart.enabled=true"
  echo "[start] DEV_MODE=true — devtools restart enabled"
  echo "[start]   Edit Java sources, then run ./mvnw compile -q to trigger restart"
fi

echo "[start] Starting Spring Boot backend on port $BACKEND_PORT …"
cd "$ROOT_DIR"
./mvnw spring-boot:run \
  -q \
  -Dspring-boot.run.jvmArguments="$BACKEND_JVM_ARGS" \
  -Dspring-boot.run.arguments="--server.port=$BACKEND_PORT" \
  > /tmp/agent-backend.log 2>&1 &
BACKEND_PID=$!
echo "[start] Backend PID $BACKEND_PID — logs: tail -f /tmp/agent-backend.log"

# ── Optional: file watcher for automatic recompilation ─────────────────────
if [ "$WATCH_MODE" = "true" ]; then
  if command -v inotifywait &>/dev/null; then
    (
      while true; do
        inotifywait -q -r -e modify -e close_write \
          --exclude '(target/|\.git/)' \
          "$ROOT_DIR/src/main/" 2>/dev/null || true
        sleep 1
        echo "[watch] Source changed → recompiling …"
        cd "$ROOT_DIR"
        if ./mvnw compile -q 2>/tmp/agent-compile-err.log; then
          echo "[watch] Compile OK — devtools will restart the backend"
        else
          echo "[watch] Compile FAILED — see /tmp/agent-compile-err.log"
        fi
      done
    ) &
    echo "[start] File watcher enabled (PID $!)"
    echo "[start]   Automatically recompiles on src/main/ changes"
  else
    echo "[start] WARNING: WATCH_MODE=true but 'inotifywait' not found."
    echo "[start]   Install inotify-tools: sudo apt install inotify-tools"
  fi
fi

# ── Frontend (Vite) ─────────────────────────────────────────────────────────
echo "[start] Starting Vite frontend on port $FRONTEND_PORT …"
cd "$ROOT_DIR/frontend"
export VITE_BACKEND_TARGET="http://localhost:${BACKEND_PORT}"
npm run dev -- --port "$FRONTEND_PORT" \
  > /tmp/agent-frontend.log 2>&1 &
FRONTEND_PID=$!
echo "[start] Frontend PID $FRONTEND_PID — logs: tail -f /tmp/agent-frontend.log"

# ── Wait for backend ────────────────────────────────────────────────────────
echo "[start] Waiting for backend health …"
for i in $(seq 1 30); do
  if curl --noproxy "*" -sfS "http://127.0.0.1:${BACKEND_PORT}/actuator/health" > /dev/null 2>&1; then
    echo "[start] Backend is UP at http://localhost:${BACKEND_PORT}"
    break
  fi
  if [ "$i" -eq 30 ]; then
    echo "[start] Backend failed to start — check /tmp/agent-backend.log"
    exit 1
  fi
  sleep 2
done

echo ""
echo "  Backend  → http://localhost:${BACKEND_PORT}    (health: http://localhost:${BACKEND_PORT}/actuator/health)"
echo "  Frontend → http://localhost:${FRONTEND_PORT}"
echo ""
echo "[start] Frontend talks directly to backend via CORS at http://localhost:${BACKEND_PORT}"
echo "[start]     (Vite proxy forwards /api and /actuator as fallback)"
echo ""

# Wait for either process to exit
wait
