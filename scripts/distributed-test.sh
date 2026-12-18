#!/usr/bin/env bash
# Distributed test: server and clients run as separate JVM processes and talk
# over real TCP sockets. On one computer all processes use localhost; on two
# laptops run the server part on laptop A and set HOST to A's IP on laptop B.
#
# Usage: scripts/distributed-test.sh [host] [port]
# With a host other than localhost the script does not start a server and
# D3 must be done by stopping the server on the other laptop by hand.
#   (build first: mvn package)
set -u
HOST=${1:-localhost}
PORT=${2:-7001}
DIR=$(cd "$(dirname "$0")/.." && pwd)
JAR_DIR="$DIR/target"
WORK=$(mktemp -d)
cd "$WORK"
echo "working dir: $WORK"

start_server() {
  java -jar "$JAR_DIR/server.jar" "$PORT" dist.db > server.out 2>&1 &
  SERVER_PID=$!
  for i in $(seq 1 50); do
    grep -q "listening on port" server.out 2>/dev/null && return 0
    sleep 0.2
  done
  echo "server did not start"; cat server.out; exit 1
}

bot() { # name opponent games [delayMs]
  exec java -cp "$JAR_DIR/client.jar" tictactoe.client.BotClient "$HOST" "$PORT" "$1" pw1234 "$2" "$3" "${4:-0}"
}

if [ "$HOST" = "localhost" ]; then start_server; fi

echo "== D1: 5 pairs of bot processes, 10 games each =="
PIDS=()
for i in 1 2 3 4 5; do
  bot "dwait$i" - 10 > "dwait$i.out" 2>&1 & PIDS+=($!)
  bot "dinv$i" "dwait$i" 10 > "dinv$i.out" 2>&1 & PIDS+=($!)
done
FAIL=0
for p in "${PIDS[@]}"; do wait "$p" || FAIL=$((FAIL+1)); done
grep -h "games=" d*.out
echo "D1 processes failed: $FAIL"

echo "== D2: kill -9 one client process in the middle of a game =="
bot victim - 1000 200 > victim.out 2>&1 & VICTIM=$!
bot survivor victim 1000 200 > survivor.out 2>&1 & SURV=$!
sleep 4
kill -9 $VICTIM
wait $SURV; echo "survivor exit code: $?"
grep -h "games=" survivor.out
grep -E "victim|room [0-9]+ closed" server.out | grep -v "logged in\|registered\|connection from" | tail -4

echo "== D3: stop the server while clients are connected =="
bot waiter1 - 1000 200 > waiter1.out 2>&1 & W1=$!
bot waiter2 waiter1 1000 200 > waiter2.out 2>&1 & W2=$!
sleep 4
kill $SERVER_PID          # normal stop: the server sends BYE
wait $W1; echo "client 1 exit code: $?"
wait $W2; echo "client 2 exit code: $?"
grep -h "FAILURE" waiter1.out waiter2.out

echo "== D4: client started while the server is down =="
( bot nobody - 1 > nobody.out 2>&1 ); echo "exit code: $?"; grep -v "Picked up" nobody.out

echo "== server log (warnings) =="
grep -E "WARNING|SEVERE" server.out | head -5
echo "done, logs in $WORK"
