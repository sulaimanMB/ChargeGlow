# ChargeGlow ⚡

A lightweight, always-on Android charging indicator built with Kotlin. ChargeGlow replaces boring stock charging screens with a crisp 3-second glassmorphic overlay animation, live time-to-full estimation, and instant voice feedback—engineered for zero lag and minimal battery footprint.

## Features
- **Zero-Lag Voice Alerts:** Pre-loaded audio clips via `SoundPool` trigger instantaneously when your charger connects or disconnects—no TTS wake-up delay.
- **120Hz Native Canvas Animation:** Smooth, hardware-accelerated dual-layer liquid waves, rising energy bubbles, expanding shockwave ring, and a breathing lightning bolt inside a dark obsidian glass card. No bloated images or heavy GIFs.
- **3-Second Auto-Dismiss Overlay:** Floats smoothly over any app and the lock screen, then removes itself completely from memory once finished.
- **Live Time-to-Full Estimator:** Reads charging current via `BatteryManager` and re-samples after 1.2s once fast-charge negotiation stabilizes to show an accurate estimate.
- **Always-On & Reboot-Safe:** Runs as a minimal `START_STICKY` foreground service with a `BootReceiver` so it restarts automatically after a phone reboot.
- **Cable-Flicker Debounce:** Ignores rapid loose-cable reconnects within 1 second so alerts never spam.

## Tech Stack
- **Language:** Kotlin (JVM 17)
- **Min SDK:** Android 8.0 (API 26)
- **Target SDK:** Android 14 (API 34)
- **UI & Graphics:** Native Android `Canvas` + `ValueAnimator`
- **Audio Engine:** `SoundPool` with bundled mono `.ogg` assets
- **CI/CD:** GitHub Actions (automated debug APK builds)

## Project Structure
```text
app/src/main/
├── java/com/subelix/chargeglow/
│   ├── BootReceiver.kt          # Auto-starts service after reboot
│   ├── ChargingOverlayView.kt   # Native Canvas liquid battery animation
│   ├── MainActivity.kt          # Permission flow, service toggle & test trigger
│   └── PowerMonitorService.kt   # Foreground service, SoundPool & overlay manager
└── res/raw/
    ├── charger_connected.ogg    # Plug-in voice alert
    └── charger_disconnected.ogg # Unplug voice alert
    
