# 听见消息（Earphone Announcer）

安卓小工具：手机连接蓝牙耳机或有线耳机时，收到勾选 App 的通知自动语音播报来源（如微信是谁发的消息），不用掏手机看。

当前版本：**1.3.4**（`versionCode 16`）· 包名 `com.zhangbin1027.earphoneannouncer` · Kotlin + Compose · minSdk 29（Android 10+）

## 功能

- 真实输出路由确认：首页状态卡显示当前实际输出（蓝牙设备名 / 有线耳机 / 扬声器（未连接耳机）/ 未知路由），播报前再次确认；耳机连着但输出被改到扬声器时默认拦下，不误外放
- 耳机型号识别：蓝牙耳机显示设备名（读不到或权限被拒时降级为「蓝牙耳机」），有线显示「有线耳机」，USB-C 读不到产品名时降级为类型；连断/换耳机状态实时刷新，不编造型号、不新增权限
- 音乐处理（播报页二选一，持久化，默认暂停音乐）：暂停音乐用 `AUDIOFOCUS_GAIN_TRANSIENT`（公开 API，让音乐暂停、释放即恢复）；降低音量用 `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`（ducking）。播完/出错/打断/超时/停止/路由失效/引擎释放全路径释放焦点恢复音乐；连续多条同一会话持有焦点、队列空再释放；焦点被拒照常播报并记诊断
- 仅耳机播报（默认）：蓝牙 / 有线耳机连接时才出声，未连耳机或路由为扬声器时完全静默，不占手机外放
- 无耳机播报开关（可选，默认关）：首页开启前弹出二次提示「走扬声器外放、旁人可能听见发送人」，确认后才开启；开启后无耳机走扬声器且只播发送人（来源+内容模式也降级），仍受总开关、免打扰、冷却与已勾选应用约束；有耳机优先耳机
- 应用列表勾选：默认预选微信，每个应用独立开关与播报模式，系统应用默认隐藏可切换显示
- 三档播报模式：只播来源 / 来源+内容（最多 40 字）/ 仅提示音
- 中文 TTS 播报，语速可调；冷却按「应用+会话（群名）+发送人」计，不同群同名发送人互不影响；免打扰时段；群聊跟随应用内容模式
- 冷启动缓冲：监听冷启动/重连窗口内到达的通知先入缓冲（上限 16 条、60 秒过期），设置加载与 TTS 就绪后按序处理，第一条不漏不重复；过期不补播并记诊断
- 去重：去重键=包名+通知 key+发送人/标题哈希+postTime 窗口，摘要/子通知/更新通知不重复播
- 纯本地不联网：不申请任何网络权限，通知内容只在内存中处理，不保存、不上传、不记日志

## 安装到手机

Release 包由本地密钥签名，APK 文件名为 `earphone-announcer-1.3.4-release.apk`（构建产物在 `app/build/outputs/apk/release/app-release.apk`）。

### 方式 A：adb 一条命令

