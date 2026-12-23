# WheelLab 01 — 单手应用波轮

**设计与迭代入口：** [长期桌面设计方向及历次设计约定](DESIGN.md) · [项目工作约定](AGENTS.md)。长期桌面方向仅预留设计意图，本期仍只打磨独立 APK 的波轮与搜索，最终构图等用户手绘。

普通 Android 应用；com.wheellab.app，已发布测试版 0.4.0（versionCode 4），Android 10+。没有 HOME / SECONDARY_HOME / 桌面角色、悬浮窗和 notification/accessibility 服务，无网络权限。以系统应用列表里的普通图标打开。它只是应用内模拟指纹触点后的操作，不实际介入指纹认证、Launcher 或 SystemUI。

0.4.0 包含 0.3.0 真机反馈后的交互改进（见 [回归记录](QA/feedback-0.3.0/README.md) 、[触点连续性](QA/contact-continuity/README.md) 与 [运动模型重构](QA/motion-redesign/README.md)）；已签名交付 0.4.0；[正式构建记录](QA/release-0.4.0/README.md)。

## 操作
- 默认触点参照用户截图：全屏 X=50%、Y=75.93%，自动扣除状态栏、导航栏及标题区。需要微调时，点顶部「调试」，用「拖动校准圆心」或 X/Y（操作区相对比例）；可设置模拟来源、手选 2–4 个固定应用并保存。退出调试即可看到圆心。
- 在指纹圆心周围 46dp 半径内长按约 260ms，波轮展开。圆心保持截屏校准值。指纹触点与环带旋转中心独立；环带中心位于屏外。左右微动或自然地转动拇指选项（无需围绕精确圆心）；左移后后续应用从右侧进入，图标沿实际圆弧旋转，顶部选中槽固定。向上明显直扫启动，向下直扫关闭；可反向设置。单纯放手永不启动。
- 放手后可在图标环带上重新按住，慢拨按实际轨道角度一比一拖动，快速拨动按手速平滑提高增益。指纹区域的水平拨动、绕圈和直接拖动环带均在快速松手后继续减速滑行，再吸附到最近选项；停手、短暂停顿以及重新按住仍能精确控制。可直接从当前选项开始直扫确认；双击圆心搜索名称、拼音、首字母。
- 模拟消息来源不是通知访问；需手选。与固定项重复时保留来源槽和原固定槽，余项去重。展开时冻结列表；下次展开更新缓存。
- 调试支持轨道半径/屏宽、顶点与触点距离、图标大小与间距、指尖等效半径、死区、步距、旋转速度/增益、惯性阻尼、吸附、直扫阈值、触觉、反转、轨迹，修改即时保存。重置仅重置几何和识别参数（圆心恢复截图锚点），不删除固定项。

## 代码结构
- WheelEngine：纯 Kotlin 的位置、角度展开、节点迟滞、确认与取消、惯性和吸附状态机。
- PressGate：纯 Kotlin 长按、双击及中断门控。
- WheelView：将 MotionEvent（包括历史样本）接入引擎、绘制及反馈；使用稳定 pointer ID，触摸取消和多指中断不启动应用；静止无定时重绘。
- MainActivity：后台缓存已安装可启动应用、排序、搜索、调参、以显式 component 启动目标；展开期间不查询 PackageManager。

## 构建
JDK 17、Android SDK 35、build-tools 35.0.0、Gradle 8.10.2。Kotlin 2.0.21、AGP 8.8.2。
  ./gradlew :app:testDebugUnitTest :app:assembleDebug
  apksigner verify --verbose --print-certs app/build/outputs/apk/debug/app-debug.apk
  aapt dump xmltree app/build/outputs/apk/debug/app-debug.apk AndroidManifest.xml
签名私钥独立保管、不在源码归档里。复现同签名升级需要原密钥，通过 WHEEL_SIGNING_KEY 指定原始私钥文件路径；未指定时使用本机普通 debug key。

## 视觉回归（可选）
在没有硬件虚拟化的云机上，用 Robolectric 的 NATIVE 图形模式运行真实 Activity 和 WheelView（API 35 运行时，测试应用列表为固定素材）。这不是概念稿，也不是 Redmi 真机截图。
```sh
./gradlew -PvisualQa=true -Pandroid.useAndroidX=true :app:testDebugUnitTest --tests com.wheellab.app.VisualQaTest
```
可通过 WHEEL_VISUAL_OUT 指定截图目录；WHEEL_ROBO_SDK 指向本地预缓存的 Robolectric SDK jar 目录（不设时自动从 Maven 中央仓库取）。可选依赖仅用于测试，不打入 APK。
