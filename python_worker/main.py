#!/usr/bin/env python3
"""
╔══════════════════════════════════════════════════════════╗
║  OUROBOROS APEX — Python Scavenger Worker               ║
║  Orchestrates: KeyHunter → Validator → VaultWriter       ║
║  Runs every 6 hours. Serves fresh keys via Flask.        ║
╚══════════════════════════════════════════════════════════╝
"""

import schedule
import time
import logging
import argparse
import json
from pathlib import Path
from threading import Thread

from flask import Flask, jsonify

from scavenger.key_hunter import KeyHunter
from scavenger.validator import Validator

# ── Logging ───────────────────────────────────────────────
logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s [%(levelname)s] %(name)s — %(message)s",
    datefmt="%Y-%m-%d %H:%M:%S"
)
log = logging.getLogger("OuroborosScavenger")

VAULT_PATH = Path(__file__).parent / "scavenger" / "neuron_registry.json"

# ── Flask server (Android pulls keys over local Wi-Fi) ────
app = Flask("OuroborosVaultServer")

@app.route("/vault", methods=["GET"])
def vault():
    if VAULT_PATH.exists():
        return jsonify(json.loads(VAULT_PATH.read_text()))
    return jsonify([]), 404

@app.route("/health", methods=["GET"])
def health():
    return jsonify({"status": "APEX_ONLINE", "vault_size": len(load_vault())})

def run_flask():
    log.info("Flask vault server starting on :5055")
    app.run(host="0.0.0.0", port=5055, debug=False, use_reloader=False)


# ── Core scavenger cycle ──────────────────────────────────
def scavenge_cycle(dry_run: bool = False):
    log.info("▶ Scavenger cycle starting.")
    try:
        hunter = KeyHunter()
        candidates = hunter.hunt()
        log.info(f"  Discovered {len(candidates)} candidate keys.")

        validator = Validator()
        validated = validator.validate_all(candidates, dry_run=dry_run)
        active = [k for k in validated if k.get("status") == "ACTIVE"]
        log.info(f"  Validated: {len(active)} ACTIVE keys.")

        if not dry_run:
            write_vault(validated)
            log.info(f"  vault.json updated with {len(validated)} entries.")

    except Exception as e:
        log.error(f"Scavenger cycle failed: {e}", exc_info=True)

    log.info("✓ Scavenger cycle complete.")


def write_vault(providers: list):
    VAULT_PATH.parent.mkdir(parents=True, exist_ok=True)
    VAULT_PATH.write_text(json.dumps(providers, indent=2))


def load_vault() -> list:
    if VAULT_PATH.exists():
        return json.loads(VAULT_PATH.read_text())
    return []


# ── Entry point ───────────────────────────────────────────
if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="Ouroboros Apex Scavenger Worker")
    parser.add_argument("--dry-run", action="store_true", help="Hunt and validate but don't write vault")
    parser.add_argument("--once", action="store_true", help="Run one cycle and exit")
    parser.add_argument("--interval-hours", type=int, default=6, help="Cycle interval in hours")
    args = parser.parse_args()

    if args.dry_run or args.once:
        scavenge_cycle(dry_run=args.dry_run)
    else:
        # Start Flask server in background thread
        Thread(target=run_flask, daemon=True).start()

        # Run immediately on start
        scavenge_cycle()

        # Schedule recurring cycles
        schedule.every(args.interval_hours).hours.do(scavenge_cycle)
        log.info(f"Scheduler active — cycling every {args.interval_hours}h. Flask on :5055.")

        while True:
            schedule.run_pending()
            time.sleep(60)
