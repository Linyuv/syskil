# Syskil

系统级 **摄像头 / 麦克风 / 网络** 管控器。把一个应用丢进 Syskil 的管控名单，它的相机、麦克风、联网能力就会在**进程内部**被掐死——不靠弹窗、不靠通知栏开关，而是直接拦在应用调用系统接口的那一刻。

- 相机：黑屏 / 静默拒绝 / 抛权限异常 / 替换画面
- 麦克风：静音 / 静默拒绝 / 抛权限异常 / 替换音频
- 网络：全部断网 / 仅局域网 / 仅本机 / 仅断 DNS
- 一键预设：完全封锁、离线、局域网、彻底隔离……
- 每条规则都有「开机即拦」、WebView 阻断、只拦 DNS 等开关

Syskil 由两层组成：**Root 权限**负责写规则库，**LSPosed（Xposed）模块**负责在目标应用进程里执行拦截。

---

## 架构

```
┌──────────────────────────┐        su / root         ┌─────────────────────────────┐
│  Syskil APK（App）        │ ───────────────────────▶ │ /data/local/tmp/syskil/     │
│  · 应用列表 / 规则编辑     │       原子写入 0644      │   rules.bin   (规则库)       │
│  · Root 状态 / 激活引导    │                          │   scope.list  (作用域)       │
└──────────────────────────┘                          └──────────────┬──────────────┘
                                                                     │ 只读
                        ┌────────────────────────────────────────────┴───────────────┐
                        │  LSPosed 在每个被勾选的应用进程里加载 Syskil 模块：              │
                        │   Camera2 / Camera.open / AudioRecord / MediaRecorder       │
                        │   / Socket.connect / InetAddress / DatagramSocket / WebView  │
                        └────────────────────────────────────────────────────────────┘
```

- **规则库落在 `/data/local/tmp/syskil/rules.bin`**：模块跑在目标应用进程里、用的是目标应用的 uid，读不到 Syskil 的私有目录；`/data/local/tmp` 只有 root 能写，文件本身 `0644` 只读。App 通过 `su` 写入，写入方式是「先写 `rules.bin.new` 再 `mv`」，目标进程任何时刻读到的都是完整数据库。
- **数据库损坏时「宁可继续拦」**：模块解析失败会沿用上一次的规则或直接拒绝，不会因为数据库坏掉而放行。
- **规则库格式**（`RuleSet` / `AppRule`）是纯 Java、无 Android 依赖，有完整单元测试（`app/src/test`），改动要同步升 `FORMAT`。

## 目录

```
app/src/main/java/io/syskil/
├── core/                  # 纯 Java：规则模型、存储、策略、IP 判断（App 与模块共用）
│   ├── AppRule.java       # 单条规则 + 二进制编码
│   ├── RuleSet.java       # 规则库 + 原子落盘格式
│   ├── CamMode/MicMode/NetMode.java
│   ├── Policy.java        # 所有「放行/拦截」判定，纯函数
│   ├── IP.java            # 回环/私网/字面量判定
│   ├── RuleStore.java     # 共享路径 + 写入脚本
│   ├── Preset.java        # 内置预设
│   ├── RootManager.java   # 可选：按 uid 的 iptables 兜底
│   ├── Shell.java / SuShell.java
├── module/                # Xposed 模块（只编译，不随 App 运行）
│   ├── SyskilInit.java    # xposed_init 入口，挂 Application.onCreate
│   ├── SyskilHook.java    # 每个进程只装一次，各 Hook 组互不影响
│   ├── RuleReader.java    # 目标进程内读规则（带缓存/文件变更检测）
│   ├── CameraHooks.java   # camera2 + legacy API1
│   ├── FrameSuppressor.java  # 黑屏/替换帧
│   ├── MicrophoneHooks.java
│   ├── NetworkHooks.java
│   └── WebViewHooks.java
└── app/                   # Compose 界面
```

## 构建

需要 JDK 17、Android SDK（compileSdk 37 / API 37.0）。

**不要在本机直接跑 Gradle 做 Android 编译**：本项目开发时在一台 1GB 内存的机器上，本地编译直接把它 OOM 到失联。请用 GitHub Actions（仓库已带 `.github/workflows/build.yml`，push 到 main 或手动 Run workflow 即可），产物在 Actions → 该次运行 → Artifacts：

- `syskil-1.0.0-debug.apk`：可直接安装，同时是 Xposed 模块
- `syskil-1.0.0.zip`：Magisk / KernelSU / LSPosed 管理器可刷入

任务含义：

```bash
./gradlew verifyModuleApk    # assembleDebug → 注入 META-INF/xposed → zipalign → 重签 → 校验
./gradlew packageModule      # 生成 syskil-1.0.0.zip
./gradlew testDebugUnitTest  # 规则格式 + 策略单元测试（25 个）
```

