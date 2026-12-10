# 全語音眼鏡技術方案（交接文件）

> 更新日期：2026-12-10　｜　寫給：接手這個專案的人
> 想知道「要做哪些功能」看 [FULL_VOICE_PLAN.md](FULL_VOICE_PLAN.md)；想知道「各種情境怎麼用」看 [SCENARIOS.md](SCENARIOS.md)。
> **這份文件只講一件事：技術上要怎麼把眼鏡做成「完全不用看、不用摸，全部用說的」**，以及要照什麼順序做、程式改在哪裡、哪些問題還沒解。

---

## 一、一句話目標

使用者戴上眼鏡、開機後，**不需要任何人幫忙、不看螢幕、不碰手機**：
開機自己進入程式 → 隨時喊「小幫手」就能下指令 → 系統用短句和提示音回應 → 危險時任何狀態都能被打斷警告 → 沒有網路時安全功能照常運作。

「全語音」的驗收標準（做到才算完成）：

| 編號 | 驗收條件 | 量測方式 |
|---|---|---|
| V1 | 開機到可以喊喚醒詞 ≤ 40 秒，全程不用碰螢幕 | 碼錶，10 次取平均 |
| V2 | 安靜環境喚醒成功率 ≥ 95%，街邊（約 70 dB）≥ 85% | 100 次錄音回放測試 |
| V3 | 誤喚醒 ≤ 每小時 1 次（包含**自己播報的聲音**） | 戴著走 2 小時記錄 |
| V4 | 常用 20 句指令意圖正確率 ≥ 90% | 固定測試句集，每句 5 人 × 3 次 |
| V5 | 說完話到開始回應（第一個音） ≤ 1.5 秒（本地指令）、≤ 3 秒（雲端） | log 時間戳 |
| V6 | 危險警示在**任何狀態**（含正在聽使用者說話）都能在 300 ms 內播出 | 自動化測試 + 實地 |
| V7 | 所有功能都有語音入口，設定也能用說的改 | 功能清單逐項打勾 |
| V8 | 沒有網路時：避障、時間、電量、求救、回家導航（離線地圖）可用 | 飛航模式實測 |

---

## 二、現在已經有什麼（接手先看這些檔案）

全部在 `local/` 底下（Android 專案）。

| 角色 | 檔案 | 狀態 |
|---|---|---|
| 喚醒詞偵測 | `ai/ai-asr-offline/.../SherpaWakeWordDetector.kt`、`core/core-domain/.../assistant/WakeWord.kt` | ✅ 可用，支援「小幫手／小助手／你好眼鏡」 |
| 串流語音辨識（離線） | `ai/ai-asr-offline/.../SherpaSpeechRecognitionGateway.kt` | ✅ 可用（sherpa-onnx zipformer） |
| 語音辨識（線上備援） | `ai/ai-speech/.../AndroidSpeechRecognitionGateway.kt` | ✅ |
| 離線語音合成 | `ai/ai-tts-offline/.../SherpaOfflineTtsAnnouncer.kt`、`OfflineVoice.kt` | ✅ |
| 系統 TTS 備援 | `ai/ai-speech/.../AndroidTtsAnnouncer.kt`、`core-domain/.../announce/FallbackAnnouncer.kt` | ✅ |
| 播報仲裁（優先級） | `core/core-domain/.../announce/AnnouncementManager.kt`、`AnnouncementQueue.kt`、`Announcement.kt` | ✅ 有 CRITICAL / USER_RESPONSE / NAVIGATION / AMBIENT 四級 |
| 本地指令比對 | `core/core-domain/.../assistant/LocalCommandMatcher.kt`、`VoiceCommand.kt` | ✅ 但規則太貪心（見問題 P3） |
| 意圖路由 | `core/core-domain/.../assistant/IntentRouter.kt` | ✅ 本地先比，比不到交給 LLM |
| 雲端 LLM 意圖 | `ai/ai-agent/.../RemoteLlmIntentGateway.kt` → 後端 `remote/` | ✅ |
| 對話記憶 | `core/core-domain/.../assistant/ConversationHistory.kt` | ✅ 只有最近幾輪 |
| 助理畫面邏輯 | `feature/feature-assistant/.../AssistantViewModel.kt`、`AckTone.kt` | ✅ 有「叮」提示音 |
| 依賴注入 | `app/.../di/AssistantModule.kt` | ✅ |
| 播報音量 | `app/.../AnnouncementVolume.kt` | ✅ |

