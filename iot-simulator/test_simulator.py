import json, os, subprocess, sys, unittest


def run(seed):
    out = subprocess.run([sys.executable, "simulator.py", "--dry-run", "--count", "30", "--interval", "0", "--seed", str(seed)],
                         capture_output=True, text=True, check=True, cwd=os.path.dirname(os.path.abspath(__file__)) or ".").stdout
    return [line.split(" ", 1) for line in out.strip().splitlines()]


class SimulatorTest(unittest.TestCase):
    def test_metrics_channels_per_type(self):
        seen = {}
        for topic, payload in run(3):
            p = json.loads(payload); seen[p["machineCode"]] = p["metrics"]
            m = p["metrics"]
            for k in ("powerKw", "energyKwh", "runtimeH", "goodCount", "rejectCount", "vibrationMms"):
                self.assertIn(k, m)
            self.assertTrue(all(isinstance(v, (int, float)) for v in m.values()))
        for k in ("inkC", "inkM", "inkY", "inkK", "inkW", "filmRemainingM", "wasteTankPct"): self.assertIn(k, seen["M-DTF-01"])
        self.assertIn("pressureBar", seen["M-PRESS-01"]); self.assertIn("fanRpm", seen["M-DRY-01"]); self.assertIn("beltSpeedMpm", seen["M-DRY-01"])

    def test_energy_and_ink_behaviour(self):
        last = {}
        for _, payload in run(5):
            p = json.loads(payload); m = p["metrics"]; c = p["machineCode"]
            if c in last: self.assertGreaterEqual(m["energyKwh"], last[c]["energyKwh"])
            self.assertTrue(0 <= m.get("inkW", 0) <= 100)
            last[c] = m

    def test_payload_contract(self):
        rows = run(1)
        self.assertEqual(len(rows), 30 * 4)
        for topic, payload in rows:
            p = json.loads(payload)
            self.assertTrue(topic.startswith("printflow/machines/") and topic.endswith("/telemetry"))
            self.assertEqual(topic.split("/")[2], p["machineCode"])
            self.assertIn(p["status"], {"IDLE", "RUNNING", "STOPPED", "ERROR", "MAINTENANCE"})
            self.assertTrue(p["timestamp"].endswith("Z"))
            for k in ("temperature", "counter", "speed", "cycleTimeSeconds"):
                self.assertIn(k, p)

    def test_counter_never_decreases_per_machine(self):
        last = {}
        for _, payload in run(7):
            p = json.loads(payload)
            self.assertGreaterEqual(p["counter"], last.get(p["machineCode"], 0))
            last[p["machineCode"]] = p["counter"]

    def test_reproducible_state_sequence(self):
        seq = lambda s: [json.loads(x[1])["status"] for x in run(s)]
        self.assertEqual(seq(5), seq(5))


if __name__ == "__main__":
    unittest.main()