```bash
adb install -r earphone-announcer-1.3.4-release.apk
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
| 自启动 / 后台活动（两项手动确认） | 设置 → 应用 → 应用启动管理 → 听见消息 → 关闭「自动管理」→ 允许自启动 / 关联启动 / 后台活动（部分版本在 手机管家 → 应用启动管理）；两项分别在权限页点「我已开启」手动确认 |

MagicOS 不提供自启动与后台活动状态查询，这两项绝不冒充自动检测：未确认显示「需手动确认」且不打勾；点「我已开启」后显示「用户已确认 · yyyy-MM-dd HH:mm」（到分钟），可「重新确认」或「撤销确认」，确认记录保存在本机 DataStore，重启 App 保留。

### 2. 勾选应用与模式

- 到「应用」页，打开要播报的应用开关（微信默认已预选，已开启的应用排在列表最上面）；
- 点应用名选择模式：**只播来源** / **来源+内容** / **仅提示音**；
- 可在「设置 → 播报内容」统一修改已开启应用的模式，或在「设置」页单独调整语速、冷却、免打扰时段。

### 3. 连上耳机（或按需开启外放）

连接蓝牙耳机或有线耳机后，首页状态卡显示「当前输出路由」，让已勾选的应用来一条通知即可听到播报。没连耳机时默认完全静默；若确实需要外放，可在首页开启「不连接耳机也能播报」并确认提示，此时只播发送人，旁人可能听见。

## 播报规则

- 播报前确认真实输出路由；路由为扬声器且「不连接耳机也能播报」关闭时拦下不播，诊断日志记录拦截原因；
- 默认只在耳机里出声；首页总开关关闭后所有应用静默，并停止前台保活服务（取消自检定时）、释放音频焦点、停 TTS 队列；重新打开总开关即恢复监听与保活，不清除用户设置（无需重启 App）；
- 冷却键=应用+会话（群名）+发送人：默认 30 秒内同一应用同一会话同一发送人只播一次（可在「播报」页调 0–300 秒），不同群同名发送人互不影响；
- 去重：同一通知重复投递、摘要/子通知、更新通知不会重复播报；
- 系统勿扰模式开启时不播报（耳机与扬声器路径均拦下，诊断记 `SKIPPED_SYSTEM_DND`）；免打扰时段内一律不播（起止时间相同 = 全天静默）；
- 忽略没有明确发送人的通知（应用更新提示、系统汇总摘要等）；
- 「群聊只播群名」独立开关留待后续版本接入，当前群聊跟随应用模式。

## 常见问题（不播报排查）

1. **耳机没连或输出路由不对**：看首页状态卡「当前输出路由」；显示「扬声器（未连接耳机）」或「未知路由」且未开启外放开关时静默是设计行为。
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

环境：JDK 17、Android SDK（platform 35、build-tools 35.0.0+）、Gradle wrapper 8.11.1（AGP 8.9.3 / Kotlin 2.1.21 / Compose BOM 2025.07.00）。

```bash
# 调试构建 + 单元测试
./gradlew assembleDebug testDebugUnitTest
# 产物：app/build/outputs/apk/debug/app-debug.apk

# Release 签名构建（需先在仓库根目录放好本地 keystore.properties，见下）
./gradlew assembleRelease
# 产物：app/build/outputs/apk/release/app-release.apk
```

### 一键门禁（本地脚本 + CI）

提交前请跑一遍本地门禁（任一项失败都会以非零退出码结束）：

```powershell
# Windows PowerShell（在任意目录执行均可）
powershell -ExecutionPolicy Bypass -File scripts/verify.ps1

# 或命令行包装
scripts\verify.bat

