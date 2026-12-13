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
- 棋盘编辑时有可关闭的原创合成落子/吃子音效；覆盖已有棋子时视为吃子。
- 本地棋谱库可保存和精确检索当前局面。用户主动点击查询后，可向配置的 HTTPS JSON API 查询；云端结果会缓存到本机，支持可选 Bearer Token。
- 可下载项目提供的经典开局示例库（5 局、逐着局面索引），并离线检索；也可替换为兼容协议的公开或自建整库下载地址。

识别复杂背景、旋转、遮挡或不同 JJ 象棋皮肤时可能失败，应使用棋盘手动校正。官方 NNUE 网络在构建时下载并校验后内置于 APK，首次启动引擎时复制到应用私有目录。截图不会上传。棋谱查询默认只使用本地库；只有用户填入云库 HTTPS 地址并主动点击查询时，才会发送当前 FEN。云端结果保存在应用私有 SQLite 数据库中。APK 会因内置 NNUE 增加约 50 MB。

### 云库 API 接入

应用默认提供本项目托管的经典开局示例库（5 局；来源与 MIT 许可见仓库 `NOTICE`），点击“下载并导入在线棋库”即可下载并离线使用。也可改填免登录公共 HTTPS API/棋库下载地址，或自建 HTTPS 服务；自建服务可使用可选 Bearer Token。用户点击“查询当前局面棋谱”时，应用请求 `GET <查询地址>?fen=<URL 编码的当前 FEN>`（已有查询参数时追加 `&fen=`）；点击“下载并导入在线棋库”时，应用直接 GET 整库下载地址。两者都返回相同 JSON 格式：

```json
{
  "games": [
    {
      "title": "棋谱标题",
      "fen": "匹配局面的 FEN（可省略）",
      "moves": "主要着法",
      "result": "胜负结果",
      "source": "来源"
    }
  ]
}
```

云查询仅由用户手动触发，只传当前 FEN，不传截图；整库下载不上传局面或截图。网络请求要求 HTTPS，查询响应上限为 1 MB / 50 条，整库下载上限为 10 MB / 5,000 条；下载的棋谱写入本机 SQLite 缓存，可离线按 FEN 查询。项目托管的示例库规模有限，不等于完整职业对局数据库；可填入兼容此 JSON 协议的公开或自建地址替换。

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
- 网络：仅在用户主动点击云查询/下载时访问配置的 HTTPS 棋库；查询只发送当前 FEN，整库下载不上传局面或截图。自建 API Token 保存在应用私有设置中。
