# Tattempo

[English](README-EN.md)

Tattempo 是面向 Android 和 iOS 的原生触觉库。用时间、强度和锐度编排脉冲与持续事件。当前提供本地源码接入，真机触感待验证。

## 本地接入

- Android 8.0（API 26）以上，JDK 17，Gradle 8.13，compileSdk 36。在宿主的 `settings.gradle` 中用 `includeBuild("相对路径/native/android")` 引入构建，在应用模块依赖 `io.github.sandroxy:tattempo:0.1.0-dev`。库清单声明 `android.permission.VIBRATE`。
- iOS 15 以上。在 Xcode 添加本地 Swift 包，链接 `Tattempo` 产品。

## 编排

`HapticPattern` 包含 1～32 个按开始时间排序、互不重叠的事件。时间单位为整数毫秒，范围 0～30000，包含开始前的留白。强度和锐度是 0～1 的有限数值。锐度从柔和到清脆，不代表频率。

- `pulse` 是一个瞬时触感，强度必须大于零。时间轴为它预留 20 ms，物理时长取决于设备。
- `continuous` 使用 2～16 个相对事件起点的控制点，首点为 0 ms，点间至少 20 ms。强度线性插值，末点决定时长，至少一点强度大于零。
- `Preset` 提供单击、双击、心跳、渐强、渐弱、起伏、加速和回声。可读取每个预设的 `pattern` 作为编排起点。

## 检查

仓库根目录执行 `gradle -p native/android :tattempo:testDebugUnitTest :tattempo:assembleDebug` 和 `swift test`。Swift 主机测试只覆盖与 iOS 硬件无关的逻辑。