> 为什么签名步骤看起来绕：AGP 会把 `assets/META-INF` 合并进签名清单并丢掉
> `java_init.list`，所以模块清单放在 `app/src/main/module-manifest/`，构建时在 APK
> 生成后再注入并重签（LSPosed 模板插件的做法）。`verifyModuleApk` 最后会用
> `apksigner verify` 确认产物是有效签名、且没有把 Xposed API 打进 APK。

发布签名（可选）：

```bash
./gradlew assembleRelease -Psyskil.keystore=/path/to/release.jks \
  -Psyskil.storePassword=... -Psyskil.keyAlias=... -Psyskil.keyPassword=...
```

> Xposed API 源码从 LSPosed v1.9.2 原样拷贝在 `third_party/lsposed-api-src/`，由 `:xposed-api` 模块编译、以 `compileOnly` 给 `:app` 使用；`xposed-api/fakesrc/` 只是编译期占位（LSPosed 内部包），不会进入 APK（`verifyModuleApk` 会检查）。

## 安装与激活

1. 解锁并获取 Root（Magisk / KernelSU / APatch），在 Root 管理器里给 Syskil 授权。
2. 刷入 **LSPosed**（Zygisk 版或 Riru 版），重启。
3. 刷入 `syskil-1.0.0.zip`，或在 LSPosed 管理器里安装 APK。
4. LSPosed 管理器 → 模块 → **Syskil** → 启用，作用域勾选目标应用（建议同时勾选「系统框架」）。
5. 在 Syskil 里选中应用、分配相机/麦克风/网络模式，保存。
6. 把目标应用从最近任务里划掉再打开；**规则改动后 LSPosed 作用域在重启后完全生效**。

验证：`adb logcat -s Syskil` 能看到每个进程加载了哪条规则、拦了什么。

## 模式说明

| 相机 | 效果 |
|---|---|
| 黑屏 | 相机能打开，但拿到的是全黑帧（Camera2 / CameraX / API1 预览都覆盖） |
| 静默拒绝 | 打开相机静默失败，应用走「无相机」分支 |
| 抛权限异常 | 抛 `SecurityException`，像权限被撤销 |
| 替换画面 | 用 `/data/local/tmp/syskil/camera_replacement.yuv` 代替真实画面（需 root 放置素材） |
| 永远拦截 | 无视其它设置，一律拒绝 |

| 麦克风 | 效果 |
|---|---|
| 静音 | 录音器能开，读到的全是 0 |
| 静默拒绝 | `AudioRecord` / `MediaRecorder` 创建失败 |
| 抛权限异常 | 创建时抛 `SecurityException` |
| 替换音频 | 用固定音频代替麦克风（需 root 放置 `mic_replacement.wav`） |

| 网络 | 效果 |
|---|---|
| 全部断网 | 所有出站 TCP/UDP 在 connect/send 前被拦，DNS 被拦 |
| 仅局域网 | 127.0.0.1、RFC1918、CGNAT、链路本地、`*.local` 放行 |
| 仅本机 | 只放行回环地址 |
| 仅断 DNS | 只拦域名解析，已知 IP 的连接照常 |

## 能力边界（请务必读完）

- **网络拦截是「进程内」的**：拦在 `java.net` 层。库自带的原生网络栈（内置 curl、lwIP、部分游戏引擎）不在这层里；需要时用 `RootManager` 的按 uid `iptables` 规则兜底（`iptables -m owner --uid-owner <uid> -j REJECT`），它覆盖目标应用的**全部**网络栈且重启后依然存在。
- **相机「黑屏」依赖帧路径**：覆盖 `ImageReader.acquireNextImage/acquireLatestImage` 与 `Camera.PreviewCallback`。走 `SurfaceTexture` 直接送 GPU 的预览路径不在 Java 层，目前无法逐帧改写；这种场景请用「静默拒绝」或「开机即拦」（直接不让相机打开）。
- **麦克风「静音」覆盖 `AudioRecord.read` 与 `MediaRecorder`**；直接走 `AudioFlinger` native 录音的路径不受影响，用「静默拒绝」。
- **只对自己负责的软件**：这个工具面向家长管控、隐私自保、测试兼容性。请只在你有权管理的设备和应用上使用。
- **系统性检测**：银行 / 支付类应用会检测 Root 与 Xposed，启用后这些应用可能拒绝运行。
- Syskil 自己的界面**不会**打开相机和麦克风，App 本身也没有申请 `CAMERA` / `RECORD_AUDIO` / `INTERNET` 权限。

## 许可证

本项目为原创代码，随附的 LSPosed API 头文件遵循其上游 Apache-2.0 许可。