# 环境变量未配置时可显式指定
scripts\verify.bat -JavaHome "C:\path\to\jdk-17" -AndroidHome "C:\path\to\Android\Sdk"
```

脚本按顺序执行 6 步（输出 ASCII，Windows PowerShell 5.1 直接可读）：

| 步骤 | 检查内容 | 失败条件 |
| --- | --- | --- |
| 1 | 密钥扫描：`git ls-files` 中不得出现 `keystore.properties`、`*.jks`、`*.keystore`、`*.p12`、`*.pem` | 发现被跟踪的签名材料 |
| 2-4 | Gradle 门禁：`testDebugUnitTest` + `lintDebug` + `assembleDebug`（`--continue`，一次跑完） | 任一任务失败（lint 已设 `abortOnError = true`，lint error 直接失败） |
| 5 | 权限基线：用 `aapt dump badging` 读取 debug APK 权限，与 `scripts/permissions-baseline.txt`（6 项）逐项比对 | 多一项（EXTRA）或少一项（MISSING）都失败；APK 含 `INTERNET` 直接失败 |
| 6 | Manifest 守卫：解析 `app/src/**/AndroidManifest.xml` 的 `uses-permission` | 任一清单声明 `android.permission.INTERNET` |

- 权限基线文件 `scripts/permissions-baseline.txt` 每行一个权限名；**任何权限变更必须同时修改基线文件并在 PR 中说明理由**，否则门禁失败。
- 环境：JDK 17（`JAVA_HOME` 或 `-JavaHome`）、Android SDK 含 build-tools 的 `aapt.exe`（`ANDROID_HOME` / `ANDROID_SDK_ROOT` / `local.properties` 的 `sdk.dir` 或 `-AndroidHome`）。
- 只想跳过 lint 调试脚本时可用 `-SkipLint`，正式提交前请完整运行。
- 门禁不会读取、生成或上传任何 release 签名材料；`keystore.properties` 与 `*.jks` 始终只在本机、已被 `.gitignore` 排除。

**GitHub Actions（`.github/workflows/build.yml`）**：`push`（任意分支 / tag）与 `pull_request` 自动运行 `testDebugUnitTest lintDebug assembleDebug` 与 Manifest 无 `INTERNET` 守卫，并上传 debug APK 构建产物（runner 临时 debug keystore）。`push`（分支 / tag）还会运行 `assembleRelease` 并上传**未签名** release APK（CI 无 `keystore.properties`，AGP 产出 `app-release-unsigned.apk`；工作流校验其未签名且无签名材料）。`push` 到 `main` 或推送 tag 时另有 `signed-release` job：仅从仓库 GitHub Secrets 读取签名材料，在 runner 临时目录解码 keystore 完成签名构建、`apksigner verify` 校验后上传已签名 release APK artifact，并在结束时清理临时签名文件；该 job 仅在 `main` 分支或 tag 的 `push` 时运行，其他分支 push 与 `pull_request`（含 fork PR）不运行、无法接触签名 Secrets。仓库、PR、日志与构建产物中均不含签名密钥/密码。

### 生成签名密钥（仅本地，绝不提交）

```bash
keytool -genkeypair -v -keystore ../keys/earphone-announcer-release.jks \
  -alias earphone-announcer -keyalg RSA -keysize 2048 -validity 10000 \
  -storetype PKCS12 -dname "CN=Earphone Announcer, OU=Personal, O=EarphoneAnnouncer, L=Local, ST=Local, C=CN"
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

版本 1.3.4（`versionCode 16`）把「音乐时降低音量」开关升级为「音乐处理」二选一（播报页，持久化，默认暂停音乐）：① 暂停音乐——播报前请求 `AUDIOFOCUS_GAIN_TRANSIENT`（公开 API，API 8+；临时独占焦点让音乐应用暂停，释放后恢复），播完/失败/焦点被抢/超时/停止/路由失效/引擎释放全路径 `abandonAudioFocusRequest` 恢复音乐；② 降低音量——保持原 `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` ducking；连续多条播报同一会话只请求一次焦点、队列空才释放，不反复暂停/恢复；焦点被拒照常播报并记 `AUDIO_FOCUS_DENIED`（detail 含 mode/gain/mayDuck），获取/释放诊断均记模式与触发原因（仅元数据）；释放时按实际获取焦点的模式放弃对应请求，切换模式不泄漏旧请求；旧 `duck_music_while_speaking` 键停用，新键 `music_handling_mode` 缺省为 PAUSE。真值表新增 30 行音频焦点用例（两模式×焦点授予/拒绝×7 条释放路径共 28 行 + 连续队列/模式切换 2 行）。未新增权限、正文不落盘、扬声器只播发送人、开关关不外放。

版本 1.3.3（`versionCode 15`）为依赖与构建工具升级（不改功能口径、不新增权限、compileSdk/targetSdk 保持 35）：Gradle wrapper 8.9→8.11.1、AGP 8.7.3→8.9.3、Kotlin 2.0.21→2.1.21、Compose BOM 2024.12.01→2025.07.00（Compose UI 1.7.6→1.8.3、Material3 1.3.1→1.3.2）、androidx.core:core-ktx 1.15.0→1.16.0、androidx.activity:activity-compose 1.10.0→1.10.1、kotlinx-coroutines 1.9.0→1.10.2、androidx.datastore:datastore-preferences 1.1.1→1.2.0；JUnit 4.13.2 不变；未升 AGP 9.x / Kotlin 2.2+ / Compose 1.9+ / core-ktx 1.17+ / activity 1.11+ / datastore 1.3+（未升原因见依赖说明）。每步均通过 `scripts/verify` 门禁（单测 282/282、lint 0 error、assembleDebug、权限 6 项基线、无 INTERNET）。

