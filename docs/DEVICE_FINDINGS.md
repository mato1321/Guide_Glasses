# Rokid Glasses 實機發現

> **2026-08-08 首次在 Rokid Glasses（`RG-glasses`, Android 12）上實際執行。**
>
> 這份文件記錄的是**用 adb 實際查出來的事實**，不是規格書、不是推論。
> 每一項都附上取得方式，任何人都可以重跑驗證。
>
> 最後更新：2026-08-08（語音輸出入雙雙打通、§21 背景被殺、§22 音訊診斷）；
> 2026-10-16 補充 §23（連網版實測：背景限制會被重設、端側版來源、手機直連、LLM 誤判）；
> 2026-10-21 補充 §23.5（持續偵測不出聲的三個原因：相機串流被拆、播報卡死、聽到自己的播報）、§23.6（聆聽時暫停播報）、§23.7（停止導航、LLM 錯字判斷、導航與偵測同時用）；
> 2026-11-04 補充 §23.8（助理的記憶與即時資訊）

---

## 0. 一句話總結

**這台眼鏡沒有可用的 Android 語音堆疊** —— 204 個系統服務裡連一個語音相關的都沒有。
專案原本「語音一律走 Android 原生、50ms、離線可用」的前提**在這台硬體上不成立**。

**但兩邊都用同一招解決了**：把引擎當函式庫嵌進 APK，繞開整層框架。
輸出實測會出聲、起播 0.48 秒（§8）；輸入實測能辨識（§3）。

⚠️ **每台眼鏡要先跑一次 `appops` 解除背景限制**，否則螢幕一關 App 就被回收
（§21、`docs/PROVISIONING.md`）。

---

## 1. 裝置基本資料

```bash
adb shell getprop ro.product.model      # RG-glasses
adb shell getprop ro.product.manufacturer  # Rokid
adb shell getprop ro.build.version.release # 12
adb shell getprop ro.product.locale     # zh-CN
```

| 項目 | 值 |
|---|---|
| 型號 | `RG-glasses` |
| Android 版本 | **12**（與先前推論一致） |
| 系統語系 | **zh-CN**（不是 zh-TW） |

---

## 2. 🔴 沒有 Google Play Services（`TASKS.md` A9 已解答）

```bash
adb shell pm list packages | grep -E "com.google.android.gms|com.android.vending"
# 沒有任何輸出
```

**Play Services 與 Play Store 都不存在。** 整台機器只有兩個 Google 套件：

```
com.google.android.apps.maps
com.google.android.inputmethod.latin   （Gboard）
```

### 影響

| 元件 | 是否受影響 | 說明 |
|---|---|---|
| ML Kit **bundled**（OCR 中文、人臉偵測） | ✅ 不受影響 | 模型打包在 APK 裡。**當初選 bundled 版是對的** |
| ML Kit **翻譯** | 🟡 待驗證 | `com.google.mlkit:translate` 是 standalone，理論上不需 Play Services，但語言包下載機制未實測 |
| ONNX Runtime（人臉、障礙物） | ✅ 不受影響 | 純原生函式庫 |
| `SpeechRecognizer` | ❌ **完全不可用** | 見 §3 |

---

## 3. 🔴 沒有任何語音辨識服務（STT 完全不可用）

```bash
adb shell settings get secure voice_recognition_service
# null

adb shell "cmd package query-services --brief -a android.speech.RecognitionService"
# No services found
```

第二個指令用的是 **shell 自己的套件可見性**，不受我們 App 的 `<queries>` 影響 ——
所以這不是可見性問題，是**系統上真的一個都沒有**。

一般 Android 手機由 Google App（`com.google.android.googlequicksearchbox`）
提供 `RecognitionService`，這台沒裝。

### 目前的行為

`SpeechRecognizer.isRecognitionAvailable()` 回 `false`，
`AndroidSpeechRecognitionGateway.isAvailable` 因此為 false，
助理播報「這台裝置沒有可用的語音辨識服務」。

**這是正確的行為，不是 bug。**

### ✅ 已用 APK 內建模型繞過（2026-08-08）

跟 TTS 同樣的解法：把辨識引擎當函式庫，不走 `SpeechRecognizer`。
模組 `guide-glasses/ai/ai-asr-offline`，串流 zipformer CTC（26MB，中文）。

| 項目 | 狀態 |
|---|---|
| 模型載入 | ✅ 6.0 秒 |
| 麥克風 | ✅ `AUDIO_SOURCE_MIC`、16kHz、16-bit（兩者都是踩過坑才定下來的） |
| 逾時邏輯 | ✅ 8 秒無人聲會正確回報 |
| 音訊來源 | 🔴 **`VOICE_RECOGNITION` 在這台是啞的**，見下 |
| **辨識準確度** | ✅ **實測可用**：「前面有什麼」→「前面有什么」，5.5 秒 |

#### 🔴 模型輸出簡體，指令片語是繁體

實機辨識完全正確，系統卻回「我還不會回答這種問題」：

```
D OfflineAsr: 部分結果：前面
D OfflineAsr: 部分結果：前面有什
I OfflineAsr: 辨識完成：「前面有什么」（耗時 5471ms）
I OfflineTts: 快取命中「我還不會回答這種問題⋯」
```

模型是 zh-CN 訓練的，輸出 **什么**；片語寫的是 **什麼**。
這種失敗特別難查 —— 辨識明明是對的，看起來卻像功能壞掉。

已在 `SpokenText.forMatching` 加繁簡摺疊，比對前兩邊都摺。
**方向是「繁 → 簡」**：繁轉簡多半多對一（後/后 → 后）方向明確，
簡轉繁一對多要看上下文，猜錯會製造新的比對失敗。
摺疊逐字進行、長度不變，所以翻譯路徑仍能「用摺疊過的找位置、用原字串取內容」，
使用者要翻譯的內容不會被改成簡體。

#### 🔴 又一個「宣告有、實際沒有」：VOICE_RECOGNITION 音訊來源

用 `MediaRecorder.AudioSource.VOICE_RECOGNITION` 錄音**收到的全是 0**，
而權限、appop、麥克風佔用、全域靜音、行程狀態（TOP）全部正常。
逐一探測每種來源：

```
VOICE_RECOGNITION：0.0000  ← 靜音
MIC：              0.0387
DEFAULT：          0.0227
VOICE_COMMUNICATION：0.0287
CAMCORDER：        0.0439
UNPROCESSED：      0.0086
```

**唯一沒接的來源剛好是最該用的那一個**，而且不報錯、只是靜靜回傳靜音。
已改用 `MIC`。探針保留在 repo 裡：

```bash
adb shell am broadcast -a com.guideglasses.DEBUG --es cmd MIC_TEST
```

音量基準：來源沒接 = 乾淨的 0.0000｜環境底噪 ≈ 0.005｜正常說話 ≈ 0.039。

#### 🔴 `adb install` 回報 Success 但裝的是舊版

追「完全沒有反應」追了很久，最後發現裝置上的 APK 是 **106 MB**，
而本機建置是 288 MB —— 那是這次對話最開始、還沒有任何語音模型的版本。
中間每一次 `adb install -r` 都回報 `Success`。

**所以「新功能好像都不存在」是字面上的真相。**

之後每次安裝都要核對：

```bash
adb shell stat -c '%s' $(adb shell pm path com.guideglasses | sed 's/package://')
```

這是這台裝置上第六次「回報成功但沒生效」（前五次：`bindSecurityService`
不回呼、`startForeground` 被靜默拒絕、`VOICE_RECOGNITION` 回傳靜音、
`pm list features` 假宣告、以及程式裡自己的早退檢查）。

#### 🔴 喇叭與麥克風只隔幾公分：助理會聽到自己

實機 log：

```
01:12:26 播報「我還不會回答這種問題。你可以說「唸給我聽」、「這是誰」⋯」
01:12:31 辨識完成：「这是谁」      ← 播報還沒結束就聽到自己
```

**播報內容本身含有指令詞**，於是同一則回應被觸發第二次，
使用者聽到的是「同一句話講兩遍」。這不是可以之後再修的細節 ——
它會讓助理陷入自問自答。

