package com.guideglasses.core.domain.assistant

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LocalCommandMatcherTest {

    private val matcher = LocalCommandMatcher()

    @Test
    fun `停止指令一律命中`() {
        listOf("停", "停止", "停下來", "別說了", "不要說了", "安靜", "閉嘴", "stop", "Stop！")
            .forEach { utterance ->
                assertThat(matcher.match(utterance)).isEqualTo(AssistantIntent.STOP)
            }
    }

    @Test
    fun `停止的優先級高於其他指令`() {
        // 使用者先喊停再問問題，安全起見必須先停下來。
        assertThat(matcher.match("停，前面有什麼")).isEqualTo(AssistantIntent.STOP)
        assertThat(matcher.match("安靜，這是誰")).isEqualTo(AssistantIntent.STOP)
    }

    @Test
    fun `舊版關鍵字比對會漏掉的說法現在能命中`() {
        // 舊專案要求字面出現「人臉辨識」四個字，
        // 但真實使用者只會這樣講：
        listOf("這是誰", "這個人是誰", "前面是誰", "誰在我前面", "他是誰")
            .forEach { utterance ->
                assertThat(matcher.match(utterance)).isEqualTo(AssistantIntent.IDENTIFY_PERSON)
            }
    }

    @Test
    fun `朗讀文字的各種說法`() {
        listOf("唸給我聽", "念給我聽", "讀給我聽", "上面寫什麼", "這寫什麼", "幫我看字")
            .forEach { utterance ->
                assertThat(matcher.match(utterance)).isEqualTo(AssistantIntent.READ_TEXT)
            }
    }

    @Test
    fun `障礙物查詢的各種說法`() {
        listOf("前面有什麼", "看看前面", "有障礙物嗎", "可以走嗎", "前面安全嗎", "周圍有什麼")
            .forEach { utterance ->
                assertThat(matcher.match(utterance)).isEqualTo(AssistantIntent.DETECT_OBSTACLES)
            }
    }

    @Test
    fun `開啟與關閉持續偵測的各種說法`() {
        listOf("持續偵測前方", "開始持續偵測", "開啟持續偵測")
            .forEach { assertThat(matcher.match(it)).isEqualTo(AssistantIntent.WATCH_OBSTACLES) }

        listOf("關閉持續偵測", "關掉持續偵測", "停止持續偵測前方", "取消持續偵測", "不要持續偵測了", "Stop watching")
            .forEach { assertThat(matcher.match(it)).isEqualTo(AssistantIntent.STOP_WATCH_OBSTACLES) }
    }

    @Test
    fun `辨識把停止聽錯時也是關閉持續偵測，不是開啟`() {
        listOf("聽自持續偵測", "停滯持續偵測", "停自持續偵測前方")
            .forEach { assertThat(matcher.match(it)).isEqualTo(AssistantIntent.STOP_WATCH_OBSTACLES) }
    }

    @Test
    fun `關閉持續偵測不會被當成停止播報`() {
        // 「停止」「取消」是 STOP 的片語；排在 STOP 後面的話，偵測會照樣開著。
        assertThat(matcher.match("停止持續偵測")).isEqualTo(AssistantIntent.STOP_WATCH_OBSTACLES)
        // 一般的停止不受影響。
        assertThat(matcher.match("停，持續偵測前方")).isEqualTo(AssistantIntent.STOP)
    }

    @Test
    fun `停止導航的各種說法，包括辨識常聽錯的聽指導航`() {
        listOf("停止導航", "結束導航", "取消導航", "不要導航了", "聽指導航")
            .forEach { assertThat(matcher.match(it)).isEqualTo(AssistantIntent.STOP_NAVIGATION) }
        // 一般的停止還是停止播報。
        assertThat(matcher.match("停止")).isEqualTo(AssistantIntent.STOP)
    }

    @Test
    fun `重複播報的各種說法`() {
        listOf("再說一次", "重複", "剛剛說什麼", "沒聽清楚")
            .forEach { utterance ->
                assertThat(matcher.match(utterance)).isEqualTo(AssistantIntent.REPEAT_LAST)
            }
    }

    @Test
    fun `標點與空白不影響比對`() {
        assertThat(matcher.match("停。")).isEqualTo(AssistantIntent.STOP)
        assertThat(matcher.match("前面 有 什麼？")).isEqualTo(AssistantIntent.DETECT_OBSTACLES)
        assertThat(matcher.match("這是誰！！")).isEqualTo(AssistantIntent.IDENTIFY_PERSON)
    }

    @Test
    fun `全形英文與大小寫都能處理`() {
        assertThat(matcher.match("ＳＴＯＰ")).isEqualTo(AssistantIntent.STOP)
        assertThat(matcher.match("Repeat")).isEqualTo(AssistantIntent.REPEAT_LAST)
    }

    @Test
    fun `相機自我檢測的各種說法`() {
        listOf("測試相機", "相機測試", "檢查相機", "相機正常嗎", "拍一張")
            .forEach { utterance ->
                assertThat(matcher.match(utterance)).isEqualTo(AssistantIntent.CAMERA_TEST)
            }
    }

    @Test
    fun `再拍一張是拍照不是重播`() {
        // 「再拍一張」同時含有「再」與「拍一張」。
        // CAMERA_TEST 的規則排在 REPEAT_LAST 之前，確保語意正確。
        assertThat(matcher.match("再拍一張")).isEqualTo(AssistantIntent.CAMERA_TEST)
    }

    @Test
    fun `朗讀控制的各種說法`() {
        listOf("下一段", "繼續唸", "繼續念", "繼續")
            .forEach { assertThat(matcher.match(it)).isEqualTo(AssistantIntent.READING_NEXT) }

        listOf("上一段", "前一段", "回上一段", "退回去")
            .forEach { assertThat(matcher.match(it)).isEqualTo(AssistantIntent.READING_PREVIOUS) }
    }

    @Test
    fun `唸下一段是往下不是重拍`() {
        // 「唸下一段」同時含有「唸」與「下一段」。
        // READING_NEXT 排在 READ_TEXT 之前，確保語意正確。
        assertThat(matcher.match("唸下一段")).isEqualTo(AssistantIntent.READING_NEXT)
    }

    @Test
    fun `招牌模式的各種說法`() {
        listOf("這是哪裡", "這是什麼地方", "招牌寫什麼", "什麼店")
            .forEach { assertThat(matcher.match(it)).isEqualTo(AssistantIntent.READ_SIGN) }
    }

    @Test
    fun `招牌模式與人臉辨識不會混淆`() {
        assertThat(matcher.match("這是哪裡")).isEqualTo(AssistantIntent.READ_SIGN)
        assertThat(matcher.match("這是誰")).isEqualTo(AssistantIntent.IDENTIFY_PERSON)
    }

    @Test
    fun `參數是開放集合的指令交給 LLM`() {
        // 目的地與人名是開放集合 —— 值域無限，本地規則抽不可靠。
        assertThat(matcher.match("帶我去台北101")).isNull()
        assertThat(matcher.match("把他記起來，他叫小明")).isNull()
    }

    /**
     * 翻譯是刻意的例外。
     *
     * 目標語言是**封閉集合**（就那十種語言，說法有限），本地解析可靠。
     * 讓它留在本地的實質好處：翻譯是唯一不需要 BFF 就能完整運作的功能。
     * 語言本身由 TargetLanguage.fromSpoken 解析，見 IntentRouter.localArguments。
     */
    @Test
    fun `翻譯留在本地因為目標語言是封閉集合`() {
        assertThat(matcher.match("把這句翻成英文")).isEqualTo(AssistantIntent.TRANSLATE)
        assertThat(matcher.match("翻譯")).isEqualTo(AssistantIntent.TRANSLATE)
    }

    /**
     * 「翻譯這上面寫什麼」同時含有「翻譯」與「上面寫什麼」。
     * 比對順序即優先級，翻譯必須排在 OCR 之前，否則會變成重新拍一張。
     */
    @Test
    fun `翻譯優先於 OCR 朗讀`() {
        assertThat(matcher.match("翻譯這上面寫什麼")).isEqualTo(AssistantIntent.TRANSLATE)
        assertThat(matcher.match("上面寫什麼")).isEqualTo(AssistantIntent.READ_TEXT)
    }

    /**
     * 「怎麼說」這類太寬的說法刻意不收 —— 使用者問的可能是描述而不是翻譯。
     * 寧可漏判落到 LLM，也不要誤觸發。
     */
    @Test
    fun `太寬的說法不會誤判成翻譯`() {
        assertThat(matcher.match("前面那個東西怎麼說")).isNotEqualTo(AssistantIntent.TRANSLATE)
    }

    @Test
    fun `一般閒聊不會誤觸發功能`() {
        listOf("今天天氣如何", "你好", "現在幾點", "我肚子餓了")
            .forEach { utterance ->
                assertThat(matcher.match(utterance)).isNull()
            }
    }

    @Test
    fun `空字串與純標點回傳 null`() {
        assertThat(matcher.match("")).isNull()
        assertThat(matcher.match("   ")).isNull()
        assertThat(matcher.match("？？？")).isNull()
    }

    @Test
    fun `每個 intent 的工具名稱唯一`() {
        val names = AssistantIntent.entries.map { it.toolName }
        assertThat(names).containsNoDuplicates()
    }

    @Test
    fun `可透過工具名稱反查 intent`() {
        assertThat(AssistantIntent.fromToolName("detect_obstacles"))
            .isEqualTo(AssistantIntent.DETECT_OBSTACLES)
        assertThat(AssistantIntent.fromToolName("NAVIGATE_TO"))
            .isEqualTo(AssistantIntent.NAVIGATE)
        assertThat(AssistantIntent.fromToolName("不存在的工具")).isNull()
    }

    @Test
    fun `callableTools 不包含 CHAT`() {
        assertThat(AssistantIntent.callableTools).doesNotContain(AssistantIntent.CHAT)
        assertThat(AssistantIntent.callableTools).contains(AssistantIntent.NAVIGATE)
    }
}