**目前已知的四個大問題**（都是「全語音」的擋路石）：

| 編號 | 問題 | 原因 |
|---|---|---|
| P1 | **自己叫醒自己**：播報內容裡剛好有「小幫手」或指令字，麥克風收到後誤觸發 | 播報時麥克風沒有消掉自己的聲音（沒有回音消除），也沒有「正在播報就忽略」的判斷 |
| P2 | ~~**聽使用者說話的 3–10 秒內，所有播報都被靜音，包括危險警示**~~ **（2026-12-10 已修，見 4.1）** | 原本 `AnnouncementManager.submit()` 裡 `if (listening) return`，一律丟掉 |
| P3 | **「我要搭公車去○○」被本地指令攔走**，變成「查公車」而不是「導航搭車去○○」 | `LocalCommandMatcher` 用關鍵字比對，看到「公車」就命中，沒有考慮句子後面還有目的地 |
| P4 | **開機後不會自動回到程式**；系統的背景限制每次開機會重設 | 一般 App 沒有開機自動啟動與常駐的權限 |

---

## 三、目標架構

### 3.1 聲音進出的整條管線

```mermaid
flowchart TB
    MIC[麥克風（兩顆）] --> AEC[回音消除 AEC<br/>扣掉自己正在播的聲音]
    AEC --> NS[降噪 NS + 自動增益 AGC]
    NS --> VAD[人聲偵測 VAD]
    VAD --> KWS[喚醒詞 KWS<br/>常駐、極省電]
    KWS -->|叫醒| ASR[串流語音辨識 ASR]
    VAD -->|講完了| EP[斷句 Endpointing]
    ASR --> EP
    EP --> NLU[意圖判斷<br/>本地規則 → 本地小模型 → 雲端 LLM]
    NLU --> DM[對話管理<br/>補問、確認、上下文]
    DM --> SKILL[功能模組<br/>導航、公車、辨識、求救…]
    SKILL --> ARB[播報仲裁 AnnouncementManager]
    SENSOR[避障／危險偵測] -->|CRITICAL| ARB
    ARB --> TTS[語音合成 TTS]
    ARB --> EARCON[提示音 Earcon]
    ARB --> HAPTIC[震動]
    TTS --> SPK[骨傳導喇叭]
    EARCON --> SPK
    TTS -.播放中的聲音當參考訊號.-> AEC
```

重點：

1. **AEC 是解決 P1 的根本**：把「正在播出去的聲音」當參考訊號，從麥克風收到的聲音裡扣掉。Android 有 `AcousticEchoCanceler`，或用 WebRTC APM（`webrtc-audio-processing`）效果更穩。
2. **VAD 放在 KWS 前面**：沒有人聲時 KWS 不用跑，省電。可用 Silero VAD（sherpa-onnx 已內建支援）。
3. **播報與聆聽可以同時存在**（全雙工）：這樣才能做「插話打斷」（barge-in）——使用者在系統唸長文時喊「停」或「小幫手」，系統立刻停下來聽。

### 3.2 助理的狀態機

