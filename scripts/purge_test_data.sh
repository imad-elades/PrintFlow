#!/usr/bin/env bash
# Removes test-created rows from Postgres while preserving [DEMO] demo orders/POs/inspections and reference seed data.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

PY="$(command -v python3 || command -v python)"
"$PY" -c "import sys; sys.path.insert(0, 'scripts'); import test_cleanup; test_cleanup.load_dotenv(); test_cleanup.purge_preserving_demo()"
