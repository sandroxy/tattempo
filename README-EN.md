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

## Playback

Keep one foreground player on the main thread. Pass a Context on Android and use the main actor on iOS. Check `capabilities()` on Android or `available` on iOS. The host owns user preferences and alternative feedback.

```java
HapticPlayer player = new HapticPlayer(context);
HapticPlayer.Playback tap = player.play(Preset.ECHO.pattern);
HapticPlayer.Playback live = player.startRhythm(
    new HapticPlayer.Rhythm(320, 0.7, 0.5), HapticPlayer.Priority.NORMAL);
// In later interaction callbacks
player.update(live, new HapticPlayer.Rhythm(160, 0.9, 0.7));
player.stop(live);
```
```swift
let player = HapticPlayer()
let tap = try player.play(Preset.echo.pattern)
let live = try player.startRhythm(.init(intervalMs: 320, intensity: 0.7, sharpness: 0.5))
// In later interaction callbacks
try player.update(live, rhythm: .init(intervalMs: 160, intensity: 0.9, sharpness: 0.7))
player.stop(live)
```

- Each player has one channel. Choose either pattern or rhythm playback. Equal or higher priority requests replace the active request. An important request rejects normal requests as busy. A stale handle cannot stop new work. Independent players do not coordinate access to the actuator.
- `play` takes a total of 1–100 passes with 0–10000 ms between passes. `startRhythm` submits immediately and continues at 60–3000 ms intervals until stopped, replaced or interrupted. Updates time the next pulse from the last submission without restarting. A busy main thread can delay playback. Missed beats never accumulate.
- Call `setActive(false)` when leaving the foreground and `setActive(true)` on return. Old work stays stopped. Call `close()` when disposing of the owner. iOS records engine interruptions and recreates the engine on a fresh request.
- Invalid arguments and rejected requests throw. Inspect the handle’s `status` and `failure` for native errors, including initial submission or cancellation failure. Timeline end means the software timer elapsed. `submissions` counts native calls that returned successfully. The last target and actual submission times are relative to the first submission. None of these measure physical feedback.

### Platform behavior

Android classifies foreground requests as touch feedback (sonification below API 33) so system settings apply consistently. Android uses a system envelope for a single continuous event starting at time zero with zero intensity at both ends when device limits allow. Pulse-only sequences use tick or click by sharpness if all primitives fit. Otherwise the player samples changing intensity segments at steps of at most 10 ms and drops sharpness. Devices without amplitude control preserve only on/off timing. Adjacent positive segments can merge. Read the handle’s `route()` to see which path was submitted. Android supplies no reliable physical completion receipt.

iOS uses a haptics-only Core Haptics engine. Inspect converted patterns independently with `coreHapticsPattern()`. Simulator can check composition and unsupported behavior. Verify perceptibility, comfort over time and the impact of system settings on real devices for both platforms.
