# Phase 3 · Mobile and Android automatic mode

**Status:** Planned. This phase adds consumer mobile apps and opt-in device signals. A chat upload remains available when a person declines automatic detection.

## Planned request flow

1. Flutter onboarding presents separate controls and reasons for call screening, notification access, app-usage access and spoken alerts.
2. Android Kotlin services observe permitted signals, including an unknown caller, a WhatsApp call and a banking app opening. Detection and local scoring must work while Flutter is closed.
3. Native services send permitted signals to core and present spoken or full-screen warnings. Flutter uses a MethodChannel for commands/configuration and an EventChannel to display live signals.
4. iOS provides upload mode and push. Android warnings must appear before or alongside the payment app. Live call audio, OTPs and banking overlays are outside this design.

## Where a developer will work

The intended home is a future `apps/mobile` Flutter project with Kotlin under its Android directory. Core will own device pairing and signal ingestion through contracts and Flyway migrations. Phase 2 alert delivery is a dependency for the family-alert demo. A developer will need the toolchain and signing/setup instructions for a sideloaded APK, a real test phone and synthetic conversations. Record the actual versions, platform configuration and any Compose changes when introduced.

## Changes and verification

No mobile files, APK, database migration, native permission configuration or passing mobile tests are recorded. The checkpoint requires a real phone: grant the chosen permissions, simulate an unknown WhatsApp call with synthetic messages, open a UPI app and observe the score, spoken warning and family alert. Record OS version, granted permissions, Flutter widget results and behavior with the UI closed. Use synthetic identifiers in evidence.

[Phase index](../PHASES.md)
