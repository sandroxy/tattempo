# Tattempo

[简体中文](README.md)

Tattempo is a native haptics library for Android and iOS. Compose pulses and continuous events using time, intensity and sharpness. Local source integration is available. Physical feedback awaits device testing.

## Local integration

- Android 8.0 (API 26) or later, JDK 17, Gradle 8.13, compile SDK 36. Use `includeBuild("relative/path/native/android")` in the host settings and depend on `io.github.sandroxy:tattempo:0.1.0-dev` in the app. The library manifest declares `android.permission.VIBRATE`.
- iOS 15 or later. Add the local Swift package in Xcode and link the `Tattempo` product.

## React Native

The [New Architecture module](react-native/README.md) uses an asynchronous TurboModule to access the same native players on React Native 0.81. Requires Android API 26+ or iOS 15.1+. Prepare it from local source. No npm package has been published.

## uni-app

The [local source module](uni/README.md) supports classic uni-app native plugins, classic UTS and uni-app x Vapor bytecode. All three use the same asynchronous client and native players. Build separate iOS frameworks for simulator and device.

## Composition

A `HapticPattern` contains 1–32 ordered, nonoverlapping events. Use integer milliseconds from 0 to 30000 including any initial delay. Intensity and sharpness are finite values from 0 to 1. Sharpness describes a soft to crisp quality, independent of physical frequency.

- A `pulse` needs positive intensity. Its `widthMs` defaults to 20 ms and sets the reserved time and waveform on-time. Native impulse length depends on the device. Use `continuous` to request a specific physical duration.
- A `continuous` event takes 2–16 points relative to its start. Times start at 0 and increase in steps of at least 1 ms. Intensity and sharpness interpolate linearly. An omitted sharpness uses the event default at that point. The last point defines duration. At least one intensity must be positive. The device determines output resolution.
- `pulseTrain` submits a finite burst with a fixed onset interval. The width must be shorter than the interval to preserve rests.
- `scaled` takes positive speed and gain factors. Absolute time anchors are divided by speed and rounded to the nearest millisecond, with ties rounded up. Zero widths and collapsed control points throw. Gain multiplies intensity and saturates at 1.

```java
HapticPattern train = HapticPattern.pulseTrain(8, 40, 12, 0.8, 0.5);
HapticPattern softer = train.scaled(1.0, 0.6);
HapticPlan plan = player.plan(train);
boolean identical = plan.sameCommandsAs(player.plan(softer));
```

```swift
let train = try HapticPattern.pulseTrain(count: 8, intervalMs: 40, widthMs: 12, intensity: 0.8, sharpness: 0.5)
let softer = try train.scaled(gain: 0.6)
let plan = try player.plan(train)
let identical = try plan.sameCommands(as: player.plan(softer))
```

Use the player's `plan` to inspect the route and known `losses` before playback. It never starts the actuator and throws on unsupported hardware. When two plans generate the same commands on the same device, consider alternatives with different timing. Different commands cannot establish human distinguishability.

## Presets

Start with `Preset.BOUNCE.pattern` in Java or `Preset.bounce.pattern` in Swift. In RN and uni-app, use `client.call('preset', { name: 'bounce' })` to get the effect document. The table describes the requested timeline. The physical sensation depends on the device.

| Effect | Swift / JS name | Duration (ms) | Structure |
| --- | --- | ---: | --- |
| Tap | `tap` | 20 | One short pulse |
| Double tap | `doubleTap` | 165 | Two pulses starting 145 ms apart |
| Heartbeat | `heartbeat` | 940 | Two pairs of strong and soft pulses |
| Rise | `rise` | 500 | Peaks at 460 ms |
| Fall | `fall` | 500 | Peaks at 40 ms and fades |
| Swell | `swell` | 700 | Peaks halfway through |
| Accelerate | `accelerate` | 880 | Five increasingly frequent and stronger pulses |
| Echo | `echo` | 535 | A sustained event followed by two fading pulses |
| Bounce | `bounce` | 860 | Six increasingly frequent and softer impacts |
| Charge | `charge` | 560 | A buildup, a 110 ms rest and a final tap |
| Decelerate | `decelerate` | 880 | Five equally strong pulses spaced progressively farther apart |
| Accent | `accent` | 540 | Two short taps followed by a 260 ms hold |
| Flutter | `flutter` | 300 | Seven 12 ms pulses starting 48 ms apart |
| Sustain | `sustain` | 500 | A plateau with a 20 ms ramp at each end |

