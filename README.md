# 耳机通知播报（Earphone Announcer）

安卓小工具：手机连接蓝牙耳机或有线耳机时，收到勾选 App 的通知自动语音播报来源（如微信是谁发的消息），不用掏手机看。

## 功能

- 应用列表勾选：查看手机已安装软件，勾选哪些 App 开启播报（默认预选微信），每 App 独立开关与播报模式，系统 App 默认过滤
- 监听勾选 App 通知，微信提取发送人（及可选的消息内容），其他 App 播报来源
- 仅在耳机连接时播报（蓝牙 / 有线均可），没戴耳机不打扰
- 隐私可调：只播发送人 / 播发送人+内容；群聊单独策略；白名单/黑名单；免打扰时段；播报冷却防刷屏
- 中文 TTS 播报，语速可调

## 状态

规划阶段。方案见 [docs/PLAN.md](docs/PLAN.md)，任务拆解见 [docs/TASKS.md](docs/TASKS.md)，决策记录见 [docs/DECISIONS.md](docs/DECISIONS.md)。

## 协作

本仓库由多 Agent 团队协作开发，规矩见 [AGENTS.md](AGENTS.md)。GitHub 是唯一资料库和任务板。

## 目标设备

荣耀 Magic Pro Max（MagicOS），个人自用，不上架应用商店，本地打包安装。