```mermaid
stateDiagram-v2
    [*] --> 待命
    待命 --> 聆聽: 聽到喚醒詞 / 按實體鍵
    聆聽 --> 理解: 斷句（使用者講完）
    聆聽 --> 待命: 8 秒沒聲音（播「嘟嘟」提示）
    理解 --> 補問: 少了必要資訊（例如沒說目的地）
    補問 --> 聆聽: 播完問題自動開麥（不用再喊喚醒詞）
    理解 --> 確認: 高風險動作（打電話、求救、刪除）
    確認 --> 執行: 使用者說「對／好」
    確認 --> 待命: 使用者說「不要／取消」
    理解 --> 執行: 一般動作
    執行 --> 回應
    回應 --> 待命
    回應 --> 聆聽: 插話（barge-in）
    待命 --> 危險警示: CRITICAL 事件
    聆聽 --> 危險警示: CRITICAL 事件
    回應 --> 危險警示: CRITICAL 事件
    危險警示 --> 待命
```

**任何狀態都能進「危險警示」**——這是解決 P2 的設計原則。

### 3.3 意圖判斷分三層（解決 P3，也讓離線可用）

| 層 | 做什麼 | 延遲 | 離線 | 例子 |
|---|---|---|---|---|
| 第 1 層：精準規則 | 整句完全符合的短指令 | < 50 ms | ✅ | 「停」「幾點了」「電量」「大聲一點」「救命」 |
| 第 2 層：本地小模型 | 意圖分類 + 抽取欄位（目的地、路線號碼、人名） | < 300 ms | ✅ | 「我要搭公車去台北車站」→ `NAVIGATE_BY_BUS(dest=台北車站)` |
| 第 3 層：雲端 LLM（function calling） | 開放式問題、多步驟、聊天 | 1–3 s | ❌ | 「附近有沒有不用排隊的早餐店」 |

規則層的改法：**只接受「整句就是指令」或「指令 + 很短的贅字」**；只要句子裡還有「去／到／找」這類帶目的地的字，就**不要**在第 1 層吃掉，往下交給第 2 層。

第 2 層建議：
- 先用最簡單可行的方式：**關鍵字 + 欄位樣板**（例如 `(搭|坐)(公車|捷運).*(去|到)(?<dest>.+)`），寫成資料表而不是散落在程式裡。
- 之後換成小型分類模型（例如把 50–100 種說法做成訓練集，訓練 TinyBERT／MiniLM 中文分類器，轉 ONNX 在手機上跑）。

第 3 層：後端已經有 LLM，改成 **function calling** 格式，回傳固定的 JSON（`intent`、`slots`、`reply`），讓手機端直接執行，不要讓 LLM 回一大段話再去解析。

---

## 四、要改的東西（逐項、含改哪個檔案）

### 4.1 修 P2：聆聽時危險警示一定要能播（**最先做，安全問題**）

> **2026-12-10 已完成**（程式已改，待眼鏡實機驗證）。實際做法：
> - 聆聽中的 CRITICAL 照常立刻播，播之前呼叫 `onCriticalDuringListening`；助理（`AssistantViewModel`）收到後結束這次聆聽，警示播完再說「剛才有危險警示，沒聽完你的話，請再說一次」。
> - 聆聽中的一般播報存起來，聆聽結束後依優先級補播：`USER_RESPONSE` 一定補；其他只補 `resumable = true` 的（轉彎指示、長文朗讀）；導航提示存超過 10 秒就丟；同一個 `dedupeKey` 只留最新；最多存 8 則；聆聽中說「停」全部清掉。
> - 單元測試：`AnnouncementManagerTest` 聆聽相關案例增為 10 個，core-domain 387 個測試全數通過。

`AnnouncementManager.kt`：

```kotlin
private suspend fun submit(announcement: Announcement) {
    if (listening) {
        when (announcement.priority) {
            AnnouncementPriority.CRITICAL -> {
                // 中斷聆聽，先播危險，再回到待命
                onCriticalDuringListening?.invoke()
                // 往下走，照常播
            }
            else -> { pendingWhileListening += announcement; return }  // 先存起來，聽完再播
        }
    }
    ...
}
```

- 聆聽期間來的一般播報**不要丟掉**，存起來，聆聽結束後依優先級補播（過期的導航提示丟掉，`resumable=false` 的不補）。
- 加單元測試：聆聽中送 CRITICAL → 300 ms 內 `speakNow` 被呼叫。

