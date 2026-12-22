package com.xinji.mood.domain

object Texts {
    const val FIRST_RUN = "数据只保存在这台手机上，应用不联网；卸载或清除应用数据会清空全部记录，换机或卸载前请先在「我的 → 数据」导出整库。"
    const val CRISIS_HEAD = "看到你现在很难受。你不需要一个人扛，以下号码随时可以打。"
    const val CRISIS_TIP = "如果现在有伤害自己的念头，请先联系专业人员或身边信任的人，这些号码随时可以打。"
    const val HOTLINE = "12356"
    const val CRISIS_EMERGENCY = "紧急情况请拨 120 或 110。"
    const val HOTLINE_FALLBACK = "请拨打 120 或 110，或前往最近医院急诊。"
    const val SCALE_DISCLAIMER = "自评量表不能用于诊断，结果供你与医生参考。"
    const val SUMMARY_FOOTER = "由用户自述记录生成，非医疗诊断文件。"
    const val MED_ADVICE = "任何用药调整请先咨询处方医生。"
    const val INSUFFICIENT = "记录不足，结论仅供参考。"
    const val EXPORT_HINT = "该文件包含你的全部记录且未加密，请自行妥善保管，不要发给不需要的人。"
    const val APP_VERSION = "0.1.0"
}

val EMOTIONS = listOf("平静", "愉悦", "低落", "焦虑", "烦躁", "愤怒", "恐惧", "空虚", "疲惫", "紧张", "内疚", "麻木")
val NEGATIVE_EMOTIONS = EMOTIONS.filter { it != "平静" && it != "愉悦" }
val CONTEXT_TAGS = listOf("工作或学业", "人际", "家庭", "亲密关系", "健康", "睡眠", "经济", "无明确原因")
val BODY_SENSATIONS = listOf("心慌", "胸闷", "头痛", "胃部不适", "肌肉紧绷", "乏力", "出汗", "呼吸不畅")
val DOSE_UNITS = listOf("mg", "g", "μg", "片", "粒", "ml", "IU")
val PANIC_SYMPTOMS = listOf("心悸", "胸闷", "气短", "出汗", "发抖", "头晕", "手脚发麻", "恶心", "濒死感", "失控感")
val PANIC_SITUATIONS = listOf("独处", "通勤", "公共场所", "社交", "睡眠中", "其他")
val MISSED_REASONS = listOf(
    "forgot" to "忘记", "out" to "外出", "side_effect" to "副作用不适", "dependence" to "担心依赖",
    "better" to "自觉好转", "empty" to "缺药", "other" to "其他",
)

object ScaleBank {
    const val PHQ9 = "PHQ9"
    const val GAD7 = "GAD7"
    const val INSTRUCTION = "在过去两周内，以下问题困扰你的频率"
    val OPTIONS = listOf("完全不会" to 0, "好几天" to 1, "一半以上的天数" to 2, "几乎每天" to 3)

    val PHQ9_ITEMS = listOf(
        "做事时提不起劲或没有兴趣",
        "感到心情低落、沮丧或绝望",
        "入睡困难、睡不安稳或睡眠过多",
        "感觉疲倦或没有活力",
        "食欲不振或吃太多",
        "觉得自己很糟，或觉得自己很失败，或让自己或家人失望",
        "对事物专注有困难，例如阅读报纸或看电视时",
        "动作或说话速度缓慢到别人已经察觉；或正好相反——烦躁或坐立不安、动来动去的情况更胜于平常",
        "有不如死掉或用某种方式伤害自己的念头",
    )
    val GAD7_ITEMS = listOf(
        "感觉紧张、焦虑或急切",
        "不能够停止或控制担忧",
        "对各种各样的事情担忧过多",
        "很难放松下来",
        "由于不安而无法静坐",
        "变得容易烦恼或急躁",
        "感到似乎将有可怕的事情发生而害怕",
    )

    fun items(scale: String): List<String> = if (scale == PHQ9) PHQ9_ITEMS else GAD7_ITEMS
    fun label(scale: String): String = if (scale == PHQ9) "PHQ-9 抑郁自评" else "GAD-7 焦虑自评"
    fun maxScore(scale: String): Int = if (scale == PHQ9) 27 else 21

    fun severity(scale: String, total: Int): String = if (scale == PHQ9) when {
        total <= 4 -> "未见明显抑郁困扰"
        total <= 9 -> "轻度抑郁困扰"
        total <= 14 -> "中度抑郁困扰，达到建议就医的参考标准"
        total <= 19 -> "中重度抑郁困扰，建议尽快就医评估"
        else -> "重度抑郁困扰，建议尽快就医评估"
    } else when {
        total <= 4 -> "未见明显焦虑困扰"
        total <= 9 -> "轻度焦虑困扰"
        total <= 14 -> "中度焦虑困扰，达到建议就医的参考标准"
        else -> "重度焦虑困扰，建议尽快就医评估"
    }

