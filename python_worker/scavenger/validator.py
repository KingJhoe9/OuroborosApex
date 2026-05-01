"""
Validator — Tests candidate API keys and marks them ACTIVE / RATE_LIMITED / DEAD.
Auto-rotates: ACTIVE keys sorted by latency.
"""

import logging
import time
import requests
from typing import List, Dict, Optional

log = logging.getLogger("Validator")

TEST_PAYLOAD = {
    "messages": [{"role": "user", "content": "Reply with just the word: ALIVE"}],
    "max_tokens": 8,
    "temperature": 0
}

TIMEOUT = 12  # seconds per validation request


class Validator:

    def validate_all(self, candidates: List[Dict], dry_run: bool = False) -> List[Dict]:
        """
        Validate each candidate. Returns list with status set.
        dry_run=True: skip actual HTTP calls, mark all ACTIVE (for testing).
        """
        results = []
        seen_keys = set()

        for candidate in candidates:
            key = candidate.get("apiKey", "")
            if key in seen_keys or len(key) < 8:
                continue
            seen_keys.add(key)

            if dry_run:
                candidate["status"] = "ACTIVE"
                candidate["latency_ms"] = 0
                results.append(candidate)
                continue

            result = self._test_key(candidate)
            results.append(result)
            time.sleep(0.5)  # Avoid hammering endpoints

        # Sort by priority then latency
        results.sort(key=lambda x: (x.get("priority", 99), x.get("latency_ms", 9999)))
        log.info(
            f"Validation complete: "
            f"{sum(1 for r in results if r['status']=='ACTIVE')} ACTIVE, "
            f"{sum(1 for r in results if r['status']=='RATE_LIMITED')} RATE_LIMITED, "
            f"{sum(1 for r in results if r['status']=='DEAD')} DEAD"
        )
        return results

    def _test_key(self, candidate: Dict) -> Dict:
        provider = candidate.get("name", "?")
        key = candidate.get("apiKey", "")
        base_url = candidate.get("baseUrl", "")
        model = candidate.get("model", "gpt-3.5-turbo")

        payload = {**TEST_PAYLOAD, "model": model}
        headers = {
            "Authorization": f"Bearer {key}",
            "Content-Type": "application/json"
        }

        try:
            start = time.monotonic()
            resp = requests.post(
                f"{base_url}/chat/completions",
                json=payload,
                headers=headers,
                timeout=TIMEOUT
            )
            latency = int((time.monotonic() - start) * 1000)

            if resp.status_code == 200:
                candidate["status"] = "ACTIVE"
                candidate["latency_ms"] = latency
                log.info(f"  ✓ [{provider}] ACTIVE ({latency}ms)")
            elif resp.status_code == 429:
                candidate["status"] = "RATE_LIMITED"
                log.warning(f"  ⚠ [{provider}] RATE_LIMITED")
            elif resp.status_code in (401, 403):
                candidate["status"] = "DEAD"
                log.warning(f"  ✗ [{provider}] DEAD (auth fail)")
            else:
                candidate["status"] = "DEAD"
                log.warning(f"  ✗ [{provider}] DEAD ({resp.status_code})")

        except requests.Timeout:
            candidate["status"] = "DEAD"
            log.warning(f"  ✗ [{provider}] TIMEOUT")
        except Exception as e:
            candidate["status"] = "DEAD"
            log.warning(f"  ✗ [{provider}] ERROR: {e}")

        return candidate