### 4.2 修 P1：自己叫醒自己

由簡單到完整，三步都要做：

1. **播報中提高門檻**：`AnnouncementManager` 對外提供 `isSpeaking` 狀態；播報期間 KWS 的門檻調高（sherpa-onnx KWS 的 `keywords_threshold` 可動態設定），只有大聲且清楚的喚醒詞才算。
2. **文字層過濾**：播報文字裡如果含喚醒詞或指令字，記下「這段時間內聽到這幾個字要忽略」（播報結束後 1 秒內）。
3. **真正的回音消除**：用 `AudioRecord` 搭配 `MediaRecorder.AudioSource.VOICE_COMMUNICATION`（會開系統 AEC），或接 WebRTC APM，把 TTS 的輸出 PCM 當參考訊號。骨傳導喇叭漏音比一般喇叭小，AEC 效果會更好。

### 4.3 插話打斷（barge-in）

- 播報時 KWS 持續在跑（配合 4.2 的 AEC）。
- 聽到喚醒詞或「停／安靜」→ `AnnouncementManager.stopAll()` 或只停 AMBIENT，進入聆聽。
- 長文朗讀（OCR、新聞）被打斷後要能「繼續唸」——`Announcement.resumable` 已經有欄位，要補上記住唸到第幾句。

### 4.4 斷句與「補問時免喚醒」

- 用 VAD 判斷講完：靜音 0.8 秒視為講完；如果句子明顯沒講完（結尾是「去」「到」「的」），延長到 1.5 秒。
- 系統問問題（「要去哪裡？」）播完後**自動開麥 6 秒**，使用者直接回答，不用再喊喚醒詞。開麥前播一個短的「嘟」。

### 4.5 對話管理（新增 `DialogManager`）

新增在 `core/core-domain/.../assistant/`：

- **欄位填補**：每個意圖定義必要欄位，例如 `NAVIGATE(dest)`、`CALL(contact)`、`BUS_ARRIVAL(route, stop)`。缺欄位就補問，最多問 2 次，問不到就說「我沒聽清楚，你可以說：帶我去台北車站」。
- **上下文**：「那回程呢？」「再說一次」「剛剛那班車」要能接上一句。把 `ConversationHistory` 擴充成存「上一個意圖 + 欄位」，不只存文字。
- **確認**：打電話、傳位置、求救、刪除常用地點這類動作，一律先複誦「要打給媽媽嗎？」等使用者說「對」。求救例外：說「救命」直接倒數 5 秒，倒數中說「取消」才取消。

### 4.6 回應的說話方式（寫成規範，所有功能都要遵守）

| 規則 | 例子 |
|---|---|
| 先講結論，句子 ≤ 15 字 | ❌「根據查詢結果，307 公車目前距離您所在的站牌還有大約三站」✅「307 還有 3 站，約 6 分鐘」 |
| 不用視覺用語 | 不說「請看」「如圖」「點選」 |
| 方位用時鐘方向或左右前後 | 「右前方 2 公尺有椅子」「兩點鐘方向」 |
| 數字唸成好懂的單位 | 「約 6 分鐘」不要「372 秒」 |
| 每個動作都有聲音回饋 | 聽到了→「叮」；開始查→短音樂；失敗→「嘟嘟」+ 原因 |
| 失敗一定說原因和下一步 | 「沒有網路，公車資訊查不到。要我改用離線導航嗎？」 |

把常用句子做成**句型表**（`res/values/speech_templates.xml` 或 Kotlin 常數），不要散在各功能裡，方便統一修改與翻譯。

### 4.7 提示音與震動（Earcon / Haptics）

聲音是唯一通道，**不是每件事都要用講的**。建議一套固定提示音：