版本 1.3.2（`versionCode 14`）为自检重绑与 TTS 生命周期加固（不改播报口径，不新增权限）：① 自检重绑——新增 `SelfCheckRebindPolicy`：保活服务 10 秒加密心跳（监听断开即密集自检）时按「权限已授且未连接」发起 `requestRebind(force=true, source=self_check)`，同一请求间隔内不重复；上一次请求过一个完整重试间隔仍未连上则如实记 `REBIND_FAILED source=self_check still_disconnected afterMs=…` 并再次请求，只有系统真正重新绑定才记 `LISTENER_CONNECTED`（不假装恢复）；`ListenerBinding.requestRebind` 诊断 detail 增加调用来源（self_check / listener_retry / listener_disconnect / master_on）。② TTS 生命周期——新增纯状态机 `TtsLifecyclePolicy`（`TtsLifecycleState` + `reduce` 事件：InitRequested/Succeeded/Failed/RetryScheduled/RetryFired/SpeakStarted/UtteranceEnded/WatchdogTimeout/Stopped/EngineReleased/Closed），引擎的 closed/初始化/重试/当前播报字段统一由它维护：`TextToSpeech` 构造抛异常不再崩运行时而是按初始化失败重试；初始化回调时引擎对象为空改为走失败重试（不再静默卡死）；引擎切换/释放（`releaseTts`）会清掉当前播报、撤掉看门狗、释放音频焦点并刷新 TTS 状态；播报超时看门狗先 `stop()` 卡住的播报再释放焦点、清 active 并继续队列；`close()` 幂等且关闭后忽略一切迟到事件/回调；`selfCheck` 重建判定改由状态机给出。补单测 21 项（自检重绑 7 项、TTS 生命周期状态机 14 项，含 300 组随机事件序列不变量检查）；原真值表 47 行等 261 项保持全绿。

版本 1.3.1（`versionCode 13`）为决策链真值表、状态单一来源与解析健壮性加固（不改功能口径，不新增权限）：① 决策链真值表单测 `DecisionChainTruthTableTest`——47 行完整决策链（总开关、无耳机开关×路由、系统勿扰/免打扰时段、应用模式、黑白名单、群聊规则、冷却、无效/摘要/降级）逐行断言播/提示音/不播与诊断码，另含去重 3 行、合并窗口 4 行与 9 行安全不变量（开关关扬声器必拦、扬声器只播发送人、未知路由不猜、名单不被外放绕过）；真值表暴露并修正一处交互缺陷：群聊「只播发送人」不再把「仅提示音」模式变成语音（SOUND_ONLY 始终只响提示音）。② 状态单一来源：新增 `AnnouncementSettingsState`（进程内唯一设置快照，原子替换），运行时主开关/无耳机开关、协调器的 8 个设置副本字段、TTS 的开关提供者统一读它；应用勾选/模式由运行时单一持有经 provider 供协调器读取；监听连接状态收敛到诊断快照（删除服务内 `connected` 副本）。行为不变。③ 解析健壮性：字段 4096 字上限、发送人/群名清洗（控制字符/零宽字符/换行归一 + 64 字上限）、正文 2000 字上限、详情行 20 行上限、摘要正则前置标记词守卫与 `runCatching` 兜底；新增 16 项健壮性单测（空/空白、异常冒号格式、超长、特殊字符/孤立代理、病态括号串、400 例随机模糊输入）。