已修：`SherpaSpeechRecognitionGateway` 接收 `isSpeaking`，
播報期間的音訊整段丟棄並重置辨識串流（不重置的話，前半句真人語音
會跟後半句自己的聲音黏成一句）。丟掉的時間不計入逾時，
否則助理話還沒講完，聆聽就先因為「沒聽到人聲」放棄了。

#### 🔴 沒有台灣腔的中文 TTS 模型

sherpa-onnx 的中文模型**全部是 zh-CN**（aishell3、piper zh_CN、fanchen、
melo、matcha-baker⋯），一個 zh-TW 都沒有。使用者回報「不是台灣腔、很難聽」
是真的，而且**換模型解決不了** —— 這是整個開源生態的缺口，不是選型失誤。

可能的方向（都沒做）：自己用台灣語料微調、找商用 TTS、或接受大陸腔。

觸發方式（眼鏡螢幕 5 秒就睡，`input tap` 點不到按鈕）：

```bash
adb shell am broadcast -a com.guideglasses.DEBUG --es cmd LISTEN
```

---

## 4. 🔴 TTS 綁定失敗

```bash
adb shell settings get secure tts_default_synth
# com.github.jing332.tts_server_android
```

系統上**唯一**的 TTS 引擎是第三方的
[`tts_server_android`](https://github.com/jing332/tts-server-android)
（v1.25.071413，2026-07-03 安裝），而且它已經被設為預設引擎。

### 實際的錯誤

```
E TextToSpeech: System service is not available!
E TextToSpeech: Failed to bind to com.github.jing332.tts_server_android
E TtsAnnouncer: TTS 初始化失敗，status=-1
```

取得方式：

```bash
adb logcat -c && adb shell am force-stop com.guideglasses
adb shell am start -n com.guideglasses/.MainActivity
adb logcat -d | grep -iE "tts|texttospeech"
```

### 排除掉的可能原因

| 假設 | 查核結果 |
|---|---|
| 缺少 `<queries>`（Android 11+ 套件可見性） | ❌ **不是**。系統已自動合併，`dumpsys package com.guideglasses` 顯示 `queriesIntents=[RecognitionService, TTS_SERVICE]` |
| 引擎被停用 | ❌ **不是**。`enabled=0` 是 `COMPONENT_ENABLED_STATE_DEFAULT`（正常啟用），不是 DISABLED |
| 引擎未安裝 | ❌ **不是**。`installed=true`，且宣告了 `SystemTtsService` |

### 目前最可能的原因

`System service is not available!` 來自 Android 框架本身，指向兩種可能：

1. **這個 YodaOS 精簡版缺少完整的 TTS system service**
2. **`tts_server_android` 是代理型 App**，本身不含語音，需要在它的介面內
   設定語音來源（線上 API 或本機引擎）。未設定就無法被綁定

無 root，讀不到它的設定檔（`/data/data/...` permission denied），
**需要在眼鏡上手動開啟該 App 確認**。

---

## 5. 組員早就遇到並繞過了

`AI_Assistant/android/.../FaceRecognitionFragment.kt` 的 `speakOut()`：

```kotlin
if (ttsReady) {
    val speakResult = tts.speak(...)
    if (speakResult == TextToSpeech.ERROR) {
        speakWithMediaPlayer(message)      // 備用
    }
} else {
    speakWithMediaPlayer(message)          // TTS 沒起來就直接走這條
}
```

**他們的 TTS 同樣起不來，所以實際上一律走 `speakWithMediaPlayer`**
（打 Google 翻譯的非公開 TTS 端點）。這就是為什麼他們的 App 在眼鏡上會講話。

`AI_Assistant/python/function/` 的 `stt.py` 與 `tts.py` 都是打 **OpenAI**：

```
錄音 → 上傳 FastAPI → OpenAI Whisper 轉文字
                    → OpenAI TTS 合成 mp3 → 下載 → MediaPlayer 播放
```

> ⚠️ Google 翻譯的 TTS 端點是**非公開 API**，隨時可能停止服務，
> 不應用於正式產品。這一點 `ROADMAP.md` 早已記載。

---

## 6. 眼鏡上已安裝的相關 App

```bash
adb shell pm list packages -3
```

| 套件 | 對應 |
|---|---|
| `com.example.ocr` | Text_Recognition |
| **`com.example.gps`** | ⭐ **有人在測 GPS —— 值得問組員 A10 的答案** |
| `com.example.translate_glasses` / `_phone` | 翻譯 |
| `com.example.rokidglasses` / `_project` | AI_Assistant |
| `com.rokid.facerecognition` | Face_Recognition |
| `com.guideglasses` | **本專案** |
| `com.github.jing332.tts_server_android` | 第三方 TTS 引擎 |

### Rokid / 系統套件

```
com.rokid.os.sprite.assistserver     助理服務
com.rokid.os.sprite.launcher         啟動器
com.rokid.os.sprite.live / snapflow
com.rokid.cxrservice                 CXR 服務
com.rokid.sysconfig
com.qti.pasrservice                  Qualcomm PASR
```

`com.rokid.os.sprite.assistserver` 是 YodaOS 自己的語音堆疊。它**沒有**宣告
標準的 `android.intent.action.TTS_SERVICE`（所以 Android 的 `TextToSpeech`
看不到它），但**有自己的 action** —— 詳見 §11。

---

## 7. 這推翻了什麼

`ARCHITECTURE.md` 與 `DEVELOPER_GUIDE.md` 都寫著：

> 「語音一律本機。Android 原生 TTS 約 50ms，雲端 TTS 要 2–3 秒。
> 以步行速度 1.4 m/s，2 秒延遲的『前方有車』等於車已經到了。」

**這個推理本身沒錯，但它的前提（眼鏡有可用的原生 TTS/STT）在這台硬體上不成立。**

我當初把組員的「伺服器 STT/TTS」換成「Android 原生」，理由是延遲與離線能力 ——
那是基於「眼鏡是標準 Android 12 裝置，標準 API 都可用」的推論。
**實機證明這個推論在語音這一塊是錯的。**

---

## 8. 待決策：語音要怎麼辦

| 方案 | 延遲 | 離線 | 工作量 | 現況 |
|---|---|---|---|---|
| ~~A. 設定 `tts_server_android`~~ | — | — | — | 🔴 **已排除**，見下方查核 |
| ~~B. Sideload 離線 TTS 引擎 APK~~ | — | — | — | 🟡 **大機率也沒用**，見下方「B 的問題」 |
| **C. 伺服器 STT/TTS**（沿用組員做法） | 2–3 秒 | ❌ | 中 | 🟡 能動。需 OpenAI 金鑰；**違反「斷網不能等於失明」** |
| **D. 改用非語音輸入** | — | ✅ | 中 | 🟡 眼鏡實體鍵觸發固定功能，放棄自由語句 |
| ~~E. Glass3 企業版 SDK~~ | — | — | — | 🔴 **已排除**，見 §10 |
| **F. YodaOS Sprite 原生服務** | ? | ? | ? | 🟡 可能可行但需要介面文件，見 §11 |
| **G. 把合成引擎當函式庫嵌進 APK** | 起播 0.5 秒 | ✅ | 中 | ✅ **已實作並在眼鏡上實測會出聲（2026-08-08）** |

### 🔴 一個被忽略的關鍵區別：綁不上 TTS ≠ 不能出聲

上面 A–F 全部預設「眼鏡發不出聲音」，但那是錯的。**眼鏡的音訊輸出本身是好的** ——
§5 已經記載組員的 App 用 `MediaPlayer` 播 mp3 在眼鏡上會講話。
壞掉的只有 Android `TextToSpeech` 這一層框架。

這推出兩件事：

**B 的問題（🔴 已實測證實）**：錯誤是 `System service is not available!`，
那是**框架端**的問題，而任何 TTS 引擎 APK 都得透過同一個框架被綁定。

```bash
adb shell service list | wc -l                        # 204
adb shell service list | grep -c activity             # 2（對照組，指令有效）
adb shell service list | grep -iE "tts|speech|voice"  # 一個都沒有
```

**204 個系統服務裡沒有任何語音相關的。** 這個 YodaOS 精簡版把整層 TTS 框架
拿掉了 —— 所以 sideload 引擎 APK **確定沒用**，不是「大概沒用」。

**方案 G**：把離線合成引擎當成**函式庫**，而不是當成系統 TTS 引擎 ——

```
文字 → VITS (ONNX 推論) → PCM float → AudioTrack → 眼鏡喇叭
```

整條路徑不碰 `TextToSpeech`，也就繞開了壞掉的那一層。
專案本來就有 ONNX Runtime（人臉、YOLO 都在用），增量成本主要是模型體積。

### ✅ 方案 G 已實作並實測（2026-08-08）

- 模組：`guide-glasses/ai/ai-tts-offline`（詳見該模組的 `README.md`）
- 引擎：sherpa-onnx 1.13.4（**static-link 版**，否則 `libonnxruntime.so` 會撞名）
- 模型：中文 `matcha-icefall-zh-baker`（22050Hz）＋ 英文 `vits-piper-en_US-amy`（22050Hz）
- 接法：`FallbackAnnouncer` 候選鏈 —— 手機用系統 TTS，眼鏡自動落到離線引擎
- 代價：APK 從約 106MB → **288MB**

**眼鏡實測（4 核 @2.0GHz，1.8GB RAM）**：

| 指標 | 實測 |
|---|---:|
| 模型載入 | 4.7 秒 |
| 起播延遲 | **0.48 秒** |
| RTF | **1.00** |
| 快取命中的額外開銷 | 73ms |
| 合成輸出峰值 | 0.21（-13.6 dBFS）→ 播放前套 3.5 倍增益 |

**音量**：合成輸出只有 -13.6 dBFS，比系統音效小一截（使用者實際回報過）。
播放前套 3.5 倍增益後，輸出電平從 -21~-30dB 提升到 -7.5~-17dB。
注意眼鏡的 `STREAM_ACCESSIBILITY` 預設只有 8/15，且與媒體音量獨立。

**⚠️ fp16 模型會 SIGABRT**：試過 piper 的 fp16 版，
`OfflineTts_newFromAsset` 當場 abort（原生訊號，攔不住）。這台跑不了 fp16。

音訊確實送到喇叭（`dumpsys media.audio_flinger` 有真實的 dB 訊號軌跡）。

### 換過模型：延遲比音質重要

先用 `vits-piper-zh_CN-xiao_ya-medium-int8`（22050Hz、音質好），
實測 **RTF 2.2、起播 2.3 秒、一句話 10 次 underrun** —— 合成永遠追不上播放，
聽起來斷斷續續。換成 aishell3 後 RTF 降到 1.0、起播 0.48 秒，
代價是取樣率只有 8000Hz（電話音質，仍完全可辨識）。

### 🔴 這顆 CPU 達不到障礙物的 300ms 預算

起播 0.48 秒是硬限制，不是實作問題。因此加了**磁碟快取**：
合成過的句子存成裸 PCM，命中時額外開銷只有 73ms。導盲用語重複性極高，
但**每句話的第一次仍要付合成延遲**。

> ⚠️ 模型授權：aishell3 的資料集授權值得查證；先前的 piper 模型
> 明載 non-commercial（data-baker）。畢專可用，商用前要確認。

> **STT 也走同一條路解決了**（見 §3）—— sherpa-onnx 的 ASR 用同一顆 `.so`，
> 只差一個模型檔。辨識準確度尚待驗證。

### 🔴 方案 A 已排除（2026-08-08 用 uiautomator 逐頁查核）

用 `adb shell uiautomator dump` 一路點進去看，三個地方**全部是空的**：

| 位置 | 狀態 |
|---|---|
| 系統TTS → 配置清單 | 空 |
| 系統TTS → ⋮ → 插件管理 | 空 |
| 新增配置 → 添加本地TTS → TTS引擎下拉選單 | **空**（沒有其他引擎可包裝） |

App 自己的日誌（`日誌` 分頁）從**安裝當天**就寫著：

```
2026-07-03 17:49:50  E  无可用的TTS配置，请检查是否启用。
```

「本地TTS」的作用是**包裝系統上其他的 TTS 引擎**，而這台唯一的引擎就是它自己
→ 清單必然為空。「外掛程式TTS」需要先匯入外掛，插件管理也是空的。

**這不是設定漏了，是這台裝置上這個 App 沒有任何可用的語音來源。**

### 建議順序（2026-08-08 更新）

1. ~~方案 B~~ → 改走**方案 G**，已實作。**先把眼鏡接上驗證它真的會出聲**，
   這一步通過之後 OCR／人臉／障礙物才終於能做端到端測試
2. **STT 接著也走同一條路** —— sherpa-onnx 的 ASR 用的是同一顆 `.so`，
   只差一個模型檔，邊際成本比 TTS 低得多
3. 方案 F（向 Rokid 索取 Sprite 介面文件）降為備案 —— G 若驗證通過就不需要了

> ⚠️ 在語音問題解決之前，**眼鏡上無法做任何端到端測試** ——
> 沒有輸入也沒有輸出。OCR、人臉、翻譯、障礙物的程式碼可能都是對的，
> 但目前無法在眼鏡上驗證。可以先用 `adb logcat` 觀察邏輯是否正確。

> ⚠️ 在語音問題解決之前，**眼鏡上無法做任何端到端測試** ——
> 沒有輸入也沒有輸出。OCR、人臉、翻譯、障礙物的程式碼可能都是對的，
> 但目前無法在眼鏡上驗證。

---

## 9. 🔴 GPS：宣告有，實際沒有（TASKS A10 已解答）

**和 TTS 完全相同的陷阱：API 說有，實作不存在。**

```bash
adb shell pm list features | grep location
# feature:android.hardware.location.gps      ← 宣告有 GPS

adb shell dumpsys location
# Location Providers:
#     passive provider:
#     fused provider:                        ← 只有這兩個，沒有 gps provider
```

| 查核項 | 結果 |
|---|---|
| `pm list features` 宣告 `location.gps` | ✅ 有 |
| 實際註冊的 provider | ❌ **只有 `passive` 與 `fused`** |
| `dumpsys location` 的 GNSS 段落 | ❌ 完全不存在 |
| `/vendor/lib64/hw/` 的 GNSS HAL | ❌ 不存在 |

`fused` provider 是聚合 `gps` + `network` 的，兩個來源都沒有 → **拿不到座標**。

**結論：眼鏡沒有可用的 GPS。** `ARCHITECTURE.md` §5.3 決定的
「手機 companion 提供定位」是對的，現在有實據。
`LocationProvider` 應綁 `PhoneCompanionLocationProvider`。

---

## 10. Rokid Glass3 SDK：存在但這台裝置用不了

官方文件（企業版）：
<https://x-docs.rokid.com/docs/terminal-sdk/api-reference/>

SDK 是**公開可下載**的：

```
https://maven.rokid.com/repository/maven-public/com/rokid/security/glass3.open.sdk/
最新 release: 2.5.1-P    最新版: 2.6.3-P-SNAPSHOT
```

`build.gradle`：

```groovy
implementation('com.rokid.security:glass3.open.sdk:2.5.1-P') { exclude group: "org.slf4j" }
```

### 它提供的服務（`GlassSdk` 的公開方法）

```
getGlassTtsService()               ITtsService          線上 TTS
getGlassOfflineTtsService()        IOfflineTtsService   ★ 離線 TTS
getGlassAsrService()               IAsrService          ★ ASR
getGlassTranslateService()         ITranslateService    翻譯
getGlassAiChatService()            IAiChatService       AI 對話
getGlassOfflineRecService()        IOfflineRecServer    離線辨識
getGlassOfflineFeatureRecService() 離線特徵辨識（可能是人臉）
getGlassMediaService() / DeviceService / NotificationService / FileSystemService ⋯
```

**這幾乎涵蓋本專案從零實作的全部功能。**

### 🔴 但它綁不到

AAR 的 `AndroidManifest.xml`：

```xml
<queries>
    <package android:name="com.rokid.security.system.server" />
</queries>
```

```bash
adb shell pm list packages | grep com.rokid.security
# （無輸出）
```

**這台眼鏡上沒有 `com.rokid.security.system.server`。**
那是**企業版佈建**才會預裝的後端服務。SDK 能下載、能編譯，但
`GlassSdk.bindSecurityService()` 會連不上。

眼鏡上實際有的 Rokid 套件只有：

```
com.rokid.cxrservice          com.rokid.os.sprite.assistserver
com.rokid.facerecognition     com.rokid.os.sprite.launcher
com.rokid.glass.ota           com.rokid.os.sprite.live
com.rokid.sysconfig           com.rokid.os.sprite.snapflow
com.rokid.os.master.screenstream
```

> 💡 **值得問 Rokid**：消費版眼鏡有沒有對應的 SDK 或佈建方式。
> 如果能取得，專案可以大幅簡化。

---

## 11. 🟢 還有一條路：YodaOS Sprite 的原生 TTS

眼鏡上**確實有** Rokid 自己的 TTS 服務，只是不是企業版那套：

```bash
adb shell dumpsys package com.rokid.os.sprite.assistserver | grep -A3 TTS_SERVICE
```

```
com.rokid.os.sprite.assistserver/com.rokid.os.sprite.tts.TtsService
  Action: "com.rokid.os.sprite.tts.TTS_SERVICE"
```

`assistserver` 對外宣告的 action 一覽：

| Action | 可能用途 |
|---|---|
| `com.rokid.os.sprite.tts.TTS_SERVICE` | ★ **語音合成** |
| `com.rokid.os.sprite.assist.MasterAssistService` | 助理主服務 |
| `com.rokid.os.sprite.assist.instruct.InstructService` | 指令（可能是 ASR 入口） |
| `com.rokid.os.sprite.assist.system.SystemFuncService` | 系統功能 |
| `com.rokid.os.sprite.assist.media.SpriteMediaService` | 媒體 |
| `com.rokid.os.sprite.assist.wifi.SpriteWifiService` | Wi-Fi 控制 |
| `com.rokid.os.sprite.js.ai.JsaiService` | JS AI |

**它有自己的 action，代表可以被 bind。** 但公開 SDK 裡**沒有它的 AIDL
介面定義**，所以目前不知道方法簽章。

三個取得方式：

1. **向 Rokid 索取 Sprite 的介面文件**（最正規）
2. 反編譯 `assistserver` 抽出 AIDL（技術可行，法律灰色）
3. 試著用簡單 `Intent` + extra 送文字（成本最低，先試這個）

---

## 12. 組員沒人用過眼鏡端 SDK

| 專案 | Rokid 依賴 |
|---|---|
| `AI_Assistant` | `com.rokid.cxr:client-m:1.0.1-20250812.080117-2` ← **手機端** CXR-M |
| Face / Obstacle / Audio / Text | 僅套件命名用 `com.rokid.*`，**無任何 SDK** |

兩個專案的 `settings.gradle.kts` 都已設好 Rokid maven repo，可直接取用。

---

## 13. ✅ Glass3 SDK 實測結論：確定不能用

**不是推論，是實際跑過。** 加入依賴、寫探針、裝上眼鏡執行：

```
I GlassSdkProbe: 1. 目標套件 com.rokid.security.system.server 是否安裝：false
I GlassSdkProbe: 2. bindSecurityService 已呼叫，等待回呼⋯
I GlassSdkProbe: 3. 5 秒後 GlassSdk.isReady() = false
W GlassSdkProbe: 3. ❌ 結論：這台消費版眼鏡無法使用 Glass3 SDK
```

`bindSecurityService()` **不會拋例外**，只是永遠不回呼 —— 這種靜默失敗
如果沒有 5 秒後的 `isReady()` 檢查就看不出來。

探針與 SDK 依賴測完已移除（不留無用的 350KB 依賴在 APK 裡）。
要重跑就照 §10 的座標重新加回去。

**結案：消費版眼鏡不要再考慮 Glass3 SDK。**

---

## 14. 🔴 相機：又一個「宣告有、實際沒有」

### 症狀

```
W CameraValidator: Camera LENS_FACING_FRONT verification failed
W CameraValidator: java.lang.IllegalArgumentException: No available camera can be found
W CameraX: CameraIdListIncorrectException: Expected camera missing from device.
```

**CameraX 初始化整個失敗 → OCR、人臉、障礙物全都拿不到影像。**

### 原因

```bash
adb shell dumpsys media.camera | grep -E "Number of camera|Facing"
# Number of camera devices: 1
#     Facing: Back

adb shell pm list features | grep camera
# feature:android.hardware.camera.front      ← 假的，實際沒有前鏡頭
```

CameraX 的 `CameraValidator` 照著特徵旗標去驗證前鏡頭，找不到就整個 init 失敗。

### 解法（已修）

`GuideGlassesApplication` 實作 `CameraXConfig.Provider`：

```kotlin
override fun getCameraXConfig(): CameraXConfig =
    CameraXConfig.Builder.fromConfig(Camera2Config.defaultConfig())
        .setAvailableCamerasLimiter(CameraSelector.DEFAULT_BACK_CAMERA)
        .build()
```

修正後 `CameraValidator` 只驗證 `lensFacingInteger: 1`（後鏡頭），例外消失。

---

## 15. 🔴 相機還有第二關：idle UID 會被擋

修好上面那個之後仍然拍不到，log 是：

```
E CameraService: Access Denial: can't use the camera from an idle UID pid=9094, uid=10087
E Camera2CameraImpl: Error observed on open (or opening) camera device 0: ERROR_CAMERA_DISABLED
```

Android **禁止 idle 狀態的 App 使用相機**。而眼鏡的**螢幕逾時只有 5 秒**
（`settings get system screen_off_timeout` → `5000`），App 很快就進入 idle。

### 測試時的解法

```bash
adb shell am set-inactive com.guideglasses false
adb shell svc power stayon true
```

### ⚠️ 這對產品是個真問題

實際使用時，使用者戴著眼鏡、螢幕關閉、App 在背景 —— **相機會被系統擋掉**。
障礙物偵測需要持續用相機，這條路目前走不通。

可能的解法（未實作）：

| 方案 | 說明 |
|---|---|
| **Foreground Service** | 標準做法。App 在前景服務中就不會 idle |
| 加長螢幕逾時 | 治標，且耗電（眼鏡只有 210mAh） |
| 電池最佳化白名單 | 已加（`dumpsys deviceidle whitelist +com.guideglasses`），但**不足以**解除 idle UID 的相機限制 |

---

## 16. ✅ 實測通過的功能（2026-08-08）

用 debug 廣播入口逐一觸發（沒有 STT，只能這樣測）：

```bash
adb shell am set-inactive com.guideglasses false
adb shell svc power stayon true
adb shell am start -n com.guideglasses/.MainActivity
adb shell am broadcast -a com.guideglasses.DEBUG --es cmd <INTENT名稱>
adb logcat -d | grep TtsAnnouncer
```

> TTS 失敗時會把「本來要唸的話」印進 log，所以**聽不到但看得到**。

| 指令 | 結果 | 判定 |
|---|---|---|
| `READINESS_CHECK` | 「還沒完全準備好。人臉資料庫是空的⋯目前離線可用的有：OCR 朗讀、翻譯」 | ✅ 正確 |
| `PREPARE_TRANSLATION` | **「英文語言包下載完成，現在離線也能翻譯」** | ✅ **成功** |
| `SENSOR_TEST` | 「動作感測正常。可以偵測走路。可以追蹤轉向。**沒有電子羅盤**。」 | ✅ 見 §17 |
| `CAMERA_TEST` | **「相機正常。解析度 480 乘 640，影像 22 KB，耗時 930 毫秒」** | ✅ 見 §18 |
| `READ_TEXT` | 「沒有看到文字，請調整角度或靠近一點」 | ✅ 管線完整（鏡頭前無字） |
| `DETECT_OBSTACLES` | 「前面沒有偵測到障礙物」 | ✅ **YOLO ONNX 有載入並推論**（不可用會回不同訊息） |

### 🎉 兩個重要的正面結果

1. **ML Kit 翻譯在沒有 Play Services 的眼鏡上可以下載語言包並運作。**
   當初選 standalone 而非 play-services 版是對的。

2. **YOLOv8 ONNX 在 2GB RAM 的眼鏡上載入並推論成功，沒有 OOM。**

---

## 17. A3 解答：沒有電子羅盤

```
動作感測正常。可以偵測走路。可以追蹤轉向。沒有電子羅盤。
```

| 感測能力 | 有無 |
|---|---|
| 偵測走路（加速度計） | ✅ |
| 追蹤**相對**轉向（陀螺儀） | ✅ |
| **絕對方位（磁力計／電子羅盤）** | ❌ **沒有** |

### 對導航的影響

沒有絕對方位 → **不知道使用者面向哪個方位**。
即使手機提供了 GPS 座標，也算不出「往左轉還是往右轉」——
`Geo.relativeTurn()` 需要 `headingDegrees`，而那個值拿不到。

可能的替代：
- 由**移動軌跡**推算朝向（需要持續移動，靜止時無效）
- 手機的羅盤（但手機在口袋裡，朝向與頭部不同）
- 陀螺儀積分（會漂移，需要定期校正）

**這比「沒有 GPS」更難繞過。** 導航的難度顯著高於原本評估。

---

## 18. A4 解答：相機延遲 930 毫秒

```
相機正常。解析度 480 乘 640，影像 22 KB，耗時 930 毫秒
```

| 項目 | 文件原本估計 | **實機實測** |
|---|---|---|
| 擷取 + 轉檔耗時 | ~145 ms | **930 ms** |
| 解析度 | 640 / 1280（依功能） | **480 × 640** |

**慢了約 6 倍。** 這是所有視覺功能的延遲基線，影響很大：

- 障礙物偵測的延遲預算是 **<300ms**（1.4 m/s 下 = 42cm）
  → **光是擷取就已經超支 3 倍**，還沒算推論
- 2fps 連續偵測 = 每 500ms 一張，而單張擷取要 930ms → **做不到 2fps**

> ⚠️ `ARCHITECTURE.md` 裡所有基於「擷取約 100ms」的延遲推算都要重算。
> 需要進一步量測：是 CameraX 初始化慢（首次），還是每次都這麼慢？

---

## 19. Debug 廣播入口

因為眼鏡上沒有 STT，**說話這條路完全走不通**，加了一個 debug-only 的廣播入口
（`MainActivity.registerDebugTrigger()`，`BuildConfig.DEBUG` 才註冊）：

```bash
adb shell am broadcast -a com.guideglasses.DEBUG --es cmd READ_TEXT
adb shell am broadcast -a com.guideglasses.DEBUG --es cmd TRANSLATE --es target_language ja
```

支援全部 `AssistantIntent`，可帶 `target_language` / `text` / `name` 參數。

**沒有這個入口，眼鏡上除了看 log 之外沒有任何辦法驗證功能。**

---

## 20. 重跑這些檢查

全部指令彙整，任何人都可以重跑：

```bash
adb shell getprop ro.product.model
adb shell pm list packages | grep -E "com.google.android.gms|com.android.vending"
adb shell settings get secure voice_recognition_service
adb shell settings get secure tts_default_synth
adb shell "cmd package query-services --brief -a android.speech.RecognitionService"
adb shell pm list packages -3
adb shell pm list packages | grep com.rokid
```

GPS：

```bash
adb shell pm list features | grep location
adb shell dumpsys location | head -20
```

Rokid Sprite 的服務：

```bash
adb shell dumpsys package com.rokid.os.sprite.assistserver | grep -E "^\s+Action:"
```

> ⚠️ 眼鏡螢幕逾時只有 **5 秒**，用 uiautomator 看畫面前要先
> `adb shell svc power stayon true`，看完記得設回 `false`。

觸發 TTS 並看錯誤：

```bash
adb logcat -c && adb shell am force-stop com.guideglasses && adb shell am start -n com.guideglasses/.MainActivity && sleep 5 && adb logcat -d | grep -iE "tts|texttospeech"
```


---

## 21. ✅ App 退到背景就被殺 —— 已解決，但需要一次性佈建

**這曾是最根本的阻塞。已用 Foreground Service 解決，但有一個裝置層級的前提。**

實測：觸發一則播報後把 Activity 切到背景，2.4 秒後 ——

```
08-08 18:28:04.033 I AssistantVM: debugDispatch → READINESS_CHECK
08-08 18:28:06.467 I ActivityManager: Killing 12242:com.guideglasses/u0a87 (adj 900): cached #1
```

`adj 900` = `CACHED_APP`，也就是「使用者看不到、可以隨時回收」。
播報講到一半整個行程直接消失。

### 為什麼這比想像中嚴重

| 情境 | 結果 |
|---|---|
| 使用者戴著眼鏡走路，螢幕關閉 | **App 被殺，什麼功能都沒有** |
| 障礙物偵測 | 早就知道會被擋（idle UID，§15），現在連行程都留不住 |
| 語音播報 | **同樣活不下來** —— 先前以為只有相機受影響 |

### 這解釋了先前的測試假象

早期測試會成功，只是因為 `MainActivity` 剛好在前景。
一旦 launcher 或其他 App 跳到前景（眼鏡的 launcher 會自動輪播開啟其他 App），
我們的行程就沒了。**在眼鏡上測試時，每次觸發前都要先把 Activity 拉回前景：**

```bash
adb shell am start -n com.guideglasses/.MainActivity && sleep 1
adb shell am broadcast -a com.guideglasses.DEBUG --es cmd SENSOR_TEST
```

### 🔴 解法有個陷阱：YodaOS 預設把每個 App 都背景限制

先做了 `GuideGlassesForegroundService`，log 顯示 `startForeground()` 成功 ——
**但那是假的**：

```
W ActivityManager: Service.startForeground() not allowed due to bg restriction:
                   service com.guideglasses/.GuideGlassesForegroundService
```

系統**靜默拒絕**了：不丟例外、不回傳值。行程仍然是 `oom adj 905`（cached），
`dumpsys activity services` 裡也沒有 `isForeground`。
這是這台裝置反覆出現的模式，跟 `bindSecurityService` 不回呼、
`pm list features` 假宣告完全同一類。

原因：

```bash
adb shell cmd appops get com.guideglasses RUN_ANY_IN_BACKGROUND
# RUN_ANY_IN_BACKGROUND: ignore

# 對照組 —— 不是只有我們：
adb shell cmd appops get com.example.ocr RUN_ANY_IN_BACKGROUND          # ignore
adb shell cmd appops get com.google.android.apps.maps RUN_ANY_IN_BACKGROUND  # ignore
```

**YodaOS 預設把每一個 App 都設成背景限制，連 Google Maps 也是。**
電池最佳化白名單（`deviceidle whitelist`，本專案早就在裡面）**解不了這個** ——
那是另一層限制。

### ✅ 佈建指令（每台眼鏡執行一次）

```bash
adb shell cmd appops set com.guideglasses RUN_ANY_IN_BACKGROUND allow
```

執行後實測：

| 項目 | 解除前 | 解除後 |
|---|---|---|
| `oom adj` | 905（cached） | **200（fg-service）** |
| `isForeground` | 無 | **true** |
| 背景 40 秒 | 被殺 | **存活** |
| 背景開相機 | `Access Denial: idle UID` | **成功**（480×640、1476ms） |
| 背景播報 | 行程消失 | **正常** |

> ⚠️ **2026-10-16 更正**：不是「每台執行一次」就好 —— 每次安裝與每次開機都會被改回 `ignore`，見 §23.1。

### 程式端已主動查證

`startForeground()` 不丟例外不代表成功，所以服務啟動後用
`getRunningServices` 查自己有沒有 `foreground` 旗標，被擋時會在 log 印出

```
E GuideService: 🔴 前景服務被系統擋下（背景限制=true）。螢幕關閉後 App 會被回收⋯
```

而不是謊報成功。

> ⚠️ **產品化的待解問題**：這條指令要靠 adb。量產時需要 Device Owner
> 或 MDM 佈建（`TASKS.md` A13）。使用者自己在設定裡關掉背景限制，
> 對全盲使用者不現實。

---

## 22. 音訊：怎麼在沒有耳朵的情況下確認有沒有出聲

眼鏡戴在頭上，遠端開發時聽不到。兩個客觀確認方式：

```bash
# 1. AudioFlinger 的輸出訊號軌跡
adb shell dumpsys media.audio_flinger | sed -n '/AudioOut_D/,/^$/p' | grep -A20 Master
#   -86.8 -81.4 -56.6 -44.5 -40.8 ⋯  ← 有起伏的 dB 數列 = 真的有語音訊號
#   沒有數列或全部低於 -100          = 沒有輸出

# 2. 無障礙串流的音量（跟媒體音量是分開的！）
adb shell dumpsys audio | grep -A6 "^- STREAM_ACCESSIBILITY"
```

⚠️ **眼鏡上 `STREAM_ACCESSIBILITY` 預設只有 8/15**，而我們的播報走的正是這條
（`USAGE_ASSISTANCE_ACCESSIBILITY`）。聽起來很小聲時先查這個。
Android 的音量鍵只調「當下正在播的那條串流」，所以**必須在播放期間按**：

```bash
adb shell am broadcast -a com.guideglasses.DEBUG --es cmd SENSOR_TEST
sleep 2 && for i in $(seq 1 10); do adb shell input keyevent KEYCODE_VOLUME_UP; done
```

---

## 23. 2026-10 連網版實測補充（Cloudflare 版、AWS 版）

### 23.1 🔴 背景限制會被改回去：每次安裝、每次開機

§21 的佈建指令**不是一次就好**：

- 安裝 App（`adb install -r`、Android Studio 的 Run 都算）**約 11 秒後**，YodaOS 會把
  `RUN_ANY_IN_BACKGROUND` 改回 `ignore`。剛裝完馬上查會看到 `allow`，那是假象。
- **重開機後也一樣**，所有版本都被改回 `ignore`。
- 被改回之後，前景服務會被降級（`dumpsys activity services` 顯示 `isForeground=false`），
  螢幕一暗 App 就可能被回收，語音指令跟著失效。

裝完等 15 秒、每次開機後都要再執行一次：

```bash
for p in com.guideglasses.cloudflare com.guideglasses.aws; do adb shell cmd appops set $p RUN_ANY_IN_BACKGROUND allow; adb shell cmd appops get $p RUN_ANY_IN_BACKGROUND; done
```

印出 `No operations. Default mode: allow` 就是生效了。

### 23.2 眼鏡上的 `com.guideglasses` 已經不是 `backup/edge-v1-local-only/`

| | 眼鏡上現在裝的 | `backup/edge-v1-local-only/`（tag `v1-local-only`） |
|---|---|---|
| 名稱 | 導盲眼鏡_0924 | 導盲眼鏡 |
| 來源 | 組員的 portable 專案（2026-09-24） | `backup/apk/` 有備份 |
| 大小 | 229,331,115 bytes | 253,272,539 bytes |
| 簽章（SHA-256 前 16 碼） | `e911c14f5f43bcf8` | `d10c45490bfd2335`（這台電腦重建 `backup/edge-v1-local-only/` 則是 `e911c14f…`） |
| 語音指令 | 被兩行 `return` 關掉 | 正常 |

0924 版的 log 寫「喚醒詞監聽暫時停用：這台裝置跑這個模型會讓原生引擎當機」。真正原因是當時
portable 裡沒有 KWS 模型檔，sherpa-onnx 在原生層 abort，被誤判成裝置不相容；同一副眼鏡上
Cloudflare 版、AWS 版的語音指令都正常。2026-10-16 決定保留 0924 版與它的名稱。

### 23.3 手機直連：眼鏡要連「跑 companion 那支手機」的熱點才會生效

眼鏡把**預設閘道**當成手機（`PhoneHotspotAddress.gatewayHost()`）。測試用的手機開不了熱點時，
眼鏡和手機都連在另一支手機的熱點底下，閘道不是跑 companion 的那支 → 直連找不到，
自動改走後端（log：`定位來源：經由後端`）。

實測走後端也能用：取得定位約 1–2 秒，手機位置約 7–15 秒更新一次（室內網路定位，精確度約 100 公尺）。
2026-10-16 決定維持走後端，不改程式。

### 23.4 LLM 把聽不清楚的話猜成「查公車」（已修提示詞）

眼鏡會把每句話記進對話歷史，但「查公車」這類工具只記使用者說的話、不記結果。歷史裡有搭公車的
請求時，語音辨識聽錯的句子會被判斷成 `navigate_to`／`plan_bus_route`，又去查一次公車。

用同一份提示詞直接問 gpt-4o-mini（帶著搭公車的歷史，各 3 次）：

| 句子 | 修正前 | 修正後（`remote/app/llm.py` 加兩條規則與範例） |
|---|---|---|
| 「天字說話」（聽錯） | 0/3（3 次都變導航） | 3/3（請使用者再說一次） |
| 「今天氣如何」 | 1/3 | 3/3 |
| 「查公車路線」「帶我去中正紀念堂」「前面有什麼」 | 3/3 | 3/3（不受影響） |

Cloudflare 版、AWS 版都已在眼鏡上驗證。當時還沒修的兩個相關問題，2026-10-21 已修，見 §23.6：

1. 說「我要說話」開始聆聽後，說「停止播報」不會執行。
2. 開始聆聽時只清掉 `NAVIGATION` 以下的播報；`USER_RESPONSE` 等級（例如公車方案）會繼續播，
   語音辨識會收到眼鏡自己的聲音（實測聽了 15.8 秒，得到「天字說話」）。

### 23.5 開了「持續偵測前方」之後不出聲：三個原因（已修）

2026-10-21 在眼鏡上（CF 版、AWS 版）逐一查到三個原因。第二個影響最大，而且不只持續偵測，整支 App 都會沒聲音。

#### 23.5.1 單張拍照把持續偵測的相機串流拆掉

**現象**：開著持續偵測時，只要用過一次會拍照的指令（前面有什麼、這是誰、唸給我聽、確認公車、測試相機），
持續偵測就再也收不到畫面。

**原因**：`CameraXFrameSource.frames()` 綁定相機前先呼叫 `provider.unbindAll()`。單張拍照也走 `frames()`，
所以會把持續偵測的串流一起拆掉，而持續偵測那邊收不到任何通知。實機紀錄：開持續偵測 → 問「前面有什麼」→
相機最後停在 `INITIALIZED`，`dumpsys media.camera` 顯示 `Device 0 is closed`。

**修正**：

1. 拿掉 `unbindAll()`。每條 `frames()` 本來就有自己的 `LifecycleOwner`，CameraX 會讓最新啟動的那個暫時接手相機，
   它結束後自動把相機還給前一個。單張拍照仍用自己的解析度（唸字、公車用 1280），拍完持續偵測自己接回去，中間中斷約 1–2 秒。
2. 持續偵測的串流如果不是使用者叫停而自己結束，會播「注意前方的功能中斷了，需要的話請重新開啟」。
   （只有相機出錯或缺少模型才會走到這裡，實機沒有測到。）

修正後實測（CF 版、AWS 版都測過）：

| 步驟 | 相機 | App CPU |
|---|---|---|
| 開持續偵測 | 開著 | 約 210–300% |
| 問「前面有什麼」（回答「正前方，導盲磚」） | 開著（暫時接手 → 交還） | 約 210–300% |
| 再問一次（只測 CF 版） | 開著 | 約 210% |
| 關螢幕 15–20 秒 | 開著 | 約 210% |
| 關掉持續偵測 | 關閉（`INITIALIZED`） | — |

CPU 一直在 200% 以上，表示每秒 2 張的推論持續在跑。

#### 23.5.2 🔴 危險警示插話之後，整支 App 再也沒有聲音

**現象**：開持續偵測後，畫面上的對話紀錄一直有新的播報（「正前方，就在眼前，機車」），喇叭卻完全沒聲音，
重開 App 才恢復。實機上的觸發點是：最高級（`CRITICAL`）的危險警示打斷了還在播的「開始注意前方」。

**原因**：`SherpaOfflineTtsAnnouncer` 用一個共用的 `cancelled` 旗標叫停播報。打斷時 `AnnouncementManager`
先 `stop()`（旗標設成 true、暫停並清空音軌），緊接著 `speak()` 下一則，又把旗標設回 false。
舊的那則每 20ms 才看一次旗標，看不到 true，就一直等那條已經被暫停的音軌播完 —— 永遠等不到。
播報只有一條執行緒，後面的播報全部排在它後面。

查證方式：`run-as` 讀 `/proc/<pid>/task/*/status`，`offline-tts` 執行緒 5 秒醒來 247 次（＝每 20ms 一次的等待迴圈），
正常閒置時是 0 次。

**修正**（`ai/ai-tts-offline/.../SherpaOfflineTtsAnnouncer.kt`）：

1. 改成編號：每次 `stop()` 把編號加一，每則播報在 `speak()` 時記下當下的編號，看到編號變了就自己結束；
   下一則不會再把舊的那則「復活」。還在排隊就被打斷的播報直接略過，不再唸過時的話。
2. 等播完的迴圈加保險：播放位置超過 1 秒沒前進就放棄等待並記 log（`音軌停在…`），防止音軌被暫停或音訊路徑被切換時卡死。
3. 被打斷的那則不再把「正在播報」設回 false（打斷它的下一則已經設成 true），語音辨識的靜音判斷才會正確。

修正後實測（CF 版）：開持續偵測，60 秒內每 3 秒送一次「測試感測器」。感測器那句一直被危險警示中途打斷
（每次都要重新合成，表示從沒完整播完而存進快取），但之後的警示照樣有聲音，20 句都有出聲（被打斷的只播到一半），最後的「好，停止注意前方」
也有播出，`offline-tts` 回到閒置（5 秒 0 次），沒有任何 `音軌停在` 警告。AWS 版同樣的開關與連續播報測試也正常。

`backup/edge-v1-local-only/` 有同一份 TTS 程式與 `unbindAll()`，但端側版已凍結，沒有修改。

#### 23.5.3 眼鏡聽到自己的播報又觸發指令；改用「關閉持續偵測」

指令偵測在播報時也一直開著（才能隨時喊停），所以眼鏡會聽到自己的聲音。實機紀錄 13:52:58：沒有人說話，
眼鏡播「開始持續偵測前方，有危險我會提醒你」時，自己又偵測到一次「持續偵測前方」。

以前「持續偵測前方」是開關切換，這等於說完「開始」就可能被自己關掉。修正：

- 新增指令「關閉持續偵測」（`keywords.txt`、`VoiceCommand`、新的 `STOP_WATCH_OBSTACLES`）。
  說「我要說話」之後也可以說關閉／關掉／停止／取消／結束持續偵測，這條規則排在「停止播報」前面，
  不然「停止」「取消」只會停掉正在講的話。
- 「持續偵測前方」改成只負責開；已經開著時回「已經在注意前方了」，不會關掉。
- 持續偵測的回話全部不提「持續偵測」，改說「注意前方」：開始注意前方／已經在注意前方了／停止注意前方／目前沒有在注意前方。
- 「停止播報」只停掉正在講的話，不會關掉持續偵測。

其他功能的播報裡還有完整的指令詞，暫時沒改：「正在測試相機」「正在同步人臉」「請先說「查公車路線」」
「上車前可以說「確認公車」」，以及聽不懂時的「你可以說「唸給我聽」、「這是誰」、「翻成英文」」。

#### 容易誤會成同一個問題的兩件事

- **沒有危險就不出聲是設計**：只有 5 公尺內出現車、人、機車等危險才會播報，同一個東西 5 秒內只講一次。
  導盲磚、斑馬線在正前方時不講，偏到左右才提醒。2026-10-21 決定維持安靜，不加定時的「前方安全」。
  （同一天在室內桌前，YOLO 一直把桌前的東西誤判成「就在眼前」的機車或行人。）
- **關螢幕後還會繼續偵測**，但前提是背景限制是 `allow`（見 §23.1，每次安裝和開機後都要重設）。
  持續偵測目前綁在 `AssistantViewModel`，`MainActivity` 被銷毀時會一起停；搬進前景服務還沒做。

查證方式：

```bash
adb shell am broadcast -a com.guideglasses.cloudflare.DEBUG --es cmd WATCH_OBSTACLES
adb shell am broadcast -a com.guideglasses.cloudflare.DEBUG --es cmd DETECT_OBSTACLES
adb shell am broadcast -a com.guideglasses.cloudflare.DEBUG --es cmd STOP_WATCH_OBSTACLES
adb shell dumpsys media.camera | grep "Client Package Name"   # 拍完還看得到 App = 持續偵測還在
adb shell top -b -n 2 -d 3 -p $(adb shell pidof com.guideglasses.cloudflare)
adb logcat -s OfflineTts WakeWord   # 每一句有沒有真的播出來、有沒有自己觸發指令
```

### 23.6 「我要說話」之後一直「聽不懂，請再說一次」（已修）

**實機紀錄**（2026-10-21，CF 版，持續偵測開著）：

```
14:44:38 我要說話 → 開始聆聽
14:44:40 🔊「正前方，就在眼前，行人」      ← 使用者說話時眼鏡也在講
14:44:41   部分結果：以持續
14:44:41   [WakeWord] 偵測到「關閉持續偵測」 ← 聽對了，但被丟掉
14:44:45 🔊「正前方，就在眼前，行人」
14:44:46   [WakeWord] 偵測到「關閉持續偵測」
14:44:47 辨識完成：「政策」
14:44:54 🔊「聽不懂，請再說一次。」
```

之後幾次辨識結果是「政策前方」「錯」「一下」，有一次聆聽拖了 28 秒（播報的時間不算進逾時）。

**原因**：

1. 開始聆聽時只清掉 `NAVIGATION` 以下的播報，危險警示和新的播報照樣講。語音辨識在播報的那幾秒會把聲音整段丟掉並重置
   （不然會聽到自己），所以使用者的話被切成好幾段，只剩最後一小段。持續偵測開著時大約每 3–5 秒一句，幾乎每句都被切斷。
2. 指令偵測（`SherpaWakeWordDetector`）是常駐的同一條錄音，取消收集者並不會停掉它 —— 聆聽中照樣聽得到「關閉持續偵測」
   「停止播報」，只是沒有人收，事件被丟掉。

**修正**：

- `AnnouncementManager.pauseForListening()`：說「我要說話」時立刻停掉正在講的話（不論等級）並清空佇列，聆聽期間新的播報
  **一律丟掉、不補播，連危險警示也是**（2026-10-21 決定：聽清楚使用者優先；事後再講的危險與方向也已經過時）。
  辨識完、失敗或取消時 `resumeAfterListening()`，問題的回答照常播出。
- 聆聽中不再取消指令偵測的收集者；聽到「停止播報」「不要說了」「關閉持續偵測」就結束聆聽並執行，其他固定指令不理
  （使用者自由講話時句子裡可能剛好有指令詞）。

**實測**（CF 版、AWS 版，持續偵測開著，用 `LISTEN` 廣播觸發聆聽）：開始聆聽的瞬間，正在播的「左前方，2 公尺，行人」
被切掉（音長 2519ms，只播了 589ms）；聆聽的 8 秒內沒有任何播報，畫面紀錄裡排進來的「正前方，就在眼前，機車」沒有播出；
聽完後正常播「我沒有聽到聲音，請再說一次」。實際說話的辨識率與聆聽中的停止指令要靠真人說話驗證。

### 23.7 「停止導航」停不了、LLM 把錯字當成要導航；導航和持續偵測同時用（已修）

**實機紀錄**（2026-10-21，CF 版）：

```
15:05:04 我要說話 →「我想去台北一零一」→ 查公車 → 開始步行導航
15:05:57 我要說話 →「聽指導航」          ← 「停止」被聽成「聽指」
15:06:01 🔊「正在查詢公車路線」          ← LLM 又查了一次公車
15:03:52 辨識完成：「前面有死麼」 → 🔊「抱歉，我聽不懂，能再說一次嗎？」（LLM 回的）
```

**原因**：

1. 「停止導航」不是固定指令，直接說時指令偵測不認得；只能說「停止播報」（會連播報一起停）。
2. 辨識成「聽指導航」後本地比對不到，送給 LLM。LLM 沒有「停止導航」的工具，看到「導航」就再導航一次。
3. 對話紀錄會記下每一句已經執行的指令（本地比對到的、LLM 呼叫工具的），但後面沒有結果。LLM 看到
   「我想去台北一零一」後面沒有回應，就以為還沒處理。§23.4 加的「聽起來沒意義就請使用者再說一次」又太嚴格，
   連「前面有死麼」這種一猜就懂的也放棄。

**修正**：

- 新增指令「停止導航」（`keywords.txt`、`VoiceCommand`、新的 `STOP_NAVIGATION`，LLM 工具名稱 `stop_navigation`）。
  「我要說話」之後也接受停止／結束／取消／關閉／不要導航，以及「聽指導航」；聆聽中說也會執行。
  只停步行導航（並清掉還沒講的轉彎指示），持續偵測照樣開著；回話「好，導航結束」不含指令詞。
- `remote/app/llm.py`：先想這句唸起來像不像某個工具的說法，像就照做（「前面有死麼」「前面有<unk>」→ detect_obstacles、
  「聽指導航」→ stop_navigation）；真的猜不出來才請使用者再說一次；要停止導航時絕不重查路線。
- `IntentRouter`：對話紀錄只留「一問一答」的閒聊，已經執行的指令不再記入。
- 步行導航的轉彎指示改成可續播：被危險警示打斷，警示講完會接著重講。

**LLM 實測**（gpt-4o-mini，每句 3 次，對話紀錄照實機 15:03–15:05 重建）：

| 設定 | 結果 |
|---|---|
| 舊提示詞＋舊紀錄 | 「聽指導航」0/3（都重查公車） |
| 新提示詞＋舊紀錄 | 錯字指令都對了，但「今天天氣如何」「天字說話」0/3（都變成導航） |
| 紀錄裡加「已執行」標記 | LLM 開始模仿標記的格式回話，不採用 |
| **新提示詞＋紀錄不含已執行的指令** | **33/33**（11 句：錯字指令、停止導航、閒聊、聽不懂、導航、查公車） |

**眼鏡實測**（CF 版）：開持續偵測 → 文字送「我想去台北一零一」→ 查到公車並開始導航，導航指示與危險警示交錯播出，
相機一直開著；轉彎指示「往延平南路的方向走，約 39 公尺」每次被「就在眼前，行人」打斷後都會重講。
送「聽指導航」→ 導航停止（之後沒有轉彎指示），持續偵測照樣開著；接著送「今天天氣如何」→ LLM 正常回答，沒有再導航。
AWS 後端已在 2026-11-04 隨 §23.8 一起部署。

**同時發現、還沒修**：在室內桌前，持續偵測大約每 3 秒誤報一次「就在眼前，行人」（鏡頭大概對著人）。
危險警示（`CRITICAL`）同等級不能互相打斷，只能排隊，所以會堆成一串，關掉持續偵測後還繼續播了約 20 秒。
使用者的回答（「好，導航結束」）被警示打斷後也不會重講。

### 23.8 助理的記憶與即時資訊（2026-11-04）

把 `test_llm.py`（LangChain 原型）的功能併進 `/route`。沒有直接用 LangChain：`langchain-openai` 1.x 跟專案固定的
`openai==1.58.1` 裝不起來（要升到 3.45.0），AWS 打包也放不下；而且 LangChain 的 agent 會自己把工具執行完，
但偵測前方、導航這些工具要回到眼鏡上做。改成在 `llm.route_utterance` 用 OpenAI SDK 跑工具迴圈，設計見 `remote/README.md`。

**實測踩到的事**：

1. **模型會假裝記住了**。提示詞裡寫了回覆範例「好，我記住你住在板橋」，有對話紀錄時 gpt-4o-mini 直接照抄、
   根本不呼叫工具（「我叫小明」0/5，記憶檔是空的）。把「要複述」的指示移到工具**執行完的結果**裡，並明講
   不呼叫就等於沒記住，之後 30/30。判斷記憶有沒有成功，要看記憶檔，不能看回覆。
2. **`ddgs` 的新聞不能用**。帶 `timelimit` 不管什麼值都回 `No results found`；不帶的話「今天的新聞」拿到一到三週前的舊聞，
   「颱風最新消息」把 10/23 的颱風在 11/4 講成現在的事。改用 Google 新聞 RSS：當天的新聞、0.2–0.6 秒、免金鑰、不用裝套件，
   AWS 版也能用。每則直接標「今天／昨天／N 天前」，不讓模型自己比日期。
3. **「唸起來像」的規則太鬆**，「天字說話」被猜成停止導航。加上「大部分的字要同音或近音」後恢復。
4. **只看工具選對會漏掉問題**。上面 2 的修改曾讓工具選擇 78/78，但新聞其實全部查不到。要連回覆內容一起看。
5. Windows 上暫存路徑太長時，`lxml`、`xxhash` 這類原生套件會載入失敗（`DLL load failed`），要裝在短路徑才測得準。

6. **對話紀錄要有每個功能的結果**。§23.7 為了不讓 LLM 誤判，讓紀錄只留閒聊，結果實測「我前面這個人是誰」之後問
   「我上一個問題是甚麼」，回答的是更早的「今天股市情況如何」。改成結果播出來時把「指令＋播報的結果」一起記：
   有結果在後面，LLM 就不會以為還沒處理（§23.7 失敗的是假的「已執行」標記，它會模仿那個格式），
   「剛剛那個人是誰」「剛才那張紙寫什麼」也答得出來。危險警示、導航提示、過程提示不記。
   「我上一個問題是什麼」是事實不是判斷，交給模型實測會隨機答成更早的句子，同一句再問還會照抄上次的答案，
   所以整句符合時由後端直接回答，不問 LLM；這類問答也不送給 LLM。
7. **舊的偵測結果不能講成現在**。紀錄裡有偵測結果之後，「機車在哪邊」模型用舊紀錄回答，「機車還在嗎」甚至編出
   「機車已經不在了」（根本沒看）。提示詞的安全底線加上：紀錄裡的偵測、認人結果都是當時的，問周圍的事只要沒明講
   「剛剛」，一律重新偵測，不能憑紀錄說不在了。
8. 「停止持續偵測」常被聽成「聽自持續偵測」「停滯持續偵測」，因為含「持續偵測」被當成要開啟，
   回「已經在注意前方了」而關不掉。這些誤聽已加進關閉的說法。

**LLM 實測**（gpt-4o-mini，真的天氣與搜尋，每句 3 次）：26 句工具選擇 78/78，最慢 5.3 秒；
記憶 6 句各 5 次，看記憶檔的實際內容 30/30。包含 §23.7 的舊指令，沒有退步。

**走真的 Cloudflare 通道**（App 的請求格式，連續對話）：現在幾點 → 記住名字 → 問名字 → 記憶檔有寫入 → 新聞 →
導航交給眼鏡 → 忘掉 → 記憶檔清空，全部正確，每句 1.1–2.8 秒。

**部署到 AWS**（2026-11-04）：Lambda 更新成最新版，打包解壓後 236 MB。DB 不用改結構：長期記憶是 `guideglasses-location`
表裡 `assistant-facts` 這一筆，第一次記住東西才會建立。走真的 Lambda 網址實測，記住後 DynamoDB 有資料、「忘掉」後清空，
新聞、導航交回眼鏡、「我上一個問題」都正確，每句約 1–3 秒；眼鏡的 AWS 版用手機位置查天氣也正確。
AWS 版沒有網頁搜尋，問營業時間會回答查不到。

**還沒實測**：用語音測「機車還在嗎」這類重新偵測的安全規則，以及「停止持續偵測」的誤聽修正。

### 23.9 其他

- 眼鏡時間比電腦快約 15 分鐘，`auto_time=1` 也沒有校正回來；目前不影響 HTTPS。
- `RemoteLlmIntentGateway` 把所有連線錯誤（找不到主機、連線 3 秒／讀取 8 秒逾時、任何 `IOException`）
  都當成「目前沒有網路」，而且不記錄真正的錯誤。聽到這句先隔幾秒再試一次。
