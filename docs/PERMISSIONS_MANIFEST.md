# Permissions Manifest & Privacy Rationale

Every permission in Ouroboros Apex serves the autonomous control mission.

* `RECORD_AUDIO` & `FOREGROUND_SERVICE_MICROPHONE`: Required for AudioBeamformer to run Vosk offline VAD continuously.
* `CAMERA` & `FOREGROUND_SERVICE_CAMERA`: VisionController uses Camera2 API for zoom/torch, and MediaProjection for screen reading context.
* `ACCESS_FINE_LOCATION` & `FOREGROUND_SERVICE_LOCATION`: NavigationMonitor tracks speed and ETA in the background to issue navigational decrees.
* `ACCESSIBILITY_SERVICE`: The core executor. Enables hands-free control, UI traversal, text injection, and DeX coordinate mapping.
* `SYSTEM_ALERT_WINDOW`: The Biometric Gate overlay. It must draw over MT5 or any other app to block execution until fingerprint is verified.
* `USE_BIOMETRIC` / `USE_FINGERPRINT`: Triggers the hardware biometric prompt.
* `READ_PHONE_STATE`: Allows the system to detect incoming calls and pause TTS output or screen tracking automatically.
