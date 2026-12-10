package com.guideglasses.core.domain.assistant

/**
 * 助理可以執行的動作。
 *
 * 這是系統的「工具清單」—— LLM 的 function calling schema 由此產生，
 * 本地快捷指令也對應到同一組 intent，兩條路徑不會分岔。
 */
enum class AssistantIntent(
    /** 給 LLM 的工具名稱。 */
    val toolName: String,
    /** 給 LLM 的工具說明。 */
    val description: String,
    /** 這個 intent 需要的參數名稱。 */
    val parameters: List<String> = emptyList(),
) {
    STOP(
        toolName = "stop",
        description = "立刻停止目前所有語音播報",
    ),

    DETECT_OBSTACLES(
        toolName = "detect_obstacles",
        description = "偵測並描述使用者前方的障礙物、行人、車輛與路況",
    ),

    /**
     * 開始「持續」偵測前方。
     *
     * 與 [DETECT_OBSTACLES]（問一次拍一張）不同 —— 這個開著之後相機串流一直跑，
     * 走路時自動提醒接近中的危險。已經開著時再說一次**不會關掉**，
     * 關閉要用 [STOP_WATCH_OBSTACLES] —— 安全功能不該因為多說一次就消失。
     */
    WATCH_OBSTACLES(
        toolName = "watch_obstacles",
        description = "開始持續偵測前方障礙物，走路時自動提醒危險",
    ),

    /** 關閉 [WATCH_OBSTACLES]。 */
    STOP_WATCH_OBSTACLES(
        toolName = "stop_watch_obstacles",
        description = "關閉持續偵測前方障礙物",
    ),

    /**
     * 停止步行導航，持續偵測照樣開著。
     *
     * 以前只能說「停止播報」（會連播報一起停）；說「停止導航」辨識成「聽指導航」，
     * LLM 沒有這個工具可選，看到「導航」又去查了一次公車（DEVICE_FINDINGS §23.7）。
     */
    STOP_NAVIGATION(
        toolName = "stop_navigation",
        description = "停止或結束目前的步行導航（不會重新查公車，持續偵測前方不受影響）",
    ),

    IDENTIFY_PERSON(
        toolName = "identify_person",
        description = "辨識使用者前方的人是誰",
    ),

    READ_TEXT(
        toolName = "read_text",
        description = "拍攝並朗讀鏡頭前的文字，例如藥袋、菜單、信件、公文",
    ),

    /** 招牌模式：只唸畫面中最大的那塊字。門牌、店名、站牌、路標。 */
    READ_SIGN(
        toolName = "read_sign",
        description = "只唸出鏡頭前最大的字，用於門牌、店名、站牌、路標",
    ),

    /** 朗讀下一段。長文分成很多段，這是繼續往下聽。 */
    READING_NEXT(
        toolName = "reading_next",
        description = "朗讀下一段",
    ),

    /** 朗讀上一段。漏聽時往回一段。 */
    READING_PREVIOUS(
        toolName = "reading_previous",
        description = "回到上一段重新朗讀",
    ),

    NAVIGATE(
        toolName = "navigate_to",
        description = "導航到指定地點，支援步行與搭乘大眾運輸",
        parameters = listOf("destination"),
    ),

    /**
     * 查詢公車路線：目前位置 → 候選方案 → 到站時間。
     *
     * 與 [NAVIGATE]（需要 LLM 抽取自由目的地）刻意不同 —— 這是短指令，
     * 目的地固定在設定檔，沒有畫面也能直接用，見
     * [com.guideglasses.core.domain.bus.PlanBusRouteUseCase]。
     */
    PLAN_BUS_ROUTE(
        toolName = "plan_bus_route",
        description = "查詢前往設定目的地的公車路線與到站時間",
    ),

    /**
     * 用相機核對眼前的公車是否是剛剛規劃好的班次。
     *
     * 必須先成功執行過 [PLAN_BUS_ROUTE]，見
     * [com.guideglasses.core.domain.bus.ConfirmBusUseCase]。
     */
    CONFIRM_BUS(
        toolName = "confirm_bus",
        description = "用相機核對眼前的公車是否是要搭乘的班次",
    ),

    TRANSLATE(
        toolName = "translate",
        description = "把一段文字翻譯成指定語言",
        parameters = listOf("text", "target_language"),
    ),

    REGISTER_FACE(
        toolName = "register_face",
        description = "把眼前這個人記起來，之後就能認出他",
        parameters = listOf("name"),
    ),

    /**
     * 從註冊工具同步人臉。
     *
     * 不需要參數，所以放本地 —— 而且它常常在剛加完人、還沒設定好網路時被叫，
     * 這時能立刻回一句「找不到註冊工具」比靜默有用得多。
     */
    SYNC_PEOPLE(
        toolName = "sync_people",
        description = "從註冊工具重新同步已登記的人臉",
    ),

    /**
     * 出門前檢查：現在斷網還有哪些功能能用。
     *
     * 眼鏡沒有 SIM，出門後就沒有網路。人臉同步與翻譯語言包**必須事前用網路
     * 做完**，而實測最常見的失敗就是「到現場才發現忘記同步」。
     */
    READINESS_CHECK(
        toolName = "readiness_check",
        description = "檢查離線功能是否都準備好，可以出門實測了嗎",
    ),

    /** 預先下載翻譯語言包，讓翻譯在沒有網路的戶外也能用。 */
    PREPARE_TRANSLATION(
        toolName = "prepare_translation",
        description = "預先下載翻譯語言包",
    ),

    REPEAT_LAST(
        toolName = "repeat_last",
        description = "重複剛才播報的內容",
    ),

    /**
     * 相機自我檢測。
     *
     * 這不是給一般使用者的功能，是給開發與實機驗證用的 ——
     * 擷取一張影像並播報解析度、位元組數與端到端耗時。
     * 在拿不到 logcat 的情況下（眼鏡戴在頭上），用聽的就能知道相機通不通、多快。
     */
    CAMERA_TEST(
        toolName = "camera_test",
        description = "測試相機是否正常，並回報解析度與耗時",
    ),

    /**
     * 感測器自我檢測。
     *
     * 眼鏡的 IMU 規格說法不一（6 軸還是 9 軸），而有沒有磁力計會決定
     * 能不能提供絕對方位。與其猜，不如讓裝置自己講。
     */
    SENSOR_TEST(
        toolName = "sensor_test",
        description = "測試動作感測器，回報可用的能力",
    ),

    /** 不對應任何工具，交給 LLM 一般對話回覆。 */
    CHAT(
        toolName = "chat",
        description = "一般對話，不需要使用任何工具",
    ),
    ;

    companion object {
        /** 可以提供給 LLM 的工具（不含 CHAT，它是「不呼叫工具」的情形）。 */
        val callableTools: List<AssistantIntent> get() = entries.filter { it != CHAT }

        fun fromToolName(name: String): AssistantIntent? =
            entries.firstOrNull { it.toolName.equals(name, ignoreCase = true) }
    }
}

/**
 * 路由結果。
 *
 * @param intent 判定出的動作。
 * @param arguments 參數，鍵為 [AssistantIntent.parameters] 中的名稱。
 * @param source 這個判定是從哪條路徑來的，用於觀測與除錯。
 * @param spokenReply 當 [intent] 是 [AssistantIntent.CHAT] 時，LLM 的文字回覆。
 */
data class RoutedIntent(
    val intent: AssistantIntent,
    val arguments: Map<String, String> = emptyMap(),
    val source: Source,
    val spokenReply: String? = null,
) {
    enum class Source {
        /** 本地片語比對，延遲 <100ms，離線可用。 */
        LOCAL_FAST_PATH,

        /** 雲端 LLM function calling。 */
        LLM,

        /** LLM 不可用時的降級處理。 */
        FALLBACK,
    }
}