| 事件 | 提示音 | 震動 |
|---|---|---|
| 聽到喚醒詞，開始聽 | 上升「叮」（`AckTone.kt` 已有） | 短 1 下 |
| 聽完，開始處理 | 輕「嗒」 | — |
| 處理中（超過 1 秒） | 低音量循環節拍 | — |
| 失敗／聽不懂 | 下降「嘟嘟」 | 短 2 下 |
| 前方障礙（近） | 依距離加快的「嗶嗶」 | 方向側震動 |
| 該轉彎 | 左／右聲道各一聲 | 左／右震動 |
| 低電量 | 三短音 | 長 1 下 |

### 4.8 所有設定都能用說的改

新增「設定類」意圖，全部走第 1 層規則：

- 「大聲一點／小聲一點」「講快一點／慢一點」「換男生聲音」
- 「避障提醒少一點」「安靜模式」（只留 CRITICAL）
- 「把這裡存成家／學校」「我的常用地點有哪些」
- 「緊急聯絡人改成爸爸」
- 「喚醒詞改成你好眼鏡」

設定存在 DataStore，每次改完複誦一次新值。

### 4.9 開機即用、不用碰螢幕（修 P4）

- 把眼鏡（或配對的手機）設成**專用裝置模式**：用 Android **Device Owner + Lock Task（Kiosk）**，開機直接進 App，不會被系統關掉背景。需要新增一個 `DeviceAdminReceiver`（目前專案還沒有），然後設定一次：`adb shell dpm set-device-owner <套件名>/<Receiver 類別>`（要在恢復原廠後、還沒登入帳號時執行）。
- 加 `BOOT_COMPLETED` 接收器啟動前景服務（Foreground Service，type 設 `microphone`）。
- 開機完成播報「眼鏡準備好了，電量 80%，網路已連線」。
- 若之後做自製眼鏡（見 [business/DIY_GLASSES.md](business/DIY_GLASSES.md)），用自己的 Linux／Android 映像檔，開機即啟動服務，這個問題就不存在。

### 4.10 語音教學與求助

- 第一次開機：語音導覽 3 分鐘，教喚醒詞、5 個最常用指令、怎麼喊停。
- 隨時說「你會做什麼」「怎麼用公車功能」→ 播對應功能的簡短說明與範例句。
- 連續 2 次聽不懂 → 主動提供範例句，不要一直重複「我聽不懂」。

### 4.11 離線保底

| 功能 | 離線做法 |
|---|---|
| 喚醒、指令辨識、語音合成 | 已經是 sherpa-onnx 離線模型 ✅ |
| 避障 | 手機端模型 ✅ |
| 時間、電量、設定 | 本機 ✅ |
| 求救 | 簡訊（SMS）傳位置，不靠網路資料 |
| 回家導航 | 預先下載住家附近離線地圖（OSM + GraphHopper／OsmAnd 路網） |
| 公車到站 | ❌ 一定要網路 → 明確告知，並提供「離線步行導航」替代 |
| 開放問答 | ❌ 告知「現在沒有網路，這個問題要等有網路才能回答」 |

網路狀態變化要主動播：「網路斷了，目前只能用基本功能」「網路恢復了」。

---

## 五、建議的實作順序（照這個順序做，每一步都能單獨上線）

```mermaid
gantt
    title 全語音改造順序（以 1 位工程師全職估算）
    dateFormat YYYY-MM-DD
    axisFormat %m/%d
    section 安全
    P2 聆聽時危險警示可播        :a1, 2027-01-04, 5d
    section 誤觸發
    播報中提高門檻＋文字過濾     :a2, after a1, 5d
    AEC 回音消除                 :a3, after a2, 10d
    section 理解
    規則層收斂＋欄位樣板（修 P3）:a4, after a1, 7d
    DialogManager 補問與確認     :a5, after a4, 10d
    雲端 LLM 改 function calling :a6, after a5, 7d
    section 體驗
    插話打斷＋續播               :a7, after a3, 7d
    提示音與震動規範             :a8, after a5, 5d
    語音設定＋語音教學           :a9, after a8, 7d
    section 開機與離線
    Device Owner 開機即用（P4）  :a10, after a1, 5d
    離線導航＋SMS 求救           :a11, after a9, 14d
    section 驗收
    V1–V8 實測與修正             :a12, after a11, 14d
```

