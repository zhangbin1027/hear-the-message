# 听见消息（Earphone Announcer）

安卓小工具：手机连接蓝牙耳机或有线耳机时，收到勾选 App 的通知自动语音播报来源（如微信是谁发的消息），不用掏手机看。

当前版本：**1.0.4**（`versionCode 5`）· 包名 `com.zhangbin1027.earphoneannouncer` · Kotlin + Compose · minSdk 29（Android 10+）

## 功能

- 仅耳机播报：蓝牙 / 有线耳机连接时才出声，未连耳机完全静默，不占手机外放
- 应用列表勾选：默认预选微信，每个应用独立开关与播报模式，系统应用默认隐藏可切换显示
- 三档播报模式：只播来源 / 来源+内容（最多 40 字）/ 仅提示音
- 中文 TTS 播报，语速可调；同一发送人冷却防刷屏；免打扰时段；群聊跟随应用内容模式
- 纯本地不联网：不申请任何网络权限，通知内容只在内存中处理，不保存、不上传、不记日志

## 安装到手机

Release 包由本地密钥签名，APK 文件名为 `earphone-announcer-1.0.4-release.apk`（构建产物在 `app/build/outputs/apk/release/app-release.apk`）。

### 方式 A：adb 一条命令

```bash
adb install -r earphone-announcer-1.0.4-release.apk
```

（手机需开启「开发者选项 → USB 调试」，首次连接在手机上允许调试授权。`-r` 表示覆盖安装，保留设置。）

### 方式 B：手机直接安装

1. 用数据线 / 文件传输 / 网盘把 APK 传到手机；
2. 在「文件管理」或「浏览器」里点开 APK；
3. 首次安装系统会提示「未知来源应用」：按提示进入设置，允许当前文件管理/浏览器安装未知应用（MagicOS 路径：设置 → 安全 → 更多安全设置 → 外部来源应用下载 / 安装未知应用）；
4. 返回继续安装并确认。自签名离线包可能提示风险，确认继续即可。

> 后续版本升级需使用同一把签名密钥，否则需先卸载旧版（会丢失本机设置）。

## 使用说明（简版）

### 1. 开启权限（首次必做）

打开 App 到「权限」页，按每项的「去开启」和展开步骤逐项完成（App 内有详细分步引导）：

| 项目 | 路径（荣耀 MagicOS 8/9，版本不同以 App 内提示与兜底入口为准） |
|---|---|
| 通知使用权 | 设置 → 应用 → 特殊访问权限 → 通知使用权 → 找到「听见消息」打开 |
| 通知显示 | 设置 → 通知和状态栏 → 应用通知 → 听见消息 → 允许通知 |
| 电池优化白名单 | 设置 → 应用 → 特殊访问权限 → 电池优化 → 所有应用 → 听见消息 → 不限制（部分版本在 设置 → 电池 → 应用耗电管理） |
| 自启动与后台活动 | 设置 → 应用 → 应用启动管理 → 听见消息 → 关闭「自动管理」→ 允许自启动 / 关联启动 / 后台活动（部分版本在 手机管家 → 应用启动管理） |

MagicOS 不提供自启动状态查询，最后一项需手动确认。

### 2. 勾选应用与模式

- 到「应用」页，打开要播报的应用开关（微信默认已预选，已开启的应用排在列表最上面）；
- 点应用名选择模式：**只播来源** / **来源+内容** / **仅提示音**；
- 可在「设置 → 播报内容」统一修改已开启应用的模式，或在「设置」页单独调整语速、冷却、免打扰时段。

### 3. 连上耳机

连接蓝牙耳机或有线耳机后，让已勾选的应用来一条通知即可听到播报。没连耳机时完全静默。

## 播报规则

- 只在耳机里出声；首页总开关关闭后所有应用静默；
- 同一发送人冷却：默认 30 秒内只播一次（可在设置页调 0–300 秒）；
- 免打扰时段内一律不播（起止时间相同 = 全天静默）；
- 忽略没有明确发送人的通知（应用更新提示、系统汇总摘要等）；
- 「群聊只播群名」独立开关留待后续版本接入，当前群聊跟随应用模式。

## 常见问题（不播报排查）

1. **耳机没连**：看首页状态卡是否显示「已连接蓝牙耳机 / 已连接有线耳机」；未连接时静默是设计行为。
2. **权限没开**：到「权限」页确认「通知使用权」「通知显示」是绿 ✓；电池优化与自启动未开时锁屏后可能被系统冻结而漏播。
3. **微信通知详情没开**：只听到「微信消息」不播发送人 → 微信 → 我 → 设置 → 新消息通知 → 打开「通知显示消息详情」；系统通知设置里关闭「隐藏通知内容」。
4. **免打扰 / 冷却拦截**：首页状态 pill 显示「免打扰中」或免打扰时段覆盖当前时间；同一发送人刚播过会在冷却期内跳过。
5. **总开关 / 应用开关 / 模式**：确认首页总开关、应用页该应用开关已开；模式为「仅提示音」时只有提示音，属正常。