    fun change(scale: String, prev: Int, curr: Int): String {
        val diff = curr - prev
        val threshold = if (scale == PHQ9) 5 else 4
        return when {
            kotlin.math.abs(diff) < threshold -> "无明显变化"
            diff < 0 -> "有意义的改善（-${-diff} 分）"
            else -> "有意义的加重（+$diff 分）"
        }
    }

    fun redLine(scale: String, total: Int): Boolean =
        if (scale == PHQ9) total >= 20 else total >= 15
}

/** 语音引导的一段：朗读 text 后静默 seconds 秒，再进入下一段。 */
data class VoiceCue(val text: String, val seconds: Int)

data class SelfHelpContent(
    val id: String,
    val title: String,
    val minutes: Int,
    val intro: String,
    val steps: List<String>,
    /** 可挑选的具体行动清单（例如转移注意力清单），不需要全部做完。 */
    val choices: List<String> = emptyList(),
    /** 非空时该练习提供闭眼跟听的语音引导。 */
    val voiceCues: List<VoiceCue> = emptyList(),
    val version: Int = 1,
)

val SELF_HELP: List<SelfHelpContent> = listOf(
    SelfHelpContent(
        "belly", "腹式呼吸", 3, "放慢呼吸，让身体先从紧绷里退一步。",
        listOf(
            "找一个可以坐稳或躺下的位置，一只手放在腹部。",
            "用鼻子慢慢吸气约 4 秒，感受腹部鼓起。",
            "用嘴缓缓呼气约 6 秒，感受腹部回落。",
            "重复 2–3 分钟，走神时轻轻把注意力带回呼吸。",
        ),
    ),
    SelfHelpContent(
        "box", "箱式呼吸", 3, "四段等长的呼吸节奏，适合焦虑时稳住身体。",
        listOf(
            "吸气 4 秒。",
            "屏息 4 秒。",
            "呼气 4 秒。",
            "屏息 4 秒，然后重复这一轮 6–8 次；如头晕就恢复自然呼吸。",
        ),
    ),
    SelfHelpContent(
        "b478", "4-7-8 呼吸", 3, "呼气拉长的节奏，常在惊恐发作后帮助身体降温。",
        listOf(
            "用鼻子吸气 4 秒。",
            "轻轻屏息 7 秒。",
            "用嘴缓缓呼气 8 秒。",
            "重复 4 轮；感到不适时退回自然呼吸。",
        ),
    ),
    SelfHelpContent(
        "pmr", "渐进式肌肉放松", 5, "逐一收紧再放松肌肉，帮助身体从警觉中松开。",
        listOf(
            "舒服地坐着或躺着，先做两次自然呼吸。",
            "握紧双拳 5 秒，然后松开 10 秒，感受差别。",
            "依次收紧并放松：肩膀 → 面部 → 腹部 → 双腿 → 双脚。",
            "结束时活动一下手指和脚趾，慢慢回到当下。",
        ),
    ),
    SelfHelpContent(
        "grounding", "5-4-3-2-1 着陆技术", 3, "用五感把注意力带回当下，适合脑子里停不下来时。",
        listOf(
            "说出你看到的 5 样东西。",
            "感受你正在接触的 4 样东西（脚踩的地面、衣服的触感等）。",
            "听到的 3 种声音。",
            "闻到的 2 种气味（或空气本身）。",
            "尝到的 1 种味道，或慢慢喝一口水。",
        ),
    ),
    SelfHelpContent(
        "mindful", "正念练习", 5, "语音引导：调好音量，闭上眼睛，跟随声音留意呼吸和身体。",
        listOf(
            "找一个能坐稳的地方，轻轻闭上眼睛，或把视线放在前下方。",
            "把注意力放在鼻子或腹部，感受吸气时和呼气时的感觉，不用刻意控制呼吸快慢。",
            "吸气时知道自己在吸气，呼气时知道自己在呼气。",
            "走神时（想事情、听到声音、身体不舒服），在心里轻轻说一句「走神了」，再把注意力带回呼吸。",
            "可以配合数呼吸：吸气 1、呼气 2，数到 10 再从一开始，数乱了就重新开始。",
            "结束时慢慢动动手指和脚趾，再睁开眼睛，感受一下此刻的身体。",
        ),
        voiceCues = listOf(
            VoiceCue("找一个舒服的姿势坐好，轻轻闭上眼睛。现在，把注意力放到呼吸上。", 15),
            VoiceCue("感受空气从鼻子慢慢进入，再缓缓离开。不用刻意控制呼吸的快慢，只是知道自己在呼吸。", 42),
            VoiceCue("继续留意每一次吸气和呼气，感受腹部和胸口的起伏。吸气时，知道自己在吸气；呼气时，知道自己在呼气。", 42),
            VoiceCue("如果发现自己走神了，没有关系，在心里轻轻说一句，走神了，然后把注意力带回到呼吸上。", 42),
            VoiceCue("可以试着数呼吸。吸气，数一；呼气，数二。一直数到十，再从一开始。数乱了，就重新开始。", 42),
            VoiceCue("现在把注意力放宽一些，感受整个身体坐着的感觉，也听听周围的声音，不用去分析它们。", 42),
            VoiceCue("最后，慢慢动一动手指和脚趾，深吸一口气，轻轻睁开眼睛。今天的正念练习结束了。", 15),
        ),
        version = 2,
    ),
    SelfHelpContent(
        "distract", "转移注意力的行为清单", 5, "一小件具体行动，只为了从情绪里挪开几分钟。",
        listOf(
            "从下面的清单里挑一件现在最不费力的事，只做 5 分钟，不要求自己「变好」。",
            "做的时候把注意力放在动作本身：手上、脚上、眼睛看到什么。",
            "结束时，在应用里记一下前后的难受程度。",
        ),
        choices = listOf(
            "用冷水洗把脸，或冲一下手腕",
            "在屋里慢慢走动 5 分钟",
            "整理桌面、抽屉或包里的一个小角落",
            "给绿植浇水，或擦一擦窗台",
            "听一首熟悉的歌，跟着哼两句",
            "慢慢喝一杯水或热茶",
            "做 10 个深蹲，或从头到脚伸展一遍",
            "数一数房间里蓝色的东西",
            "把脑子里的事随手写在纸上，不用写完整",
            "叠几件衣服，或擦擦桌子",
            "下楼或出门转一小圈（如果方便）",
            "给一个信任的人发一条消息",
            "翻看几张喜欢的照片",
            "拼图、涂色或做点手工",
            "给家人或朋友挑一样小东西（网购也可以）",
            "大声读出眼前一段文字，或背一首熟悉的诗",
        ),
    ),
)

