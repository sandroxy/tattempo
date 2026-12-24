# Tattempo

[English](README-EN.md)

Tattempo 是面向 Android 和 iOS 的原生触觉库。用时间、强度和锐度编排脉冲与持续事件。当前提供本地源码接入，真机触感待验证。

## 本地接入

- Android 8.0（API 26）以上，JDK 17，Gradle 8.13，compileSdk 36。在宿主的 `settings.gradle` 中用 `includeBuild("相对路径/native/android")` 引入构建，在应用模块依赖 `io.github.sandroxy:tattempo:0.1.0-dev`。库清单声明 `android.permission.VIBRATE`。
- iOS 15 以上。在 Xcode 添加本地 Swift 包，链接 `Tattempo` 产品。

## React Native

[新架构源码模块](react-native/README.md)面向 React Native 0.81，使用异步 TurboModule 调用相同的原生播放器。Android 最低 API 26，iOS 最低 15.1。当前从本地准备，未发布 npm 包。

## uni-app

[本地源码模块](uni/README.md)支持经典 uni-app 原生插件、经典 uni-app UTS 和 uni-app x Vapor 字节码模式。三种方式共用异步接口和原生播放器。iOS 模拟器与真机需要分别生成框架。

## 编排

`HapticPattern` 包含 1～32 个按开始时间排序、互不重叠的事件。时间单位为整数毫秒，范围 0～30000，包含开始前的留白。强度和锐度是 0～1 的有限数值。锐度从柔和到清脆，不代表频率。

- `pulse` 强度必须大于零。`widthMs` 默认为 20 ms，决定时间轴占位和 Android 波形的通电时间。原生瞬时事件的物理时长由设备决定。需要可控的持续时间时请用 `continuous`。
- `continuous` 使用 2～16 个相对事件起点的控制点，首点为 0 ms，点间至少 1 ms。每个点的强度和锐度线性插值，未指定锐度的点采用事件默认值。末点决定时长，至少一点强度大于零。毫秒精度描述输入，输出精度取决于系统和硬件。
- `pulseTrain` 以固定起振间隔生成一组脉冲，宽度必须小于间隔，保留拍间留白。整个序列只提交一次。
- `scaled` 接受正数倍速和强度倍率。各绝对时刻除以倍速，四舍五入到毫秒。若时刻重合导致零时长或控制点重复，则抛错。强度乘以倍率，上限为 1。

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

在同一设备上使用播放器的 `plan` 检查输出方式和已知的表达损失（`losses`），不会启动马达。设备不支持时抛错。两个计划生成的指令相同，可以据此改用时间特征不同的候选。指令不同也不能证明人能区分。

## 预设

从 `Preset.BOUNCE.pattern`（Java）或 `Preset.bounce.pattern`（Swift）读取编排。RN 和 uni-app 通过 `client.call('preset', { name: 'bounce' })` 获取效果文档。下表列出请求的时间轴，实际触感随设备而异。

| 效果 | Swift / JS 名称 | 时长（ms） | 结构 |
| --- | --- | ---: | --- |
| 单击 | `tap` | 20 | 一次短脉冲 |
| 双击 | `doubleTap` | 165 | 两次起振相隔 145 ms |
| 心跳 | `heartbeat` | 940 | 两组一强一弱的脉冲 |
| 渐强 | `rise` | 500 | 在 460 ms 达峰 |
| 渐弱 | `fall` | 500 | 在 40 ms 达峰后衰减 |
| 起伏 | `swell` | 700 | 在中点达峰 |
| 加速 | `accelerate` | 880 | 五次脉冲逐渐变密、变强 |
| 回声 | `echo` | 535 | 一段持续振动后跟两次渐弱的脉冲 |
| 弹跳 | `bounce` | 860 | 六次碰撞逐渐变密、变轻 |
| 蓄力释放 | `charge` | 560 | 渐强后留白 110 ms，再短击一次 |
| 减速 | `decelerate` | 880 | 五次等强脉冲的间隔逐渐拉长 |
| 短短长 | `accent` | 540 | 两次短击后持续振动 260 ms |
| 颤动 | `flutter` | 300 | 七次脉冲，起振间隔 48 ms，脉宽 12 ms |
| 持续 | `sustain` | 500 | 首尾各过渡 20 ms，中段强度恒定 |

[预设样本](Tests/TattempoTests/Fixtures/presets.json)中每个名称对应一份可单独导入的文档。只支持开关的波形输出会把持续、渐强、渐弱转换成相同指令。需要可辨别的节奏时，优先选择停顿或长短组合不同的效果。

## 效果文档

`PatternJSON.encode(pattern)` 返回字符串，`PatternJSON.decode(text)` 校验并重建编排。Swift 调用时使用 `try`。文档只记录效果，播放器状态、设备和优先级由宿主控制。两端共用这份[完整示例](Tests/TattempoTests/Fixtures/pattern.json)。

