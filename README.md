# Ouroboros Apex System

An autonomous Android AI assistant with a dual-memory cognitive structure, self-evolving API scavenger, and a dominant Master-Disciple personality.

## Architecture
- **Ego Engine**: Dominant TTS personality.
- **Synapse & Engram Memory**: SQLite-based short-term vector buffer and long-term knowledge graph.
- **ApiHive**: 10-foundation API load balancer with dynamic hot-reloading from `vault.json`.
- **Accessibility & Virtual Mouse**: Full UI traversal and DeX coordinate-mapped click execution.
- **Python Scavenger**: Background worker hunting for API keys and validating them.

## Setup
1. Run `./gradlew assembleDebug` to build the APK.
2. Install on device.
3. Grant **Accessibility Service** and **Draw Over Other Apps** permissions.
4. Run Python scavenger: `python python_worker/main.py`
