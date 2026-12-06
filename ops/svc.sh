#!/usr/bin/env bash
# Start/stop one backend service (RAM-constrained JVM; the sandbox has 2 GB total).
# Usage: ops/svc.sh start|stop|status <service>   (service = customer, catalog, order, production, inventory, iot-quality, assistant, notification, communication, document, payment, gateway)
set -u
cd "$(dirname "$0")/.."
SVC="$2"
declare -A PORT=( [customer]=8081 [catalog]=8082 [order]=8083 [production]=8084 [inventory]=8085 [iot-quality]=8086 [assistant]=8088 [notification]=8091 [communication]=8092 [document]=8093 [payment]=8090 [digital-twin]=8089 [gateway]=8087 )
P="${PORT[$SVC]:?$SVC unknown}"
JAR="backend/$SVC-service/target/$SVC-service-1.0.0.jar"
[ "$SVC" = gateway ] && JAR="backend/gateway/target/gateway-1.0.0.jar"
PIDF="/tmp/svc-$SVC.pid"
LOG="/tmp/svc-$SVC.log"
JFLAGS="${JFLAGS:--Xmx110m -Xms32m -Xss384k -XX:+UseSerialGC -XX:MaxMetaspaceSize=96m -XX:ReservedCodeCacheSize=32m -XX:CICompilerCount=1 -XX:-UsePerfData -XX:TieredStopAtLevel=1}"
case "$1" in
  start)
    set -a; . ops/dev.env; set +a
    SERVER_PORT=$P setsid nohup /tmp/jdk21/bin/java $JFLAGS -jar "$JAR" >"$LOG" 2>&1 < /dev/null &
    echo $! > "$PIDF"; echo "$SVC starting (pid $(cat $PIDF), port $P, log $LOG)";;
  stop)
    [ -f "$PIDF" ] && kill "$(cat $PIDF)" 2>/dev/null; sleep 2; [ -f "$PIDF" ] && kill -9 "$(cat $PIDF)" 2>/dev/null; rm -f "$PIDF"; echo "$SVC stopped";;
  status)
    [ -f "$PIDF" ] && kill -0 "$(cat $PIDF)" 2>/dev/null && echo "$SVC UP (pid $(cat $PIDF))" || echo "$SVC DOWN";;
  *) echo "usage: svc.sh start|stop|status <service>"; exit 1;;
esac
