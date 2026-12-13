# JJ 象棋助手

原生 Android / Kotlin 工程，面向 Android 16（API 36），最低支持 Android 8.0（API 26），仅构建 arm64-v8a。

## 当前功能

- 可交互的 9×10 象棋棋盘，支持标准开局、放置/移除红黑棋子、选择走棋方并生成 Xiangqi FEN。
- 使用 Android 系统文档选择器导入单张截图，或使用 MediaProjection 每约 800 ms 捕获一帧并在本地识别棋盘。
- 内置棋盘几何定位、红黑棋子颜色检测和棋子字形模板启发式识别；识别结果可在棋盘界面手动校正。
- 集成 Pikafish ARM64 JNI 原生库和官方 NNUE、思考时间/深度、实时搜索进度及固定 `MultiPV=3`；线程按设备核心数自适应（最多 8），Hash 默认 64 MB。
- 经用户授权后显示一个可拖动、可收起的悬浮信息面板，展示当前 FEN 和引擎状态。
- 可通过无障碍手势执行引擎给出的单步着法。开关默认关闭，只有用户主动开启且完成无障碍授权后才会触控。
- 悬浮窗支持拖动、收起，以及放大/缩小宽度。

识别复杂背景、旋转、遮挡或不同 JJ 象棋皮肤时可能失败，应使用棋盘手动校正。官方 NNUE 网络在构建时下载并校验后内置于 APK，首次启动引擎时复制到应用私有目录；运行中的应用不需要网络权限，也不会上传截图或棋局。APK 会因此增加约 50 MB。

## Android Studio 编译

1. 安装 Android Studio 和 JDK 17。
2. 打开本仓库根目录，等待 Gradle 同步。
3. 通过 SDK Manager 安装 Android SDK Platform 36、Build-Tools 36.0.0 和 NDK 27.2.12479018。
4. 首次构建需能访问 Pikafish 官方 GitHub NNUE release，以下载并校验网络文件。
5. 选择 `app` 配置并运行，或使用下方命令生成 APK。

项目附带 Gradle Wrapper；Android Studio 会按 wrapper 配置使用 Gradle 8.13。

## 命令行构建

需安装 Gradle 8.13、JDK 17、Android SDK 36 和 NDK 27.2.12479018，并设置 `ANDROID_HOME`；首次构建需联网获取 NNUE：

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Debug APK 输出在 `app/build/outputs/apk/debug/app-debug.apk`。GitHub Actions 会在 push、Pull Request 或手动触发时运行单元测试并上传此 APK。

## 权限说明

- 悬浮窗：用户点击“显示分析悬浮窗”后，按系统设置页提示手动授权，仅用于显示本应用面板。
- 屏幕捕获：先由系统显示屏幕录制授权对话框，用户允许后才能开始截屏。
- 截图：从 Android 文档选择器选取单张图片，或使用 MediaProjection；截图不上传。
- 无障碍：必须由用户在系统设置中开启；应用内开关默认关闭，关闭后不执行任何手势。
