#!/usr/bin/env python3
"""PrintFlow machine simulator (M3-07). Publishes simulated telemetry to MQTT.

Topic   : printflow/machines/<machineCode>/telemetry
Payload : {"machineCode","timestamp"(ISO-8601 UTC),"status","temperature","counter","speed","cycleTimeSeconds","metrics":{channel: number}}
Status  : IDLE | RUNNING | STOPPED | ERROR | MAINTENANCE

Reproducible: the same --seed always produces the same sequence of states and values.
Machines must exist in iot-quality-service (scripts/seed_demo.py creates them): unknown machines are ignored (RG10).
"""
import argparse, json, os, random, sys, time
from datetime import datetime, timezone

MACHINES = [
    {"code": "M-DTF-01", "type": "DTF", "base_temp": 55.0, "cycle": 32.0},
    {"code": "M-DTF-02", "type": "DTF", "base_temp": 55.0, "cycle": 34.0},
    {"code": "M-DRY-01", "type": "DRYER", "base_temp": 160.0, "cycle": 90.0},
    {"code": "M-PRESS-01", "type": "PRESS", "base_temp": 170.0, "cycle": 25.0},
]
# Extra channels (payload "metrics"). Ink/film/waste drain per running tick; energy integrates power over the tick length.
INK_DRAIN = {"inkC": 0.30, "inkM": 0.26, "inkY": 0.22, "inkK": 0.34, "inkW": 0.55}   # % per running tick
POWER_KW = {"DTF": (0.9, 1.4, 0.15), "PRESS": (2.2, 3.0, 0.2), "DRYER": (8.0, 12.0, 1.2)}   # running min, max, idle
# probability of moving from a state to another at each tick
TRANSITIONS = {
    "IDLE": [("RUNNING", 0.30), ("MAINTENANCE", 0.01)],
    "RUNNING": [("IDLE", 0.05), ("ERROR", 0.03), ("STOPPED", 0.02)],
    "STOPPED": [("RUNNING", 0.40)],
    "ERROR": [("MAINTENANCE", 0.40)],
    "MAINTENANCE": [("IDLE", 0.35)],
}


class Machine:
    def __init__(self, spec, rng):
        self.code, self.base_temp, self.cycle, self.rng = spec["code"], spec["base_temp"], spec["cycle"], rng
        self.type = spec.get("type", "DTF")
        self.status, self.counter = "IDLE", 0
        self.ink = {k: rng.uniform(55, 98) for k in INK_DRAIN}
        self.film, self.waste, self.energy, self.runtime = 48.0 + rng.uniform(0, 12), rng.uniform(5, 40), rng.uniform(50, 400), rng.uniform(200, 900)
        self.good = self.reject = 0

    def metrics(self, running, dt):
        r = self.rng
        lo, hi, idle = POWER_KW[self.type]
        power = r.uniform(lo, hi) if running else idle * r.uniform(0.9, 1.1)
        self.energy += power * dt / 3600.0
        if running:
            self.runtime += dt / 3600.0
            if r.random() < 0.97: self.good += 1
            else: self.reject += 1
        m = {"powerKw": round(power, 2), "energyKwh": round(self.energy, 3), "runtimeH": round(self.runtime, 2),
             "goodCount": self.good, "rejectCount": self.reject,
             "vibrationMms": round(r.uniform(1.0, 2.4) if running else r.uniform(0.1, 0.3), 2)}
        if self.type == "DTF":
            for k, d in INK_DRAIN.items():
                if running: self.ink[k] -= d * r.uniform(0.8, 1.2)
                if self.ink[k] < 2: self.ink[k] = 100.0          # operator refill
                m[k] = round(self.ink[k], 1)
            if running:
                self.film -= 0.42 * r.uniform(0.9, 1.1); self.waste = min(100.0, self.waste + 0.35)
            if self.film < 1: self.film = 50.0
            m.update({"filmRemainingM": round(self.film, 1), "wasteTankPct": round(self.waste, 1), "humidityPct": round(r.uniform(44, 56), 1)})
        elif self.type == "PRESS":
            m.update({"pressureBar": round(r.uniform(5.0, 5.4), 2) if running else round(r.uniform(5.5, 5.7), 2), "dwellTimeS": round(r.uniform(12, 15), 1) if running else 0.0})
        else:
            m.update({"beltSpeedMpm": round(r.uniform(0.8, 1.2), 2) if running else 0.0, "fanRpm": round(r.uniform(1350, 1500)) if running else round(r.uniform(200, 320)),
                      "humidityPct": round(r.uniform(18, 28), 1)})
        return m

    def tick(self, dt=3.0):
        r = self.rng.random()
        acc = 0.0
        for nxt, p in TRANSITIONS[self.status]:
            acc += p
            if r < acc:
                self.status = nxt
                break
        running = self.status == "RUNNING"
        if running:
            self.counter += 1
        temp = self.base_temp + (self.rng.uniform(-2, 2) if running else self.rng.uniform(-30, -20))
        if self.status == "ERROR":
            temp = self.base_temp + self.rng.uniform(15, 30)   # overheating
        mt = self.metrics(running, dt)
        if self.type == "DRYER":
            mt["exhaustTempC"] = round(temp - self.rng.uniform(30, 40), 1) if running else round(temp * 0.8, 1)
        return {
            "machineCode": self.code,
            "timestamp": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%S.%f")[:-3] + "Z",
            "status": self.status,
            "temperature": round(temp, 1),
            "counter": self.counter,
            "speed": round(self.rng.uniform(0.9, 1.3), 2) if running else 0.0,
            "cycleTimeSeconds": round(self.cycle + self.rng.uniform(-1.5, 1.5), 1) if running else 0.0,
            "metrics": mt,
        }


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--host", default=os.getenv("MQTT_HOST", "localhost"))
    ap.add_argument("--port", type=int, default=int(os.getenv("MQTT_PORT", "1883")))
    ap.add_argument("--interval", type=float, default=float(os.getenv("SIM_INTERVAL", "3")), help="seconds between ticks")
    ap.add_argument("--count", type=int, default=0, help="number of ticks (0 = run forever)")
    ap.add_argument("--seed", type=int, default=42)
    ap.add_argument("--dry-run", action="store_true", help="print payloads, do not connect to a broker")
    ap.add_argument("--user", default=os.getenv("MQTT_USER", ""))
    ap.add_argument("--password", default=os.getenv("MQTT_PASSWORD", ""))
    a = ap.parse_args()

    rng = random.Random(a.seed)
    machines = [Machine(m, random.Random(rng.random())) for m in MACHINES]
    client = None
    if not a.dry_run:
        import paho.mqtt.client as mqtt
        try:
            client = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2, client_id="printflow-simulator")
        except AttributeError:          # paho-mqtt 1.x
            client = mqtt.Client(client_id="printflow-simulator")
        if a.user:
            client.username_pw_set(a.user, a.password)
        client.connect(a.host, a.port, keepalive=30)
        client.loop_start()

    n = 0
    try:
        while a.count == 0 or n < a.count:
            for m in machines:
                payload = json.dumps(m.tick(a.interval))
                topic = f"printflow/machines/{m.code}/telemetry"
                if client:
                    client.publish(topic, payload, qos=1)
                print(topic, payload, flush=True)
            n += 1
            if a.count == 0 or n < a.count:
                time.sleep(a.interval)
    except KeyboardInterrupt:
        pass
    finally:
        if client:
            client.loop_stop(); client.disconnect()


if __name__ == "__main__":
    sys.exit(main())
