# Tattempo

[简体中文](README.md)

Tattempo is a native haptics library for Android and iOS. Compose pulses and continuous events using time, intensity and sharpness. Local source integration is available. Physical feedback awaits device testing.

## Local integration

- Android 8.0 (API 26) or later, JDK 17, Gradle 8.13, compile SDK 36. Use `includeBuild("relative/path/native/android")` in the host settings and depend on `io.github.sandroxy:tattempo:0.1.0-dev` in the app. The library manifest declares `android.permission.VIBRATE`.
- iOS 15 or later. Add the local Swift package in Xcode and link the `Tattempo` product.

## Composition

A `HapticPattern` contains 1–32 ordered, nonoverlapping events. Use integer milliseconds from 0 to 30000 including any initial delay. Intensity and sharpness are finite values from 0 to 1. Sharpness describes a soft to crisp quality, independent of physical frequency.

- A `pulse` needs positive intensity. It reserves 20 ms on the timeline. Its physical duration depends on the device.
- A `continuous` event takes 2–16 points relative to its start. Points begin at 0 ms and are separated by at least 20 ms. Intensity interpolates linearly. The last point sets the duration. At least one point must have positive intensity.
- `Preset` includes tap, double tap, heartbeat, rise, fall, swell, accelerate and echo. Read the preset’s `pattern` as a starting point for composition.

## Checks

Run `gradle -p native/android :tattempo:testDebugUnitTest :tattempo:assembleDebug` and `swift test` from the repository root. Swift host tests cover platform-independent logic only.