UTF-8 文档最多 128 KiB。根对象包含数字 `version`（当前为 1）和 `events` 数组。键名必须唯一，不添加未知字段。每个事件必须有 `startMs` 和 `sharpness`，脉冲另有 `widthMs` 和 `intensity`，持续事件另有 `points`。每个点为 `[相对毫秒, 强度]` 或 `[相对毫秒, 强度, 锐度]`。不要依赖 JSON 键的顺序或数字的书写形式。

## 检查

仓库根目录执行 `gradle -p native/android :tattempo:testDebugUnitTest :tattempo:assembleDebug` 和 `swift test`。Swift 主机测试只覆盖与 iOS 硬件无关的逻辑。 Android 文档测试使用系统 JSON 接口，连接一台模拟器后执行 `gradle -p native/android :tattempo:connectedDebugAndroidTest`。

## 播放

在主线程持有一个前台播放器。Android 初始化时传入 Context，iOS 使用主执行器。通过 Android 的 `capabilities()` 或 iOS 的 `available` 查询支持情况。宿主决定是否启用触觉，并在不可用时保留其他反馈。

```java
HapticPlayer player = new HapticPlayer(context);
HapticPlayer.Playback tap = player.play(Preset.ECHO.pattern);
HapticPlayer.Playback live = player.startRhythm(
    new HapticPlayer.Rhythm(320, 0.7, 0.5), HapticPlayer.Priority.NORMAL);
// 后续交互回调
player.update(live, new HapticPlayer.Rhythm(160, 0.9, 0.7));
player.stop(live);
```

```swift
let player = HapticPlayer()
let tap = try player.play(Preset.echo.pattern)
let live = try player.startRhythm(.init(intervalMs: 320, intensity: 0.7, sharpness: 0.5))
// 后续交互回调
try player.update(live, rhythm: .init(intervalMs: 160, intensity: 0.9, sharpness: 0.7))
player.stop(live)
```

- 同一播放器有一个通道。单次效果和实时节奏是两种可选用法。后来的同级或更高优先级请求取代旧请求，普通请求遇到重要请求会报忙。旧句柄不能停止新播放。多个独立实例不协调系统马达的占用。
- `play` 总次数为 1～100，轮间留白为 0～10000 ms。`startRhythm` 立即发出首个脉冲，起振间隔 20～3000 ms，持续到停止、抢占或中断。更新相对于上次提交调整下一拍，不重新播放首拍。主线程繁忙时可能推迟，恢复后不集中补发。
- 实时节奏的默认脉宽是间隔的一半（向下取整），上限 20 ms。自定义宽度必须小于间隔。小延迟会在下一拍校正，若校正会让拍间距小于半拍或挤掉留白，则从实际提交时间重新计时。固定密集序列优先用 `pulseTrain`，实时调度依赖主线程。
- `startLoop` 无限重复任意编排，间隔是轮间留白，范围 0～10000 ms。每轮含留白至少 20 ms。`updateLoop` 替换下一轮编排并重新计算当前轮结束后的留白，保留最短周期。实时节奏用 `update`。只有正在播放的对应句柄可更新。
- `pause` 暂停并保留优先级。`resume` 从软件时间轴续播，跳过已起振的脉冲，从当前强度和锐度恢复未结束的曲线，保留剩余留白。续播可能产生额外一次系统提交，不会增加播放轮数。已停止、被取代或离开前台的句柄无法恢复。
- `maxLatenessMs` 以首次提交为零点，记录目标和实际软件提交之间最大的延迟，包含恢复时的提交，不含首次启动成本。
- 离开前台时调用 `setActive(false)`，恢复时调用 `setActive(true)`。旧播放不会重启。持有者销毁时调用 `close()`。系统中断时 iOS 记录原因，在新请求时重建引擎。引擎因空闲自动休眠时，暂停的播放仍可继续，唤醒可能增加延迟。
- 非法参数和请求拒绝会抛错。播放过程中检查句柄的 `status` 和 `failure`，包括首次提交失败和取消失败。系统调用异常保留原始错误。时间轴结束只表示软件计时完成。`submissions` 记录成功返回的系统调用次数，最后一次目标和实际提交时间以首次提交为零点，均不代表物理振动。

### 平台表现

Android 将前台反馈声明为触摸用途（API 33 以下使用辅助提示音用途），遵循系统对该用途的设置。Android 对首尾强度为零且满足设备限制的持续事件序列优先使用系统包络。可拆分过长的线性段，也会计入留白和设备控制点上限。纯脉冲序列在所有原语支持且时长合适时按锐度选择 tick 或 click。其他情况按曲线分段采样振幅（最长 10 ms 的变化步长），忽略锐度。没有振幅控制时只保留开关节奏，相邻非零段可能连成一次振动。通过句柄的 `route()` 识别实际提交方式。Android 未提供可依赖的物理完成回执。

iOS 使用仅触觉的 Core Haptics 引擎。通过 `coreHapticsPattern()` 可单独检查转换结果。模拟器可验证编排和能力拒绝，实际振动需支持该能力的真机。两端均需在目标设备上验证效果辨识度、持续舒适度及系统设置影响。
