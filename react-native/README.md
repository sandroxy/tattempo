# Tattempo for React Native

Use the New Architecture with React Native 0.81, React 19.1, Android API 26+ or iOS 15.1+. The module uses Codegen and needs a native app build. The private package is prepared locally. Expo Go cannot load it.

## Prepare a local module

From this repository with JDK 17, Android SDK 36 and Gradle 8.13, choose an unused directory outside the checkout.

```sh
gradle -p native/android :tattempo:assembleDebug
python3 - "$MODULE" <<'PY'
import json, pathlib, shutil, sys
out = pathlib.Path(sys.argv[1])
shutil.copytree("react-native", out)
for source, target in json.loads((out / "inputs.json").read_text()).items():
    shutil.copytree(source, out / target, dirs_exist_ok=True)
shutil.copytree("Sources/Tattempo", out / "ios/Core")
(out / "android/libs").mkdir()
shutil.copyfile("native/android/tattempo/build/outputs/aar/tattempo-debug.aar",
                out / "android/libs/tattempo.aar")
PY
```

Link the resulting folder as `@sandrox/tattempo` in the app's dependencies. For Expo SDK 54, add `"@sandrox/tattempo"` to `expo.plugins` and run prebuild. The config plugin sets the Android minimum and includes the local AAR once at app level. For bare RN set minSdk ≥ 26, add the prepared `android/libs/tattempo.aar` to the **app** as a file dependency and run `pod install` on iOS. The pod compiles the Swift sources directly. Avoid linking a second copy of the native core.

## Use

```ts
import { openTattempo } from '@sandrox/tattempo'

const client = await openTattempo()
try {
  const pattern = await client.call('preset', { name: 'heartbeat' })
  if (client.capabilities.available) {
    const plan = await client.call('plan', { document: pattern.document })
    const playback = await client.call('play', { document: pattern.document })
    // Keep the session open for the lifetime of the screen.
    // Read status using playback.id. Surface failure and cancellationFailure.
    console.log(plan, playback)
  }
} catch (error) {
  await client.close()
  throw error
}
// On screen disposal, await client.close().
```

See the [shared command contract](../bridge/README.md) and [TypeScript declarations](../bridge/js/client.d.ts) for live controls, effects, receipts and errors. Run `node --test bridge/tests/client.test.mjs` with Node 24 from the repository root.
