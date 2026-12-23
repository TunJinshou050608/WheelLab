# WheelLab 01 验证记录

环境：Dot 独立 Linux 云电脑；OpenJDK Temurin 17、Gradle 8.10.2、AGP 8.8.2、Kotlin 2.0.21、Android SDK/Build-Tools 35。只从官方发布渠道下载免费工具，没有启动 Work/Codex 任务或使用付费 API。

实际执行 Gradle：
```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
```
本次使用同一版本的本地 Gradle 分发包（依赖已缓存，offline 模式），实际执行 :app:testDebugUnitTest :app:assembleDebug。最终视觉修正版同时运行 21 项纯 Kotlin 逻辑测试和 1 项原生图形/真实 View 交互测试，合计 22 项、0 失败、0 错误、0 跳过，BUILD SUCCESSFUL。去除可选视觉测试配置后，再执行普通 :app:testDebugUnitTest :app:assembleDebug，21 项全部重跑通过，最终 APK SHA-256 不变。

| 测试类 | 测试 | 结果 |
| --- | --- | --- |
| VisualQaTest | actualAppCanvasScreens | PASS |
| SearchKeysTest | chinesePinyinAndInitials | PASS |
| SearchKeysTest | mixedLatin | PASS |
| WheelEngineTest | circularMotionWrapsAndReversesWithoutLaunch | PASS |
| WheelEngineTest | smallJitterDoesNotSwitch | PASS |
| WheelEngineTest | defaultDownClosesWithoutLaunch | PASS |
| WheelEngineTest | firstItemUpwardsLaunchesOnce | PASS |
| WheelEngineTest | fullCircleVerticalTangentsDoNotConfirm | PASS |
| WheelEngineTest | microLeftAdvancesAndReverseReturns | PASS |
| WheelEngineTest | fasterRotationAdvancesFurther | PASS |
| WheelEngineTest | emptyListAndEndBoundsSafe | PASS |
| WheelEngineTest | deliberateUpFromSelectedRadialDepartureLocksSelection | PASS |
| WheelEngineTest | reverseDirectionDownLaunchesUpCloses | PASS |
| WheelEngineTest | deliberateUpFromOuterArc | PASS |
| WheelEngineTest | tapDoubleTapHoldAndInterruption | PASS |
| WheelEngineTest | arcRegrabSupportsInertiaAndSnap | PASS |
| WheelEngineTest | microTransitionsToCircularWithoutJump | PASS |
| WheelEngineTest | releaseAndCancelNeverLaunchAndKeepOpen | PASS |
| WheelEngineTest | angleWrapBothDirectionsNoJump | PASS |
| WheelEngineTest | multipleCircularTrajectoriesNoSpuriousLaunch | PASS |
| WheelOrderTest | removedSourceAndPinsAreOmittedSafely | PASS |
| WheelOrderTest | sourceDuplicatePreservesPinnedPositionAndDeduplicatesTail | PASS |

## 最终 APK
- 包名：com.wheellab.app，versionCode=1，versionName=0.1.0，minSdk 29，targetSdk 35。
- apksigner verify 成功；APK Signature Scheme v2；签名证书 SHA-256：d18c969bf67e3eca8bcf5d8ce1f2c1d0314df1b26d312befae2ad5af3f5d89f3。
- APK SHA-256：b380c6c3618edd5ffd7592aaa68693a751ab304826b7ed0b391c7f1cd60a35ab。
- 对最终 APK（不是仅源 Manifest）执行 aapt dump xmltree 和 aapt dump permissions：仅 1 个 Activity；0 alias、0 service；没有 HOME、SECONDARY_HOME、桌面角色、悬浮窗、通知读取、无障碍、QUERY_ALL_PACKAGES、网络权限或其他权限；仅 MAIN + LAUNCHER 应用入口。
- 私钥独立保留在 Dot 自有开发环境，没有打包或发送。源码归档不含本地配置、缓存、私钥。
- 编译和合成轨迹测试与真机触觉、120 Hz/更高刷新率、跨系统生物认证交互不是同一个验收层级。

## 视觉与交互回归
全 Android 35 模拟器：云主机没有 KVM，强制 TCG 软件仿真，两轮均未在等待窗口内让 ADB/包管理器可用，未据此伪称模拟器运行成功。
改用 Robolectric 4.14.1 的 NATIVE Android 图形代码，渲染真实 MainActivity、WheelView 和原生对话框。测试应用列表为固定的 9 个名称/系统示例图标；不是真机安装列表，也不是概念渲染。Gradle 视觉回归通过：实际 View 接受长按、放手保持、再次水平拨动、展开/滚动、校准、调试、双击搜索。六张实际画面已保存在 QA/visual。
首轮渲染自审发现低对比度图标太淡，后续项不够好辨认。修正版加深单色图标、提高相邻项不透明度、边缘连续淡出、加大到 48dp，并仅保留有内容的浅弧，默认微动步距 18dp。重新渲染并审查，层级与可辨认度改进，弧线与图标单层，固定高亮在拇指上方。测试用例和截图完整保留。
该结果不是用户对最终美工的接受，也不是实机高刷或触觉测试。

## 真机上手及验收
1. 正常点桌面 WheelLab 图标进入（不设为桌面）。右上调试 → 拖动校准圆心到指纹位置，点完成；手选模拟最新消息来源、固定项 2–4 个。
2. 在淡触点处按住，观察浅弧从背景出现；检查拇指不遮高亮、首次直接上扫、向左微动/转圈/反向转圈、从任意位置转直扫。
3. 松手后保持当前高亮，不启动；拨弧线观察惯性和吸附；多指打断和取消不启动。双击圆心查询中文/拼音/首字母并点击结果。
4. 在 annibale 的真实触屏上核对单手姿势、边缘进入速度、快速反向时的连贯性、高刷跟手、系统触觉档位及实际手机上的应用可用性。当前实验不证明跨指纹解锁连续触摸；本期仅应用内模拟。
