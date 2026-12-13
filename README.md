# JJ 象棋助手

原生 Android / Kotlin 工程，面向 Android 16（API 36），最低支持 Android 8.0（API 26）。应用不申请网络权限，导入的棋盘图片仅在本机预览。

## 当前功能

- 可交互的 9×10 象棋棋盘，支持标准开局、放置/移除红黑棋子、选择走棋方并生成 Xiangqi FEN。
- 使用 Android 系统文档选择器导入本地截图；目前仅显示图片，棋盘线和棋子自动识别尚未实现，可在棋盘上手动录入。
- 经用户授权后显示一个可拖动、可收起的悬浮信息面板，展示当前 FEN 和引擎状态。
- 自动落子没有实现；应用不会执行模拟点击，也不声明或启用 AccessibilityService。
- 搜索引擎、NNUE 网络、MultiPV 三线分析、实时评分和分析线均未集成。界面不会伪造引擎输出。
- 悬浮窗目前不可缩放；MediaProjection 实时截屏也未实现。

此版本没有原生引擎库，因此不需要 NDK；APK 为纯 Kotlin 应用，可运行于 ARM64 Android 设备。Pikafish 的 Android ARM64 构建和 NNUE 模型集成仍未完成。

## Android Studio 编译

1. 安装 Android Studio 和 JDK 17。
2. 打开本仓库根目录，等待 Gradle 同步。
3. 通过 SDK Manager 安装 Android SDK Platform 36 和 Android SDK Build-Tools 36.0.0。
4. 选择 `app` 配置并运行，或使用下方命令生成 APK。

项目附带 Gradle Wrapper；Android Studio 会按 wrapper 配置使用 Gradle 8.13。

## 命令行构建

需安装 Gradle 8.13、JDK 17 和 Android SDK 36，并设置 `ANDROID_HOME`：

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Debug APK 输出在 `app/build/outputs/apk/debug/app-debug.apk`。GitHub Actions 会在 push、Pull Request 或手动触发时运行单元测试并上传此 APK。

## 权限说明

- 悬浮窗：用户点击“显示分析悬浮窗”后，按系统设置页提示手动授权，仅用于显示本应用面板。
- 截图：从 Android 文档选择器选取单张图片；不申请全部文件或网络访问权限。
- 自动操作：未实现，默认关闭且无触控/无障碍服务实现。
