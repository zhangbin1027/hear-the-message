package com.zhangbin1027.earphoneannouncer.ui

import org.junit.Assert.assertTrue
import org.junit.Test

class HelpContentTest {
    @Test
    fun startSteps_coverPermissionAppsAndEarphoneTrial() {
        assertTrue(HelpContent.startSteps.size == 3)
        val joined = HelpContent.startSteps.joinToString(" ") { "${it.title} ${it.detail}" }
        assertTrue(joined.contains("权限"))
        assertTrue(joined.contains("应用"))
        assertTrue(joined.contains("耳机"))
        HelpContent.startSteps.forEach {
            assertTrue(it.title.isNotBlank())
            assertTrue(it.detail.isNotBlank())
        }
    }

    @Test
    fun rules_documentEarphoneOnlyCooldownQuietHoursAndModes() {
        val joined = HelpContent.rules.joinToString("\n")
        assertTrue(joined.contains("耳机"))
        assertTrue(joined.contains("冷却"))
        assertTrue(joined.contains("免打扰"))
        assertTrue(joined.contains("总开关"))
        assertTrue(joined.contains("仅提示音"))
        assertTrue(joined.contains("群聊"))
        assertTrue(joined.contains("扬声器"))
        assertTrue(joined.contains("旁人可能听见"))
    }

    @Test
    fun privacy_statesLocalOnlyNoPersistence() {
        val joined = HelpContent.privacy.joinToString("\n")
        assertTrue(joined.contains("不联网"))
        assertTrue(joined.contains("不保存"))
        assertTrue(joined.contains("不落盘"))
        assertTrue(joined.contains("不记日志"))
    }

    @Test
    fun faqs_coverTheFourTopTroubleshootingCauses() {
        val joined = HelpContent.faqs.joinToString("\n") { "${it.question} ${it.answer}" }
        assertTrue(joined.contains("耳机"))
        assertTrue(joined.contains("权限"))
        assertTrue(joined.contains("通知详情"))
        assertTrue(joined.contains("免打扰"))
        assertTrue(joined.contains("冷却"))
        HelpContent.faqs.forEach {
            assertTrue(it.question.isNotBlank())
            assertTrue(it.answer.isNotBlank())
        }
    }
}