大約 **3 個月**（1 人全職）可以達到 V1–V8。若人力只有兼職學生，抓 6 個月。

每一步都要：
1. 先寫單元測試（`core-domain` 是純 Kotlin，好測）。
2. 錄一段實際使用的 log 與錄音，放進 `local/tools/` 的測試資料夾當回歸測試。
3. 更新 [CHANGELOG.md](CHANGELOG.md)。

---

## 六、測試方法

### 6.1 錄音回放測試（最重要，可自動化）

- 收集：10 人 × 20 句指令 × 3 種環境（室內、街邊、公車上），加上 2 小時「沒人叫它」的街頭錄音（測誤喚醒）。
- 用 Python 腳本把錄音餵給同一套 sherpa-onnx 模型，自動算 V2、V3、V4。
- 每次改規則或換模型都重跑，數字變差就不能合併。

### 6.2 實地測試

- 每兩週找 1–2 位視障朋友，照 [SCENARIOS.md](SCENARIOS.md) 挑 5 個情境走一遍。
- 記錄：哪一步卡住、說了什麼系統聽不懂、哪句播報聽不懂。
- 測試者回饋直接變成 `LocalCommandMatcher` 的新說法或句型表的修改。

### 6.3 要打的 log（已經有一部分）

每一次互動記一筆：喚醒時間、喚醒詞、ASR 原文、意圖、欄位、走哪一層、回應第一個音的時間、成功/失敗。**不存錄音原檔，不存人臉**（隱私）。

---

## 七、還沒解決、需要決定的問題

| # | 問題 | 目前想法 | 需要誰決定 |
|---|---|---|---|
| Q1 | 嘈雜環境（捷運、路口）ASR 準確率掉很多 | 雙麥克風波束成形（beamforming）＋ 換更大的 ASR 模型；或街上時改用「按鍵說話」 | 硬體設計時決定麥克風位置 |
| Q2 | 台語、客語、口音 | 先只支援華語；收集使用者常用台語指令再評估 | 產品負責人 |
| Q3 | 喚醒詞要不要讓使用者自訂 | sherpa-onnx KWS 支援自訂關鍵字（文字即可，不用重新訓練），但罕見詞準確率差 | 先提供 3–5 個選項 |
| Q4 | 第 2 層本地模型要自己訓練嗎 | 先用規則＋樣板撐到 V4 達標；不達標再訓練 | 工程 |
| Q5 | 長時間常駐麥克風的耗電 | VAD 先擋、KWS 用最小模型；目標整天 ≤ 15% 電量給語音 | 實測後決定 |
| Q6 | 隱私：一直在聽 | 喚醒前的聲音只在記憶體裡、不上傳不存檔；寫進隱私政策 | 公司／法務（見 [business/COMPANY_SETUP.md](business/COMPANY_SETUP.md)） |
| Q7 | 雲端 LLM 用哪家、費用多少 | 後端已可切換；依比賽與營運預算決定 | 產品負責人 |
| Q8 | 危險警示與導航同時發生時的順序 | 已有優先級；但「該轉彎」和「前方障礙」同時發生時要實測哪個先講 | 實地測試後決定 |

---

## 八、接手第一週可以做的事

1. 照根目錄 README 把 `local/` 編譯起來，裝到手機，戴著用一天，自己體驗 P1–P4。
2. 讀第二節表格裡的檔案，特別是 `AnnouncementManager.kt`、`LocalCommandMatcher.kt`、`IntentRouter.kt`、`AssistantViewModel.kt`。
3. 從 **4.1（P2 危險警示）** 開始改，這是最小、最重要、也最好測的一步。
4. 建立 6.1 的錄音測試集，之後每一步都靠它判斷有沒有進步。
