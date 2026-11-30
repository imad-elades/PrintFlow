import json, os, subprocess, sys, unittest


def run(seed):
    out = subprocess.run([sys.executable, "simulator.py", "--dry-run", "--count", "30", "--interval", "0", "--seed", str(seed)],
                         capture_output=True, text=True, check=True, cwd=os.path.dirname(os.path.abspath(__file__)) or ".").stdout
    return [line.split(" ", 1) for line in out.strip().splitlines()]


class SimulatorTest(unittest.TestCase):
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
