# Local Uni modules

Prepare one `Sandrox-Tattempo` source module per app. Use matching versions of HBuilderX and the platform SDKs. The offline consumers use 5.26, Vue 3 and arm64 Android. Choose exactly one integration.

| Mode | Runtime | Install under | iOS simulator |
| --- | --- | --- | --- |
| `legacy` | Classic uni-app native plugin | `nativeplugins` | x86_64 |
| `uts` | Classic uni-app UTS | `uni_modules` | x86_64 |
| `x` | uni-app x Vapor bytecode | `uni_modules` | arm64 |

## Build inputs

From the repository root, use JDK 17, Android SDK 36 with `ANDROID_HOME`, Gradle 8.13, Python 3 and Xcode. The local builder creates both platforms together. Set `OUT` to an unused module directory ending in `Sandrox-Tattempo`. For legacy only, set `CLASSIC` to an SDK root containing `android/SDK/libs/uniapp-v8-release.aar`, `ios/SDK/inc` and `ios/SDK/Libs`.

```sh
gradle -p native/android :tattempo:assembleDebug
CORE=native/android/tattempo/build/outputs/aar/tattempo-debug.aar
python3 -B uni/prepare.py --mode legacy --classic "$CLASSIC" --aar "$CORE" --ios-sdk iphoneos --output "$OUT"
```

For the UTS variants choose `--mode uts` or `--mode x` and omit `--classic`. For a simulator select `--ios-sdk iphonesimulator`. The generated dynamic framework targets only the selected SDK and architecture. Rebuild for arm64 iPhone before device use. Keep the two AARs, Apple framework, binding files and JS client together. Enable the local native plugin in the classic manifest when using legacy. For UTS import the module from the project root with the exact case shown below. Use an app build that includes the plugin and embeds the signed framework. A script-only reload cannot add native code.

## Use

```js
// UTS and Vapor
import { openTattempo } from '@/uni_modules/Sandrox-Tattempo/js_sdk/index.js'
// Legacy uses '@/nativeplugins/Sandrox-Tattempo/js_sdk/index.js'

const client = await openTattempo()
const effect = await client.call('preset', { name: 'doubleTap' })
if (client.capabilities.available) {
  const playback = await client.call('play', { document: effect.document })
  console.log(playback)
}
// Keep the client while the page is visible. On unload, await client.close().
```

The app-facing API uses the [shared asynchronous client](../bridge/README.md) and [request types](../bridge/js/client.d.ts). The UTS plugin compiles to Kotlin and Swift. Vapor runs the app logic through its script engine. Native code schedules every pulse. A UTS app shares a single session across pages. Opening a new client replaces the old owner. Stop ongoing playback on hide and release on unload. Discard a late open result by closing that client if the page has already gone away. Review failures in both rejected calls and final playback receipts.

This is a local source module. Native SDK archives, signing credentials and generated modules stay outside the repository.