版本 1.3.0（`versionCode 12`）新增三个功能（入口按设计：应用页 →「发送人黑白名单」「群聊规则」二级页；播报页 →「合并播报」开关）：① 发送人黑白名单——可添加/删除发送人名字，黑名单（名单内不播）/白名单（只播名单内）二选一，默认关；按通知显示名匹配（群聊按发送人，解析不到按群名），名字只存本机 DataStore，诊断日志只记命中类型不记名字；② 群聊规则——群消息播报开关（关闭后群消息一律不播）、仅@我时播（只能识别通知文本里的「@我」/「有人@我」，读不到微信昵称，@昵称可能漏判；读不到正文时按正常群消息播报并如实说明，不假装过滤）、群聊只播发送人（群消息强制只报发送人，不读内容）；群聊依据通知会话标题/群名解析，解析不到按普通消息处理；③ 合并播报——默认关；开启后从第一条起 5 秒窗口内最多 5 条合并一句（如「微信3条新消息来自张三、李四」），窗口内 1 条约 1.2 秒后按原样正常播报，合并句只报来源与发送人、不播正文（扬声器同样）；纯本地、不新增权限、通知正文不落盘、现有设置不丢。

版本 1.2.0（`versionCode 11`）为六屏界面改版（只做界面结构与视觉，未新增黑白名单/群聊规则/合并播报）：单色雾白玻璃 + 珍珠白底 + 深青点缀 `#0E6B62`；底部导航改为 首页 / 应用 / 播报 / 我的（权限不占导航，改为「我的」与首页提示条进入的二级页）；六屏为 01 首页（耳机状态大圆、已连接/就绪、播报总开关、无耳机播报开关+外放提示、试听一句黑按钮）、02 应用（应用开关+播报方式，更细控制入口仅文字说明占位不可点）、03 播报（播报内容范围、语速、同一发送人冷却、免打扰时段、音乐时降低音量开关=ducking）、04 我的（权限状态卡、端到端自检、使用说明、诊断日志、关于）、05 权限状态（二级页，手动确认口径不变）、06 诊断日志（二级页，设备信息+脱敏日志、脱敏复制/清空）；底部导航内容区底部内边距增至 184dp 防遮挡；「音乐时降低音量」新增真实持久化开关（默认开，关闭后播报不请求音频焦点、不压低音乐）；现有全部设置与功能保留不丢，首页不显示任何无真实元数据的「最近一次」，不存/不显示通知正文，未新增权限。

版本 1.1.1（`versionCode 10`）在 1.1.0 基础上只加一项诊断设备信息：诊断页与可复制的诊断日志新增「设备信息」——品牌、型号、Android 版本、SDK、构建号（`Build.BRAND/MODEL/VERSION.RELEASE/SDK_INT/DISPLAY` 等公开字段）；MagicOS 版本读 `ro.build.version.magic`（如 `MagicOS_11.0.0`，备用 `ro.build.magicos.version`），读不到仍标「未知」，不编造；不新增权限，不读 IMEI/序列号等敏感标识，诊断仍只记元数据。

版本 1.1.0（`versionCode 9`）在 1.0.7 基础上新增：① 权限手动确认——「自启动」「后台活动」拆为两项不可自动检测项，提供「我已开启」，确认后显示「用户已确认 · yyyy-MM-dd HH:mm」，可重新确认/撤销，DataStore 持久化，未确认显示「需手动确认」且不打自动勾；前 3 项仍自动检测；② 自检降频——健康状态（监听连接且 TTS 就绪）心跳降至 60 秒，异常（监听断开或 TTS 未就绪）与刚恢复后 120 秒恢复期保持 10 秒加密心跳，监听断开仍立即重绑不掩盖，gap 判定阈值随间隔调整（`interval * 3/2 + 5s`），诊断页显示当前自检间隔且间隔变化记 `SELF_CHECK_SCHEDULED`；③ 总开关关闭释放保活——停前台服务（取消自检定时）、释放音频焦点、停 TTS 队列，再开恢复保活与监听重绑且不清用户设置。未新增任何权限。

版本 1.0.7（`versionCode 8`）在 1.0.6 基础上新增两项：① 冷启动/重连缓冲——监听服务在设置首帧与 TTS 就绪前到达的通知先入 FIFO 缓冲（上限 16 条、60 秒过期，过期不补播并记 `STARTUP_BUFFER_EXPIRED`，满时丢弃最旧并记 `STARTUP_BUFFER_DROPPED`），就绪后按序处理且原子清空不重复；② 去重与冷却键细化——去重键=包名+通知 key+发送人/标题哈希+postTime 窗口，摘要/子通知/更新通知不重复；冷却键=应用+会话（群名）+发送人，不同群同名发送人互不影响。未新增任何权限，通知正文不落盘、诊断只记元数据。