App 内「设置 → 使用说明」有同样的完整图文说明。

## 隐私

- 未申请任何网络权限，不联网；
- 通知内容只在内存中处理：不保存、不落盘、不记日志；
- 所有设置仅保存在本机 DataStore，不参与云同步。

## 本地开发与打包

环境：JDK 17、Android SDK（platform 35、build-tools 34.0.0+）、Gradle wrapper 8.9。

```bash
# 调试构建 + 单元测试
./gradlew assembleDebug testDebugUnitTest
# 产物：app/build/outputs/apk/debug/app-debug.apk

# Release 签名构建（需先在仓库根目录放好本地 keystore.properties，见下）
./gradlew assembleRelease
# 产物：app/build/outputs/apk/release/app-release.apk
```

### 生成签名密钥（仅本地，绝不提交）

```bash
keytool -genkeypair -v -keystore ../keys/earphone-announcer-release.jks \
  -alias earphone-announcer -keyalg RSA -keysize 2048 -validity 10000 \
  -storetype PKCS12 -dname "CN=Earphone Announcer, OU=Personal, O=zhangbin1027, L=Local, ST=Local, C=CN"
```

在仓库根目录创建 `keystore.properties`（已在 `.gitignore` 排除），内容示例：

```properties
storeFile=../keys/earphone-announcer-release.jks
storePassword=<你的密钥库密码>
keyAlias=earphone-announcer
keyPassword=<你的密钥密码>
```

- `keystore.properties`、`*.jks`、`*.keystore`、`keys/` 均已加入 `.gitignore`，**密钥与密码不得提交到仓库、PR、Issue 或群聊**；
- 请把 `.jks` 文件与密码分别备份到密码管理器 / 离线介质（两处）。丢失密钥后无法对已安装的 1.0.x 进行覆盖升级。

### 打包后核对

```bash
aapt dump badging app/build/outputs/apk/release/app-release.apk | grep -E "package:|uses-permission:"
apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
```

权限清单应只有：`QUERY_ALL_PACKAGES`、`RECEIVE_BOOT_COMPLETED`、`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_SPECIAL_USE`、`POST_NOTIFICATIONS` 及 AndroidX 自动生成的 `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`，**不含 `INTERNET` 或任何网络权限**。

## 状态与文档

版本 1.0.4 在 1.0.3 基础上，应用更名为「听见消息」（包名 `com.zhangbin1027.earphoneannouncer` 不变，与原版签名一致可覆盖安装），并按定稿设计图更换图标：奶油底、黏土哑光风正面头戴耳机 + 中间对话气泡（气泡内四条语音竖线）；自适应图标前景/背景、Android 13 单色主题图标及各密度 PNG/圆形图标齐全。

版本 1.0.3 在 1.0.2 基础上，修复微信合并摘要通知发送人解析：当所有 extras 字段都未命中（标题为「微信」）时，从 `EXTRA_TEXT`/`EXTRA_BIG_TEXT` 正文格式「发送人[表情]发来N条消息」或「发送人: 内容」提取发送人，`EXTRA_TICKER_TEXT` 同格式兜底，摘要通知不再跳过；仍无法解析时降级播报「微信发来消息」。摘要通知的发送人格式本身不含正文，`来源+内容` 模式会继续从 `EXTRA_BIG_TEXT` 多行明细（逐行提取「发送人: 内容」后的内容）或 `EXTRA_TICKER_TEXT` 补齐实际消息内容（仅内存，最多播报 40 字；`只播来源` 仍不读正文）。诊断页升级为详细日志（仅本地、不存内容）：每条已勾选通知记录包名/类别/flags/摘要分组、extras 键名+类型+字符数、ticker 长度、解析各来源命中/未命中原因、命中来源字段、content 是否存在及长度、决策结果与原因、到达→播报延迟、TTS 状态与回调；环形保留最近 200 条并支持「一键复制全部日志」。后台冻结自检：保活服务定时唤醒自检（监听断开立即重绑、TTS 引擎失效重建），决策延迟超过 1000ms 直接播报不排队（免排队重试上限 60 秒 / 20 次，超限放弃并记录 `bypass_expired`，不会长期占用队首）；权限页新增「后台冻结自检」说明，引导确认自启动与后台活动已手动开启。方案与决策见 [docs/PLAN.md](docs/PLAN.md)、[docs/TASKS.md](docs/TASKS.md)、[docs/DECISIONS.md](docs/DECISIONS.md)。

## 目标设备

荣耀 Magic Pro Max（MagicOS），个人自用，不上架应用商店，本地打包安装。