Each value in the [preset catalog](Tests/TattempoTests/Fixtures/presets.json) is a standalone effect document. On/off waveforms turn sustain, rise and fall into identical commands. Choose effects with distinct rests or durations when timing needs to carry information.

## Effect documents

`PatternJSON.encode(pattern)` returns a string. `PatternJSON.decode(text)` validates and rebuilds the timeline. Use `try` in Swift. Documents contain only the effect. Playback state, device selection and priority belong to the host. Both platforms use the same [example](Tests/TattempoTests/Fixtures/pattern.json).

Use at most 128 KiB of UTF-8, unique keys and no extra fields. The root contains numeric `version` (currently 1) and an `events` array. Each event has `startMs` and `sharpness`. Pulses add `widthMs` and `intensity`. Continuous events add `points`, each an array of `[relativeMs, intensity]` or `[relativeMs, intensity, sharpness]`. Key order and numeric formatting can vary.

## Checks

Run `gradle -p native/android :tattempo:testDebugUnitTest :tattempo:assembleDebug` and `swift test` from the repository root. Swift host tests cover platform-independent logic only. To exercise the Android system JSON APIs with a single emulator connected, run `gradle -p native/android :tattempo:connectedDebugAndroidTest`.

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
- `play` takes a total of 1–100 passes with 0–10000 ms between passes. `startRhythm` submits immediately and continues at 20–3000 ms intervals until stopped, replaced or interrupted. Updates time the next pulse from the last submission without restarting. A busy main thread can delay playback. Missed beats never accumulate.
- The default live pulse width is half the interval rounded down, capped at 20 ms. A custom width must be shorter than the interval. Small delays are corrected on the next beat. If correction would leave less than half an interval or eliminate the rest, timing restarts from the actual submission. Prefer a single `pulseTrain` for fixed dense bursts. Live timing depends on the main thread.
- `startLoop` repeats a pattern indefinitely with a gap of 0–10000 ms. Each cycle including its gap must last at least 20 ms. `updateLoop` replaces the next pattern and retimes the rest after the current one, preserving the minimum cycle. Use `update` for live beats. Updates require the corresponding running handle.
- `pause` holds ownership and priority. `resume` uses software elapsed time, skips past impulses, interpolates unfinished curves and preserves pending silence. Resuming can add a submission without adding a cycle. Stopped, replaced or deactivated handles cannot restart playback.
- `maxLatenessMs` tracks the greatest delay from target to actual submission, including resumption, excluding the initial startup.
- Call `setActive(false)` when leaving the foreground and `setActive(true)` on return. Old work stays stopped. Call `close()` when disposing of the owner. iOS records engine interruptions and recreates the engine on a fresh request. Paused playback survives automatic engine idle shutdown. Waking the engine may add latency.
- Invalid arguments and rejected requests throw. Inspect the handle’s `status` and `failure` for native errors, including initial submission or cancellation failure. Timeline end means the software timer elapsed. `submissions` counts native calls that returned successfully. The last target and actual submission times are relative to the first submission. None of these measure physical feedback.

### Platform behavior

Android classifies foreground requests as touch feedback (sonification below API 33) so system settings apply consistently. Android prefers a system envelope for sequences of continuous events starting and ending at zero intensity when device limits allow. It subdivides long ramps and counts rests against the control point limit. Pulse-only sequences use tick or click by sharpness if all primitives fit. Otherwise the player samples changing intensity segments at steps of at most 10 ms and drops sharpness. Devices without amplitude control preserve only on/off timing. Adjacent positive segments can merge. Read the handle’s `route()` to see which path was submitted. Android supplies no reliable physical completion receipt.

iOS uses a haptics-only Core Haptics engine. Inspect converted patterns independently with `coreHapticsPattern()`. Simulator can check composition and unsupported behavior. Verify perceptibility, comfort over time and the impact of system settings on real devices for both platforms.