版本 1.0.6（`versionCode 7`）在 1.0.5 基础上，新增两项：① 播报 ducking——TTS 播报前用与播放一致的共享 `AudioAttributes`（`USAGE_MEDIA + CONTENT_TYPE_SPEECH`）请求 `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` 压低音乐；连续播报同一会话持有焦点、队列空才释放，播完/出错/被打断/超时/拦截均释放恢复，焦点被拒仍照常播报，诊断只记结果与原因元数据；② 耳机型号识别——蓝牙读取 `AudioDeviceInfo.getProductName()` 显示设备名，有线显示「有线耳机」，USB-C 读不到产品名降级显示类型，拒绝蓝牙权限或 API<31 时降级为类型且不影响路由与播报，不编造型号、不新增任何权限（无 `BLUETOOTH_CONNECT`/`INTERNET`）。同步修复 1.0.5 真机发现的系统勿扰拦截（`currentInterruptionFilter` 为 NONE/PRIORITY/ALARMS 时跳过播报并记 `SKIPPED_SYSTEM_DND`）。

版本 1.0.5（`versionCode 6`）在 1.0.4 基础上，新增真实输出路由确认与可选「不连接耳机也能播报」开关：基于 `AudioManager.getDevices(GET_DEVICES_OUTPUTS)` 判定实际输出（蓝牙 / 有线耳机 / 扬声器 / 未知），首页状态卡显示真实路由，播报前再次确认；开关默认关闭并持久化，开启需二次确认扬声器外放与旁人可听见的风险，开启后无耳机仅播发送人（来源+内容降级），仍受总开关、免打扰、冷却、应用勾选约束；未新增任何权限，通知正文仍不落盘、诊断日志只记元数据。

版本 1.0.4 在 1.0.3 基础上，应用更名为「听见消息」（包名 `com.zhangbin1027.earphoneannouncer` 不变，与原版签名一致可覆盖安装），并按新设计更换图标：奶油底、黏土哑光风正面头戴耳机 + 中间对话气泡（气泡内四条语音竖线）；自适应图标前景/背景、Android 13 单色主题图标及各密度 PNG/圆形图标齐全。

版本 1.0.3 在 1.0.2 基础上，修复微信合并摘要通知发送人解析：当所有 extras 字段都未命中（标题为「微信」）时，从 `EXTRA_TEXT`/`EXTRA_BIG_TEXT` 正文格式「发送人[表情]发来N条消息」或「发送人: 内容」提取发送人，`EXTRA_TICKER_TEXT` 同格式兜底，摘要通知不再跳过；仍无法解析时降级播报「微信发来消息」。摘要通知的发送人格式本身不含正文，`来源+内容` 模式会继续从 `EXTRA_BIG_TEXT` 多行明细（逐行提取「发送人: 内容」后的内容）或 `EXTRA_TICKER_TEXT` 补齐实际消息内容（仅内存，最多播报 40 字；`只播来源` 仍不读正文）。诊断页升级为详细日志（仅本地、不存内容）：每条已勾选通知记录包名/类别/flags/摘要分组、extras 键名+类型+字符数、ticker 长度、解析各来源命中/未命中原因、命中来源字段、content 是否存在及长度、决策结果与原因、到达→播报延迟、TTS 状态与回调；环形保留最近 200 条并支持「一键复制全部日志」。后台冻结自检：保活服务定时唤醒自检（监听断开立即重绑、TTS 引擎失效重建），决策延迟超过 1000ms 直接播报不排队（免排队重试上限 60 秒 / 20 次，超限放弃并记录 `bypass_expired`，不会长期占用队首）；权限页新增「后台冻结自检」说明，引导确认自启动与后台活动已手动开启。

## 目标设备

目标环境为荣耀 MagicOS 手机（Android 10+），可自行构建并本地安装。
