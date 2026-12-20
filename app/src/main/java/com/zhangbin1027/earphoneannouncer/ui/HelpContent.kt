package com.zhangbin1027.earphoneannouncer.ui

/** Static in-app manual content. No notification data, no network, no persisted state. */
data class HelpStep(val title: String, val detail: String)

data class HelpFaq(val question: String, val answer: String)

object HelpContent {
    val startSteps: List<HelpStep> = listOf(
        HelpStep(
            title = "开启权限",
            detail = "到「权限」页按引导逐项开启：通知使用权、通知显示、电池优化白名单、自启动与后台活动（自启动需手动确认）。",
        ),
        HelpStep(
            title = "勾选应用与模式",
            detail = "到「应用」页打开要播报的应用，点应用名选择模式：只播来源 / 来源+内容 / 仅提示音。已开启的应用会排在最上面。",
        ),
        HelpStep(
            title = "连上耳机试一试",
            detail = "连上蓝牙耳机或有线耳机后，让勾选的应用来一条通知，就能听到播报；没连耳机时完全静默。",
        ),
    )

    val rules: List<String> = listOf(
        "只在耳机里出声：连接蓝牙或有线耳机时才播报，未连接耳机完全静默，不占手机外放。",
        "总开关：首页总开关关闭后，所有应用都不播报。",
        "三档模式：只播来源（「张三发来微信消息」）；来源+内容（附最多 40 字消息内容）；仅提示音（本地短提示音，不读出任何内容）。",
        "冷却：同一发送人短时间内连续发消息只播一次，默认 30 秒，可在「设置」页调整 0–300 秒。",
        "免打扰：在「设置」页可设免打扰时段，时段内一律不播报；开始与结束时间相同表示全天静默。",
        "群聊：当前跟随所在应用的播报内容设置；「群聊只播群名」独立开关留待后续版本接入。",
        "忽略无来源通知：应用更新提示、系统汇总摘要等没有明确发送人的通知会被跳过。",
    )

    val privacy: List<String> = listOf(
        "纯本地，不联网：应用未申请任何网络权限，不会上传任何数据。",
        "通知内容只在内存中处理：不保存、不落盘、不记日志，播报完成后即丢弃。",
        "设置只存在本机：开关、模式、语速、免打扰时间都保存在本机 DataStore，不参与云同步。",
        "只播报你在「应用」页勾选的应用；未勾选的应用不会出声。",
    )

    val faqs: List<HelpFaq> = listOf(
        HelpFaq(
            question = "耳机没连或没连上",
            answer = "先看首页状态卡：显示「已连接蓝牙耳机 / 已连接有线耳机」才会播报；显示「未连接耳机」时完全静默是设计行为，连上后自动恢复。",
        ),
        HelpFaq(
            question = "权限没开",
            answer = "到「权限」页确认「通知使用权」「通知显示」为已开启（绿 ✓）；「电池优化白名单」和「自启动与后台活动」未开时，锁屏或长时间未用后可能被 MagicOS 冻结而漏播。",
        ),
        HelpFaq(
            question = "微信通知详情没开",
            answer = "如果只听到「微信消息」而没有发送人，或读不到内容：微信 → 我 → 设置 → 新消息通知 → 打开「通知显示消息详情」；再到系统通知设置里关闭「隐藏通知内容」，并确认「通知使用权」仍开启。",
        ),
        HelpFaq(
            question = "被免打扰或冷却拦了",
            answer = "首页状态 pill 显示「免打扰中」，或「设置」页免打扰时段覆盖了当前时间（起止时间相同 = 全天静默）时不会播报；同一发送人刚播过会在冷却期内跳过，可在「设置」页把冷却调小或设为 0。",
        ),
        HelpFaq(
            question = "总开关、应用开关或模式问题",
            answer = "确认首页「总开关」已打开、「应用」页该应用开关已开启；若模式是「仅提示音」，只会听到提示音而不是语音，这是正常现象。",
        ),
    )
}