data class Suggestion(val contentId: String, val reason: String)

fun suggest(
    latestMood: com.xinji.mood.data.MoodEntity?,
    lastPanicAt: Long?,
    practices: List<com.xinji.mood.data.PracticeEntity>,
    level: RiskLevel,
    now: Long,
): List<Suggestion> {
    if (level == RiskLevel.RED || level == RiskLevel.ORANGE1 || level == RiskLevel.ORANGE2) return emptyList()
    fun byImprove(ids: List<String>, reason: String): List<Suggestion> {
        val score = ids.associateWith { id ->
            val ps = practices.filter { it.contentId == id && it.completed }
            if (ps.isEmpty()) 0.0 else ps.take(10).map { it.preScore - it.postScore }.average()
        }
        return ids.sortedByDescending { score[it] ?: 0.0 }.take(3).map { Suggestion(it, reason) }
    }
    val m = latestMood
    if (lastPanicAt != null && now - lastPanicAt <= 60 * 60 * 1000L) {
        return byImprove(listOf("b478", "box", "grounding", "pmr"), "惊恐发作后 1 小时内，先让身体降下来")
    }
    if (m != null && m.emotion == "焦虑" && m.intensity >= 7) {
        return byImprove(listOf("b478", "box", "grounding", "pmr"), "最近一次记录到很强的焦虑，先让身体降下来")
    }
    if (m != null && m.emotion == "焦虑" && m.intensity in 4..6) {
        return listOf(
            Suggestion("belly", "最近记录到中等强度的焦虑，先做一次慢呼吸"),
            Suggestion("thought_record", "焦虑时也可以试着把担心写下来"),
        )
    }
    if (m != null && m.emotion in listOf("低落", "空虚", "疲惫") && m.intensity >= 6) {
        return listOf(
            Suggestion("distract", "最近主情绪偏低落或疲惫，先做一件 5 分钟的小事"),
            Suggestion("thought_record", "把此刻的想法写下来，换个角度看它"),
        )
    }
    if (m == null && lastPanicAt == null) return emptyList()
    return listOf(
        Suggestion("belly", "状态平稳时的维持练习"),
        Suggestion("grounding", "注意力容易飘时，用五感回到当下"),
        Suggestion("mindful", "每天 5 分钟正念练习，练习和念头拉开一点距离"),
    )
}
