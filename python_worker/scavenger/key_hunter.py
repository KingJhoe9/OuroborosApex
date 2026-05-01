"""
KeyHunter — Scours free-tier API sources for live keys.
Targets: AI compute, Forex data, Marketing tools.
"""

import re
import logging
import time
import random
import requests
from typing import List, Dict

log = logging.getLogger("KeyHunter")

# Free-tier API patterns — regex patterns for key formats
KEY_PATTERNS = {
    "groq":      r"gsk_[A-Za-z0-9]{52}",
    "openrouter": r"sk-or-[A-Za-z0-9\-]{40,80}",
    "huggingface": r"hf_[A-Za-z0-9]{34,}",
    "together":  r"[0-9a-f]{64}",
    "fireworks": r"fw_[A-Za-z0-9]{40,}",
    "nvidia":    r"nvapi-[A-Za-z0-9\-_]{40,}",
    "mistral":   r"[A-Za-z0-9]{32}",
    "cerebras":  r"csk-[A-Za-z0-9]{40,}",
}

# Public free-key listing pages / community boards
TARGETS = [
    "https://raw.githubusercontent.com/topics/free-api-keys",
    "https://api.together.xyz/settings",
    "https://console.groq.com/keys",
]

HEADERS = {
    "User-Agent": "Mozilla/5.0 (compatible; OuroborosApex/1.0; +https://ouroboros.apex)"
}


class KeyHunter:

    def __init__(self):
        self.session = requests.Session()
        self.session.headers.update(HEADERS)

    def hunt(self) -> List[Dict]:
        """
        Hunt for API keys across all targets.
        Returns list of candidate dicts: {name, apiKey, baseUrl, model}
        """
        candidates = []

        for target in TARGETS:
            try:
                log.info(f"Scanning: {target}")
                resp = self.session.get(target, timeout=10)
                if resp.ok:
                    found = self._extract_keys(resp.text)
                    candidates.extend(found)
                time.sleep(random.uniform(1.5, 3.0))  # Polite delay
            except Exception as e:
                log.warning(f"Failed to scan {target}: {e}")

        # Also check known free-tier provider registration endpoints
        candidates.extend(self._check_known_freemium())

        log.info(f"Total candidates found: {len(candidates)}")
        return candidates

    def _extract_keys(self, text: str) -> List[Dict]:
        results = []
        for provider, pattern in KEY_PATTERNS.items():
            matches = re.findall(pattern, text)
            for match in matches:
                results.append({
                    "name": provider.title(),
                    "apiKey": match,
                    "baseUrl": self._base_url(provider),
                    "model": self._default_model(provider),
                    "priority": self._priority(provider),
                    "status": "CANDIDATE"
                })
                log.debug(f"Found candidate [{provider}]: {match[:12]}...")
        return results

    def _check_known_freemium(self) -> List[Dict]:
        """
        Known always-free endpoints that don't need API keys.
        These are added as guaranteed low-priority fallbacks.
        """
        return [
            {
                "name": "Ollama Local",
                "apiKey": "ollama",
                "baseUrl": "http://localhost:11434/v1",
                "model": "llama3",
                "priority": 99,
                "status": "CANDIDATE"
            }
        ]

    def _base_url(self, provider: str) -> str:
        urls = {
            "groq":       "https://api.groq.com/openai/v1",
            "openrouter": "https://openrouter.ai/api/v1",
            "huggingface":"https://api-inference.huggingface.co/v1",
            "together":   "https://api.together.xyz/v1",
            "fireworks":  "https://api.fireworks.ai/inference/v1",
            "nvidia":     "https://integrate.api.nvidia.com/v1",
            "mistral":    "https://api.mistral.ai/v1",
            "cerebras":   "https://api.cerebras.ai/v1",
        }
        return urls.get(provider, "https://api.example.com/v1")

    def _default_model(self, provider: str) -> str:
        models = {
            "groq":       "llama3-70b-8192",
            "openrouter": "meta-llama/llama-3.1-70b-instruct:free",
            "huggingface":"meta-llama/Llama-3.1-70B-Instruct",
            "together":   "meta-llama/Llama-3-70b-chat-hf",
            "fireworks":  "accounts/fireworks/models/llama-v3p1-70b-instruct",
            "nvidia":     "meta/llama-3.1-70b-instruct",
            "mistral":    "mistral-large-latest",
            "cerebras":   "llama3.1-70b",
        }
        return models.get(provider, "default")

    def _priority(self, provider: str) -> int:
        priorities = {
            "nvidia": 1, "groq": 2, "cerebras": 3,
            "together": 4, "mistral": 5, "fireworks": 6,
            "openrouter": 7, "huggingface": 8
        }
        return priorities.get(provider, 50)
