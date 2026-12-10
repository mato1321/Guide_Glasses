package com.guideglasses.core.domain.assistant

/**
 * 直接從聲音偵測到的指令。
 *
 * ### 為什麼不經過語音辨識
 *
 * 原本的流程是「喚醒詞 → 語音辨識轉文字 → 比對片語 → 執行」，
 * 使用者要等的是這一整串：喚醒偵測、提示音、再講一次、辨識 2–3 秒。
 * 實測下來每一段都在扣分，而使用者的結論很直接 ——
 * 「呼叫他好像沒有什麼用」。
 *
 * 但導盲的指令是**封閉集合**，就那十幾句。既然如此，
 * 關鍵詞偵測可以直接把「指令本身」當成要偵測的詞：
 * 聽到「前面有什麼」就直接做，中間那些步驟一個都不需要。
 *
 * | | 舊流程 | 現在 |
 * |---|---|---|
 * | 步驟 | 喚醒 → 嗶 → 再講 → 辨識 → 執行 | 講 → 執行 |
 * | 延遲 | 喚醒偵測 ＋ 2–3 秒辨識 | 只有偵測 |
 * | 失敗點 | 喚醒沒中、辨識聽錯、片語沒對上 | 偵測沒中 |
 *
 * 開放式的輸入（要翻譯的整段內容、「帶我去哪裡」）仍然需要語音辨識，
 * 那時候再走原本那條路。進入那條路的方式是說 [START_LISTENING]。
 *
 * ### 關鍵詞怎麼加
 *
 * 兩個地方要一起改，缺一個就會安靜地沒反應：
 * 1. `ai-asr-offline/src/main/assets/kws/keywords.txt` —— 加拼音與漢字
 * 2. 這裡的 [MAPPING] —— 把漢字對到要執行的功能
 */
object VoiceCommand {

    /**
     * 偵測到的關鍵詞 → 要執行的功能。
     *
     * 鍵必須與 `keywords.txt` 裡 `@` 後面的漢字**完全一致**。
     */
    private val MAPPING: Map<String, AssistantIntent> = mapOf(
        // 停止排在最前面：安全相關，任何情況下都要能叫停。
        // 「停」只有一個音節，關鍵詞偵測認不出來，所以用四音節的說法。
        "停止播報" to AssistantIntent.STOP,
        "不要說了" to AssistantIntent.STOP,
        "前面有沒有人" to AssistantIntent.IDENTIFY_PERSON,
        "前面有什麼" to AssistantIntent.DETECT_OBSTACLES,
        "持續偵測前方" to AssistantIntent.WATCH_OBSTACLES,
        "關閉持續偵測" to AssistantIntent.STOP_WATCH_OBSTACLES,
        "停止導航" to AssistantIntent.STOP_NAVIGATION,
        "這個人是誰" to AssistantIntent.IDENTIFY_PERSON,
        "這是誰" to AssistantIntent.IDENTIFY_PERSON,
        "上面寫什麼" to AssistantIntent.READ_TEXT,
        "唸給我聽" to AssistantIntent.READ_TEXT,
        "這是哪裡" to AssistantIntent.READ_SIGN,
        "翻成英文" to AssistantIntent.TRANSLATE,
        "下一段" to AssistantIntent.READING_NEXT,
        "測試相機" to AssistantIntent.CAMERA_TEST,
        "出門前檢查" to AssistantIntent.READINESS_CHECK,
        "同步人臉" to AssistantIntent.SYNC_PEOPLE,
        "查公車路線" to AssistantIntent.PLAN_BUS_ROUTE,
        "確認公車" to AssistantIntent.CONFIRM_BUS,
    )

    /**
     * 進入聆聽：接下來說的整句話交給語音辨識（「帶我去台北車站」、跟助理聊天）。
     *
     * 以前只能按畫面上的「說話」按鈕 —— 戴著眼鏡要先在觸控板上滑到按鈕再點，
     * 看不見的使用者根本做不到。它不是一個功能，而是「換一種方式聽」，
     * 所以不放在 [MAPPING] 裡。四個音節：太短的詞關鍵詞偵測認不出來。
     */
    const val START_LISTENING = "我要說話"

    /** 這個關鍵詞對應到哪個功能。認不得就回 null（[START_LISTENING] 也回 null，用 [isStartListening] 判斷）。 */
    fun intentFor(keyword: String): AssistantIntent? = MAPPING[keyword.trim()]

    fun isStartListening(keyword: String): Boolean = keyword.trim() == START_LISTENING

    /** 目前支援的所有語音指令，供播報「你可以說⋯」使用。 */
    val ALL: Set<String> = MAPPING.keys + START_LISTENING
}
