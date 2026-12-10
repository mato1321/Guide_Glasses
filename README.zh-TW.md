# Guide Glasses — AI 導盲眼鏡

[English](README.md) | **繁體中文**

Guide Glasses 把 **Rokid 智慧眼鏡**變成視障者的語音助理。
使用者戴上眼鏡後，不需要看螢幕，也不需要按任何按鈕，只要用說的，
眼鏡就會告訴他前方有什麼、眼前的人是誰、招牌寫什麼，並一路帶他搭上正確的公車。

> 雲端負責「想得更好」，眼鏡負責「讓人安全」。
> 障礙物偵測、人臉辨識、文字朗讀與語音都**在眼鏡上離線執行**；
> 只有需要即時資料或 LLM 的功能（公車路線、到站時間、自由發問）才會上網。

---

## 三個版本

| 版本 | 眼鏡 App | 手機 App | 後端 | 使用時要開著 | 狀態 |
|---|---|---|---|---|---|
| **端側版（地端）** | `backup/edge-v1-local-only/`，「導盲眼鏡」 | 無 | 無 | 只有眼鏡 | 凍結，保留作為對照 |
| **Cloudflare 版** | `local/`，「導盲眼鏡 CF」 | 「導盲定位 CF」 | 家中電腦上的 FastAPI ＋ Cloudflare 通道 | 電腦、後端、通道 | **主力版本，已實測** |
| **AWS 版** | `local/`，「導盲眼鏡 AWS」 | 「導盲定位 AWS」 | AWS Lambda ＋ Function URL ＋ DynamoDB | AWS Academy Learner Lab | **已部署並在眼鏡上實測** |

- 三個版本的**離線功能完全相同**，差別只在需要網路的那一半由誰處理。
- Cloudflare 版與 AWS 版的 App 是**同一份程式**（Gradle productFlavors），後端也是**同一份程式**。
- 三個版本可以同時裝在同一副眼鏡上；打開哪一版，哪一版就接管相機與麥克風，其他版本自動讓出來。

## 特點

- **全語音操作，畫面上沒有按鈕**：20 句語音指令直接說就能用，不需要喚醒詞；想自由發問就說「我要說話」，或點一下觸控板。
- **安全功能不需要網路**：障礙物偵測（YOLOv8）、人臉辨識、文字辨識、翻譯、語音辨識與語音合成，全部在眼鏡上執行。
- **完整的公車出行流程**：規劃最快的公車 → 語音一步步帶路到上車站 → 公車進站時對準車頭，核對路線號碼。
- **手機就是 GPS**：眼鏡本身沒有 GPS。眼鏡連在手機的熱點上時，直接向手機要位置；問不到才經由後端拿手機上傳的位置。
- **自然語言助理**：LLM 聽得懂「帶我去中正紀念堂」這類說法，還會修正語音辨識聽錯的台灣地名；聽不清楚的句子會請使用者再說一次。
- **為真實裝置打造**：播報音量永遠開到最大，被調小也會馬上拉回；Cloudflare 通道重開、網址變了，也不必重新建置 App。
- **重視隱私與安全**：人臉特徵只存在眼鏡上，並以 Android Keystore 保管的 AES-GCM 金鑰加密；後端沒有金鑰一律拒絕（fail-closed）；金鑰、人臉照片與定位資料都不進版控。連網版問 LLM 時會一起送出對話紀錄，裡面可能有認出的名字和讀到的文字，見〈已知限制〉。

## 功能一覽

直接說就好，不需要喚醒詞。

| 功能 | 怎麼說 | 需要網路 |
|---|---|---|
| 停止播報（導航也一起停；持續偵測要另外關） | 停止播報／不要說了 | 否 |
| 偵測障礙物（一次） | 前面有什麼 | 否 |
| 持續偵測前方（開／關） | 持續偵測前方／關閉持續偵測 | 否 |
| 停止導航（持續偵測不受影響） | 停止導航 | 否 |
| 認人 | 這是誰／這個人是誰／前面有沒有人 | 否 |
| 讀字、讀招牌 | 上面寫什麼／唸給我聽／這是哪裡／下一段 | 否 |
| 翻譯剛讀到的字 | 翻成英文 | 否（語言包需先下載一次） |
| 查公車（預設目的地） | 查公車路線 | 是 |
| 核對進站的公車 | 確認公車 | 是 |
| 檢查狀態 | 出門前檢查 | 否 |
| 同步已登錄的人臉 | 同步人臉 | 要連到人臉註冊工具 |
| 相機自我檢測 | 測試相機 | 否 |
| 自由發問、查天氣與新聞、請助理記住事情、說出目的地 | 我要說話 → 嗶一聲 → 說內容 | 是 |

說「我要說話」、聽到嗶聲之後，還可以說：

| 說法 | 做什麼 |
|---|---|
| 帶我去○○ | 用 LLM 抽出目的地，查到○○的公車並開始導航 |
| 準備翻譯 | 先下載英文語言包，之後離線也能翻譯 |
| 再說一次／上一段 | 重複剛才的播報／回到上一段文字 |
| 翻成日文 | 翻譯成其他語言 |
| 今天要帶傘嗎／台中明天會下雨嗎 | 查天氣，沒講地點就用手機的位置 |
| 今天有什麼新聞／颱風最新消息 | 查最近一週的新聞，會講是幾天前的消息 |
| 台北101幾點開門 | 上網查資料（Cloudflare 版） |
| 我叫小明／我住在板橋 | 長期記住，重開之後還記得；用「你」複述一次，聽錯了才聽得出來 |
| 你記得我什麼／把我住哪忘掉 | 講出記住的事／刪掉記住的事 |
| 測試感測器 | 動作感測自我檢測 |
| 任何問題 | 交給 LLM 簡短回答 |

**範例：搭公車**

1. 說「我要說話」，聽到嗶一聲後說「**帶我去○○**」；或直接說「查公車路線」，前往預設目的地。
2. 眼鏡播報要搭幾路、在哪一站上車、下一班多久後到。
3. **自動開始步行導航**，用語音一步步帶到上車站。
4. 公車進站時面向車頭，說「確認公車」，眼鏡會讀出 LED 看板上的路線號碼，告訴你相不相符。
5. 說「停止導航」結束導航（「停止播報」也會停）。導航時可以同時開著持續偵測。

## 系統架構

### 端側版：一句話從聽到到說出，全在眼鏡上

這條流程也是 Cloudflare 版與 AWS 版的眼鏡端，那兩版只是在「指令路由」多了一條通往後端的路。

```mermaid
flowchart LR
  U["使用者"] -->|說話| MIC["麥克風"]
  MIC -->|音訊| KWS["語音指令偵測<br/>sherpa-onnx KWS"]
  TP["觸控板"] -->|點一下| ASR["語音辨識<br/>串流 zipformer"]
  KWS -->|"「我要說話」"| ASR
  KWS -->|固定指令| R["指令路由<br/>本地比對"]
  ASR -->|辨識出的句子| R
  R -.->|對不到指令| NO["端側版沒有 LLM<br/>回答「我還不會」"]
  R -->|執行| F["離線功能<br/>障礙物 YOLOv8 · 認人 InsightFace<br/>讀字 ML Kit · 翻譯 ML Kit"]
  CAM["相機<br/>CameraX"] -->|影像| F
  F -->|結果| A["播報仲裁<br/>安全警示優先"]
  A --> T["離線語音合成"]
  T -->|播放| U
```

### Cloudflare 版：需要網路的請求，經通道送回家裡的電腦

家裡的電腦不開任何對外的埠，由 `cloudflared` 主動連到 Cloudflare，請求再從通道送回本機的 FastAPI。

```mermaid
flowchart LR
  GA["眼鏡 App<br/>導盲眼鏡 CF"]
  PA["手機 App<br/>導盲定位 CF<br/>每秒一筆 GPS"]
  CF["Cloudflare 邊緣<br/>*.trycloudflare.com"]
  subgraph HOME["家裡的電腦"]
    CD["cloudflared<br/>主動連出，不開埠"] -->|本機| API["FastAPI 後端"]
    API -->|讀寫| MEM[("最新位置<br/>存在記憶體")]
    API -->|確認公車的照片| YOLO["YOLO 看板偵測"]
  end
  subgraph EXT["外部服務"]
    OAI["OpenAI<br/>/route 解析意圖"]
    GR["Google Routes<br/>/bus-plans · /walking-route"]
    TDX["TDX<br/>/eta 到站時間"]
    GV["Google Vision<br/>讀看板號碼"]
  end
  GA -->|"HTTPS＋X-Api-Key"| CF
  CF -->|通道| CD
  PA -.->|每秒上傳位置| CF
  PA -.->|"① 熱點直連 :8765"| GA
  CF -.->|"② 問不到手機時，經由後端拿位置"| GA
  API --> OAI & GR & TDX
  YOLO -->|裁出看板| GV
```

### AWS 版：同一份後端程式，改由 Lambda 執行

和 Cloudflare 版只有中間那段不同：沒有家裡的電腦與通道，網址固定；手機位置改存 DynamoDB；確認公車不跑 YOLO。

```mermaid
flowchart LR
  GA["眼鏡 App<br/>導盲眼鏡 AWS"]
  PA["手機 App<br/>導盲定位 AWS<br/>每秒一筆 GPS"]
  URL["Lambda Function URL<br/>網址固定"]
  subgraph AWS["AWS us-west-2（Learner Lab）"]
    L["Lambda<br/>FastAPI＋Mangum<br/>執行角色 LabRole"] -->|讀寫| DDB[("DynamoDB<br/>最新位置，1 天後自動刪")]
  end
  subgraph EXT["外部服務"]
    OAI["OpenAI<br/>/route 解析意圖"]
    GR["Google Routes<br/>/bus-plans · /walking-route"]
    TDX["TDX<br/>/eta，從美西跨太平洋查"]
    GV["Google Vision<br/>整張照片讀號碼"]
  end
  GA -->|"HTTPS＋X-Api-Key"| URL
  URL -->|觸發| L
  PA -.->|每秒上傳位置| URL
  PA -.->|"① 熱點直連 :8766"| GA
  URL -.->|"② 問不到手機時，經由後端拿位置"| GA
  L --> OAI & GR & TDX
  L -->|"/bus-ocr"| GV
  NOTE["Lab 結束後一律回 502<br/>重新 Start Lab 後自己恢復"] -.- URL
```

### 一趟搭公車：請求依序經過哪裡

Cloudflare 版與 AWS 版走完全一樣的順序，差別只在「後端」是家裡的電腦還是 Lambda。秒數是實測時，眼鏡從發出請求到拿到結果的時間。

```mermaid
sequenceDiagram
  actor U as 使用者
  participant G as 眼鏡 App
  participant P as 手機 App
  participant B as 後端（電腦或 Lambda）
  participant X as 外部服務
  U->>G: 「我要說話」→「帶我去台北車站」
  G->>B: POST /route
  B->>X: OpenAI 判斷意圖、修正地名
  loop 每秒
    P-->>B: 上傳位置
  end
  G->>P: ① 先直接問手機的位置
  G->>B: ② 問不到才問後端（CF 0.9 秒／AWS 1.7 秒）
  G->>B: 查公車方案與到站時間（CF 3.1 秒／AWS 7.2 秒）
  B->>X: Google Routes＋TDX
  G-->>U: 播報「建議搭乘 300 路…」
  loop 步行導航：每次位置更新
    G->>B: GET /walking-route
    G-->>U: 「往○○路走 42 公尺」
  end
  U->>G: 公車進站：「確認公車」
  G->>B: 拍照送辨識（CF 8.5 秒／AWS 9.8 秒）
  B->>X: CF：YOLO 裁看板 → Vision／AWS：整張照片 → Vision
  G-->>U: 「號碼相符」或「不是 300 路」
  U->>G: 「停止導航」→ 導航停止
```

| 部分 | 負責什麼 | 技術 |
|---|---|---|
| 眼鏡 App | 語音指令、語音辨識、影像辨識、離線語音播報、導航狀態機、播報優先順序仲裁 | Kotlin、CameraX、Hilt、sherpa-onnx、ONNX Runtime、ML Kit |
| 手機 App | 每秒取得 GPS，經熱點直接傳給眼鏡，並上傳後端當備援 | Kotlin、Fused Location、前景服務 |
| 後端 | LLM 意圖解析、公車方案與到站時間、步行路線、公車車頭辨識、定位轉傳 | Python 3.12、FastAPI、OpenAI、Google Routes、TDX、Ultralytics YOLO、Google Cloud Vision；AWS 版另加 Mangum、DynamoDB |

## AI 模型

| 用途 | 模型 | 執行位置 | 授權 |
|---|---|---|---|
| 障礙物偵測（8 類：行人、汽車、機車、腳踏車、障礙物、斑馬線、導盲磚、人行道） | `obstacle_yolov8.onnx`，**團隊自行訓練**（以 YOLOv8n-seg 為基礎） | 眼鏡 | AGPL-3.0（Ultralytics） |
| 公車 LED 看板偵測 | `best.pt`，**團隊自行訓練**（Ultralytics YOLO） | 後端（只有 Cloudflare 版） | AGPL-3.0（Ultralytics） |
| 人臉特徵（512 維） | InsightFace `w600k_mbf`（MobileFaceNet、ArcFace） | 眼鏡 | 僅限非商業研究 |
| 英文語音合成 | Piper `en_US-amy-medium`（VITS） | 眼鏡 | 見模型說明 |
| 語音指令偵測 | sherpa-onnx zipformer 關鍵詞偵測模型 | 眼鏡 | 見 sherpa-onnx |
| 語音辨識（中文、串流） | `sherpa-onnx-streaming-zipformer-small-ctc-zh-int8-2025-04-01` | 眼鏡 | 見 sherpa-onnx |
| 中文語音合成 | `matcha-icefall-zh-baker` ＋ HiFi-GAN 聲碼器 | 眼鏡 | 見 sherpa-onnx |
| 人臉偵測、文字辨識、翻譯 | Google ML Kit | 眼鏡 | Google ML Kit 條款 |
| 意圖解析、聊天 | OpenAI `gpt-4o-mini` | 雲端 | OpenAI 條款 |
| 公車號碼文字辨識 | Google Cloud Vision | 雲端 | Google Cloud 條款 |

模型來源與 SHA-256 校驗碼見 [`local/shared/models/README.md`](local/shared/models/README.md)。

## 專案結構

分成四個資料夾：`local/`（本地端：眼鏡與手機 App）、`remote/`（遠端：後端）、`backup/`（以前的備份版本）、`docs/`（說明文件）。標示「（不進版控）」的只存在自己的電腦上，clone 下來不會有，要自己準備。

```
guide_glasses_project_/
├── README.md                          英文說明（GitHub 首頁）
├── README.zh-TW.md                    繁體中文說明（本檔案）
├── LICENSE                            MIT
├── .gitignore · .gitattributes
│
│  ══ 本地端 local/：眼鏡 App 與手機 App（Cloudflare 版＋AWS 版共用） ═════════════
│
├── local/
│   ├── app/                           眼鏡 App「導盲眼鏡 CF／AWS」
│   │   ├── src/main/kotlin/com/guideglasses/      兩版共用的全部程式
│   │   │   ├── MainActivity.kt                    畫面（沒有按鈕）、觸控板點一下、開發用廣播
│   │   │   ├── GuideGlassesApplication.kt         啟動時把音量開到最大、版本交接
│   │   │   ├── GuideGlassesForegroundService.kt   前景服務：相機、麥克風在背景持續運作，並鎖住音量
│   │   │   ├── SensorHandoff.kt                   三個版本輪流使用相機與麥克風
│   │   │   ├── AnnouncementVolume.kt              播報音量 15/15，導盲模式中被調小就拉回
│   │   │   └── di/
│   │   │       ├── AssistantModule.kt             功能組裝（公車預設目的地、手機直連網址等）
│   │   │       ├── CoreModule.kt                  基礎元件組裝
│   │   │       ├── ApiKeyInterceptor.kt           每個請求帶上 X-Api-Key
│   │   │       └── BackendUrlOverride.kt          執行期更換後端網址（不必重建）
│   │   ├── src/cloudflare/            CF 版專屬：只有圖示底色（橘）
│   │   ├── src/aws/                   AWS 版專屬：只有圖示底色（深藍）
│   │   └── build.gradle.kts           兩版的差別定義在這裡：名稱、套件名稱、後端網址、手機直連埠
│   ├── companion/companion-app/       手機 App「導盲定位 CF／AWS」（兩版共用）
│   │   ├── MainActivity.kt                        權限與後端網址設定畫面
│   │   ├── LocationReportService.kt               前景服務：每秒取得 GPS、上傳後端
│   │   ├── LocalLocationServer.kt                 熱點直連伺服器（CF 8765／AWS 8766）
│   │   ├── LocationHttpResponder.kt               直連伺服器的回應（要帶金鑰）
│   │   └── BackendUrlStore.kt                     手機上設定的後端網址，會同步給眼鏡
│   ├── core/
│   │   ├── core-domain/               純 Kotlin 功能邏輯，依功能分套件：
│   │   │                              assistant（語音指令、意圖路由）· announce（播報優先順序）
│   │   │                              bus（公車規劃與核對）· navigation（步行導航）· face（人臉比對）
│   │   │                              obstacle · ocr · text · translate · readiness · speech
│   │   │                              backend · glasses · motion
│   │   ├── core-common/               共用工具
│   │   └── core-database/             人臉資料庫（PersonStorage）與特徵加密（EmbeddingCipher）
│   ├── ai/
│   │   ├── ai-asr-offline/            離線語音辨識與語音指令偵測（sherpa-onnx）
│   │   ├── ai-tts-offline/            離線語音合成：中文 matcha、英文 Piper（模型在 assets/）
│   │   ├── ai-speech/                 系統語音服務（備援）
│   │   ├── ai-agent/                  LLM 意圖解析（呼叫後端 /route）
│   │   ├── ai-vision/                 障礙物偵測（團隊自訓 obstacle_yolov8.onnx）
│   │   ├── ai-face/                   人臉偵測（ML Kit）、特徵（InsightFace w600k_mbf）、照片同步
│   │   ├── ai-ocr/                    文字辨識（ML Kit）
│   │   ├── ai-translate/              翻譯（ML Kit）
│   │   └── ai-navigation/             手機定位（直連／經由後端）、公車與步行路線、車頭辨識
│   ├── glasses/
│   │   ├── glasses-camerax/           相機（CameraX）
│   │   └── glasses-sensors/           動作感測
│   ├── feature/feature-assistant/     助理的指令分派（AssistantViewModel）與提示音
│   ├── tools/
│   │   ├── face_enroll_server.py      人臉註冊工具：瀏覽器上傳照片，眼鏡來同步
│   │   ├── test_commands.ps1          語音指令偵測率測試
│   │   └── README.md
│   ├── shared/                        模型 SHA256 清單、人臉註冊照片（眼鏡端用）
│   │   ├── README.md
│   │   ├── models/                    README.md · SHA256SUMS.txt（模型母本本身不進版控）
│   │   └── faces/                     （不進版控）人臉註冊照片
│   ├── README.md · Gradle 設定（gradlew.bat、settings.gradle.kts…）
│   ├── keystore.properties.example    共用簽章設定範本
│   ├── keystore.properties            （不進版控）共用簽章
│   ├── local.properties               （不進版控）兩版各自的後端網址與金鑰
│   └── ai/ai-asr-offline/src/main/assets/kws/、zh/
│                                      （不進版控）語音指令與語音辨識模型
│
│  ══ 遠端 remote/：後端（Cloudflare 版與 AWS 版共用） ════════════════════════
│
├── remote/
│   ├── app/                           FastAPI
│   │   ├── main.py                    金鑰驗證、/route（LLM）、/health、/ws（目前只回聲）
│   │   ├── config.py                  設定（路徑一律以 remote/ 為準）
│   │   ├── llm.py                     OpenAI 意圖解析、修正地名、提示詞、後端工具的查詢流程
│   │   ├── assistant_tools.py         助理在後端做完的工具：天氣、新聞、網頁搜尋、記憶
│   │   ├── assistant_memory.py        助理的長期記憶（Cloudflare 版存檔案、AWS 版存 DynamoDB）
│   │   ├── bus_logic.py               公車方案、到站時間、LED 看板 YOLO ＋ Cloud Vision
│   │   ├── navigation_logic.py        步行路線
│   │   ├── lambda_handler.py          只有 AWS 版用：Lambda 進入點（Mangum）
│   │   └── routers/
│   │       ├── bus.py                 /bus-plans · /eta · /bus-ocr
│   │       ├── location.py            /update-location · /current-location（CF 存記憶體／AWS 存 DynamoDB）
│   │       ├── navigation.py          /walking-route
│   │       └── translate.py           /translate · /latest-text
│   ├── tests/                         pytest（36 個；AWS 以 moto 在本機模擬）
│   ├── deploy/
│   │   ├── cloudflare/                Cloudflare 版部署
│   │   │   ├── start-backend.ps1      用 .venv 啟動後端（只聽 127.0.0.1）
│   │   │   ├── config.yml.example     具名通道設定範本（有網域時用）
│   │   │   └── README.md
│   │   └── aws/                       AWS 版部署
│   │       ├── build_lambda.py        打包 Lambda（不需要 Docker）
│   │       ├── deploy.py              deploy／status／destroy
│   │       └── README.md
│   ├── requirements.txt               Cloudflare 版（含 YOLO）
│   ├── requirements-lambda.txt        AWS 版（沒有 torch，所以不跑 YOLO）
│   ├── requirements-dev.txt           測試與部署工具
│   ├── .env.example                   Cloudflare 版設定範本
│   ├── .env.aws.example               AWS 版設定範本
│   ├── README.md
│   ├── .env · .env.aws                （不進版控）兩版各自的金鑰
│   ├── credentials/                   （不進版控）Google Cloud Vision 服務帳戶
│   ├── models/                        （不進版控）LED 看板的 YOLO 模型
│   ├── debug/                         （不進版控）確認公車時存下的辨識畫面
│   └── build/                         （不進版控）AWS 部署包 lambda.zip
│
│  ══ 備份 backup/：以前的版本 ════════════════════════════════════════════
│
├── backup/                            以前的備份版本（不再更新，保留作為對照）
│   ├── edge-v1-local-only/            獨立的 Android 專案（凍結，= tag v1-local-only，保留作為對照）
│   │   ├── app/                           眼鏡 App「導盲眼鏡」（com.guideglasses）
│   │   ├── core/                          core-domain · core-common · core-database
│   │   ├── ai/                            ai-asr-offline · ai-tts-offline · ai-speech · ai-agent
│   │   │                                  ai-vision · ai-face · ai-ocr · ai-translate
│   │   ├── glasses/                       glasses-camerax · glasses-sensors
│   │   ├── feature/feature-assistant/
│   │   ├── tools/
│   │   ├── README.md · DOCUMENTATION.md · Gradle 設定（gradlew.bat、settings.gradle.kts…）
│   │   ├── local.properties               （不進版控）Android SDK 路徑
│   │   └── ai/ai-asr-offline/src/main/assets/kws/、zh/
│   │                                      （不進版控）語音指令與語音辨識模型
│   ├── github-v1-local-only/          組員原型：AI_Assistant · Audio_Navigation · Face_Recognition
│   │                                  Obstacle_Recognition · Text_Recognition
│   ├── apk/                           （不進版控）正式端側版的 APK
│   ├── local-configs/                 （不進版控）重整前的本機設定
│   └── local-faces/                   （不進版控）從組員原型移出的人臉照片
│
│  ══ 說明文件 docs/ ══════════════════════════════════════════════════
│
└── docs/
    ├── AI導盲眼鏡專題計畫書.pdf · AI導盲眼鏡專題心得.pdf · AI導盲眼鏡操作卡.pdf
    ├── 目前進度與目標.pdf · 開源AI模型應用組佐證文件.docx
    ├── APP_DOCUMENTATION.md           眼鏡／手機 App 完整技術文件
    ├── ARCHITECTURE.md                系統架構
    ├── DEVICE_FINDINGS.md             裝置實測紀錄（§23：連網版實測）
    ├── PROVISIONING.md                眼鏡佈建（背景限制）
    ├── RESTRUCTURE_NOTES.md           2026-09-29 三版重整紀錄
    ├── DEVELOPER_GUIDE.md · TECHNICAL_NOTES.md · IMPLEMENTATION_PLAN.md
    ├── ROADMAP.md · STATUS.md · TASKS.md · PRESENTATION.md · README.md
    ├── proposals/                     導航整合企畫書（地端版、AWS Learner Lab 版）
    └── archive/                       舊分支 copilot-refactor-ai-assistant 的 patch 與 bundle
```

每個版本實際用到的資料夾：

| | 端側版 | Cloudflare 版 | AWS 版 |
|---|---|---|---|
| 眼鏡 App | `backup/edge-v1-local-only/` | `local/`，建置 `cloudflareDebug` | `local/`，建置 `awsDebug` |
| 手機 App | 沒有 | `local/companion/`（cloudflare） | `local/companion/`（aws） |
| 後端程式 | 沒有 | `remote/app/` | `remote/app/`＋`lambda_handler.py` |
| 部署 | — | `remote/deploy/cloudflare/` | `remote/deploy/aws/` |
| 金鑰設定 | — | `remote/.env`、`guideglasses.cloudflare.*` | `remote/.env.aws`、`guideglasses.aws.*` |

## 開始使用

### 1. 共用準備

**需要準備**

- Rokid 智慧眼鏡（Android 12）與一支 Android 手機（連網版才需要）
- Windows 電腦，裝好 **Android Studio**（內附 JDK 17 以上）與 Android SDK 36
- **Python 3.12**；Cloudflare 版另需 **cloudflared**，AWS 版另需 **AWS Academy Learner Lab** 帳號
- API 金鑰（連網版）：OpenAI、Google Maps Platform（Routes API）、TDX，以及 Google Cloud Vision 服務帳戶

**取得原始碼**

```bash
git clone https://github.com/mato1321/guide_glasses_project_.git
cd guide_glasses_project_
```

**語音模型**：語音辨識與語音指令的模型檔太大，沒有放進 Git。取得方式與校驗方法見
[`local/shared/models/README.md`](local/shared/models/README.md)，下載後放到要建置的專案底下：
`local/ai/ai-asr-offline/src/main/assets/`、`backup/edge-v1-local-only/ai/ai-asr-offline/src/main/assets/`（各有 `kws/` 與 `zh/`）。

**共用簽章（選用）**：把 `local/keystore.properties.example` 複製成 `local/keystore.properties`，
組員都用同一把簽章，才能互相覆蓋安裝而不必先移除 App。

### 2. 端側版

```bash
cd edge
gradlew.bat assembleDebug
adb -s <眼鏡序號> install -r -g app/build/outputs/apk/debug/app-debug.apk
```

- `backup/edge-v1-local-only/local.properties` 只需要 `sdk.dir`。
- 端側版用這台電腦自己的 debug 簽章。眼鏡上已經有別台電腦簽的「導盲眼鏡」時，要先移除才能安裝（眼鏡上的人臉資料會一起刪掉）。
- 在眼鏡上打開「**導盲眼鏡**」。

### 3. Cloudflare 版

**3-1. 啟動後端與通道**

```bash
cd backend
py -3.12 -m venv .venv
.venv\Scripts\pip install -r requirements.txt
copy .env.example .env
```

打開 `.env` 填入各項金鑰，包括 `GUIDEGLASSES_API_KEY`（自己訂一組共用密鑰；沒填的話後端會拒絕所有請求）。接著啟動後端並開通道（兩個視窗都要一直開著）：

```bash
powershell -ExecutionPolicy Bypass -File deploy\cloudflare\start-backend.ps1 -Port 8001
```

```bash
cloudflared tunnel --url http://localhost:8001
```

用瀏覽器開 `https://<你的通道>.trycloudflare.com/health`，看到 `{"status":"ok"}` 就代表成功。
臨時通道每次重開網址都會變；要固定網址，需要自己的網域加上 Cloudflare 具名通道，見
[`remote/deploy/cloudflare/README.md`](remote/deploy/cloudflare/README.md)。

**3-2. 設定並建置 App**

建立 `local/local.properties`（這個檔案不進版控，金鑰只會留在你的電腦）：

```properties
sdk.dir=C\:\\Users\\<你的帳號>\\AppData\\Local\\Android\\Sdk
guideglasses.cloudflare.busApiEndpoint=https://<你的通道>.trycloudflare.com
guideglasses.cloudflare.llmEndpoint=https://<你的通道>.trycloudflare.com/route
guideglasses.cloudflare.apiKey=<和 GUIDEGLASSES_API_KEY 相同>
guideglasses.cloudflare.photoEndpoint=http://127.0.0.1:8100
```

用 Android Studio 開啟 **`apps` 資料夾**（在 Build Variants 選 `cloudflareDebug`），或用指令建置：

```bash
cd apps
gradlew.bat :app:assembleCloudflareDebug :companion:companion-app:assembleCloudflareDebug
```

**3-3. 安裝**

```bash
adb -s <眼鏡序號> install -r -g app/build/outputs/apk/cloudflare/debug/app-cloudflare-debug.apk
adb -s <手機序號> install -r companion/companion-app/build/outputs/apk/cloudflare/debug/companion-app-cloudflare-debug.apk
```

小米（MIUI）手機不能用 `-g`，安裝時要在手機上按「安裝」，打開 App 後再允許**精確位置**與**通知**。
裝完接著做下面的〈第一次使用〉。

### 4. AWS 版

完整步驟與費用見 [`remote/deploy/aws/README.md`](remote/deploy/aws/README.md)，以下是重點：

1. 登入 AWS Academy → Learner Lab → **Start Lab**，把「AWS Details」裡 AWS CLI 的憑證貼到 `%USERPROFILE%\.aws\credentials`（每次開 Lab 都要重貼）。
2. 把 `remote/.env.aws.example` 複製成 `remote/.env.aws` 填入金鑰；`GUIDEGLASSES_API_KEY` 建議另外產生一把，不要和 Cloudflare 版共用。
3. 打包並部署，完成後會自動驗證，並印出 Function URL：
   ```bash
   .venv\Scripts\python deploy\aws\build_lambda.py
   ```
   ```bash
   .venv\Scripts\python deploy\aws\deploy.py deploy
   ```
4. 在 `local/local.properties` 加上 `guideglasses.aws.busApiEndpoint`、`guideglasses.aws.llmEndpoint`（加 `/route`）、`guideglasses.aws.apiKey`、`guideglasses.aws.photoEndpoint`。
5. 建置 `:app:assembleAwsDebug :companion:companion-app:assembleAwsDebug`，安裝方式同 Cloudflare 版，App 名稱是「導盲眼鏡 AWS」「導盲定位 AWS」。

> Lab 結束後網址一律回 502；重新 Start Lab 後約十幾分鐘內會自己恢復，不必重新部署。
> 用完記得 `deploy.py destroy --yes` 刪除資源（課程結束前）。

### 5. 第一次使用（每台眼鏡、每個版本都要各做一次）

1. **解除背景限制並開啟自動校時**。背景限制**不是設一次就好**：每次安裝 App（約 11 秒後）與每次眼鏡開機，系統都會改回去，
   所以裝完等 15 秒、每次開機後都要再執行第一行（套件名稱依版本換成 `com.guideglasses`、`.cloudflare` 或 `.aws`，
   見 [`docs/DEVICE_FINDINGS.md`](docs/DEVICE_FINDINGS.md) §23.1）：
   ```bash
   adb -s <眼鏡序號> shell cmd appops set com.guideglasses.cloudflare RUN_ANY_IN_BACKGROUND allow
   ```
   ```bash
   adb -s <眼鏡序號> shell settings put global auto_time 1
   ```
2. **同步人臉**：啟動註冊工具（照片放在 `local/shared/faces/<姓名>/`），用 USB 讓眼鏡連到這台電腦，再對眼鏡說「同步人臉」：
   ```bash
   python local/tools/face_enroll_server.py --dir local/shared/faces
   ```
   ```bash
   adb -s <眼鏡序號> reverse tcp:8100 tcp:8100
   ```
   註冊工具會讓同一個區網都連得到照片，同步完就關掉。眼鏡只存算好的特徵，不會存照片。
3. **下載翻譯語言包**：說「我要說話」→「準備翻譯」（需要網路，只要做一次）。
4. **出門前檢查**：聽到「可以出門了。認得 2 個人，英文翻譯已就緒」就準備好了。

### 6. 日常使用

1. 手機開熱點，眼鏡連上這個熱點。
2. 手機打開「**導盲定位 CF**」（或 AWS），會自動開始傳送位置。
3. 眼鏡打開「**導盲眼鏡 CF**」（或 AWS），等約 20 秒讓語音模型載入。
4. 說「出門前檢查」，聽到「可以出門了」就準備好了。

**通道網址變了？** 不必重新建置。在手機 App 的「後端網址」貼上新網址即可，眼鏡連著手機熱點時會自動同步；
否則用 `adb shell am broadcast -a com.guideglasses.cloudflare.DEBUG --es cmd SET_BACKEND --es url <新網址>` 設定。
手機和眼鏡**一定要指到同一個後端**，否則眼鏡拿不到手機上傳的位置。

## 測試

```bash
cd apps && gradlew.bat test            # 423 個單元測試
```

```bash
cd backend && .venv\Scripts\python -m pytest   # 36 個測試（AWS 在本機模擬）
```

debug 版可以用 `adb` 廣播直接觸發任何功能，不必對眼鏡說話（AWS 版把 `cloudflare` 換成 `aws`）：

```bash
adb shell am broadcast -a com.guideglasses.cloudflare.DEBUG --es cmd DETECT_OBSTACLES
```

常用的 `cmd`：`ASK --es text 你好`（把一句話當成語音辨識結果）、`SET_BACKEND --es url <網址>`、
`PLAN_BUS_ROUTE`、`CONFIRM_BUS`、`READINESS_CHECK`、`SYNC_PEOPLE`、`CAMERA_TEST`、`STOP`，完整清單見 `MainActivity.kt`。
要實測語音指令的偵測率，用 `local/tools/test_commands.ps1`。

## 常見問題

| 狀況 | 原因與處理 |
|---|---|
| 眼鏡說「目前沒有網路」，或 Wi-Fi 顯示「連線能力受限」 | ① 眼鏡時間錯了，所有 HTTPS 憑證都會被判定無效，開啟自動校時。② 後端連不上：通道網址變了、後端沒開、AWS 的 Lab 沒開；用瀏覽器開 `/health` 檢查。剛連上網時偶爾也會這樣，隔幾秒再說一次。 |
| 螢幕一暗就沒反應、語音指令失效 | 背景限制被系統改回去了（重新安裝或重開機後都會），重新執行〈第一次使用〉第 1 步。 |
| 查公車說「拿不到定位」 | 手機 App 沒開或沒網路；手機和眼鏡指到不同的後端；室內定位較慢，最多要等 15 秒。 |
| 紀錄一直是「經由後端」，沒有「手機直連」 | 眼鏡要連在**跑「導盲定位」那支手機**的熱點上。連在別支手機的熱點時會自動改走後端，功能照常。 |
| AWS 版全部失敗、網址回 502 | Learner Lab 沒開。Start Lab 後等十幾分鐘。 |
| 兩個聲音同時講話 | 眼鏡上的端側版也在執行，用 `adb shell am force-stop com.guideglasses` 關掉。 |
| 「我要搭公車去○○」查到的不是○○ | 這句話會用預設目的地（見〈已知限制〉），改說「帶我去○○」。 |
| 聽到嗶聲之後想取消 | 點一下觸控板，或說「停止播報」。 |
| 說了沒反應 | 講清楚、靠近一點；或點一下觸控板，聽到嗶聲再講。 |

## 已知限制

- 「我要搭公車去○○」含有「搭公車」，會被本地指令直接攔下，改用建置時設定的預設目的地，說出的○○被忽略。要指定目的地請說「帶我去○○」。
- 說「我要說話」之後到辨識完的這段時間（通常 3～10 秒），所有播報都不出聲、事後也不補播，**連危險警示也是**，這樣才聽得清楚使用者說的話。聆聽中的固定指令只接受「停止播報」「不要說了」「關閉持續偵測」。
- 指令偵測在播報時也一直開著（才能隨時喊停），所以眼鏡會聽到自己的聲音；播報裡有完整的指令詞就可能自己再觸發一次。目前「正在測試相機」「正在同步人臉」「請先說「查公車路線」」「上車前可以說「確認公車」」，以及聽不懂時的「你可以說「唸給我聽」、「這是誰」、「翻成英文」」都有這個問題；持續偵測的播報已改成不含指令詞。
- 危險警示同等級不能互相打斷，只能排隊。室內鏡頭對著人時，持續偵測大約每 3 秒誤報一次「就在眼前，行人」，警示會堆成一串，其他回答被擠到後面，關掉持續偵測後還會播一陣子。
- 助理的網頁搜尋只拿得到摘要，「台北101幾點開門」這類細節有時查得到、有時查不到。AWS 版沒有網頁搜尋（`ddgs` 放不進 Lambda 的大小上限），天氣、新聞、記憶都能用。
- 助理的長期記憶是明文（`remote/data/assistant_memory.json`，AWS 版在 DynamoDB），每次問 LLM 時會一起送到 OpenAI；網頁搜尋的關鍵字會送到 DuckDuckGo。Cloudflare 版和 AWS 版的記憶不互通。
- 連網版的對話紀錄只放在眼鏡 App 的記憶體（最近 20 則，關掉 App 就消失），不寫成檔案，後端也不保存；但每次問 LLM 時，整份紀錄都會經後端送到 OpenAI。紀錄裡有用過的功能和播報的結果，包括「這是誰」認出的名字、「唸給我聽」讀到的文字（最多 200 字），所以「剛剛那個人是誰」才答得出來。認人和讀字本身仍在眼鏡上離線執行，照片與人臉特徵不會跟著送出；只用這些功能、之後沒有問 LLM，就不會送出去。端側版沒有 LLM，沒有這個情況。
- 背景限制在每次安裝、每次開機後都會被系統重設，目前要靠 adb 重新設定；量產需要 Device Owner 或 MDM 佈建。
- App 連不上後端時一律說「目前沒有網路」，不會記錄真正的錯誤原因。
- Cloudflare 版：臨時通道網址會變，固定網址需要網域加具名通道；家裡的電腦要一直開著。
- AWS 版：Lab 結束後不能用；Lambda 在美國西岸，查公車比 Cloudflare 版慢（實測 7.2 秒對 3.1 秒）；確認公車不跑 YOLO。
- 測試用的眼鏡上，`com.guideglasses` 目前是組員的「導盲眼鏡_0924」，語音指令被關閉，不是 `backup/edge-v1-local-only/` 的版本。

## 文件

- [操作卡（PDF）](docs/AI導盲眼鏡操作卡.pdf) · [專題計畫書（PDF）](docs/AI導盲眼鏡專題計畫書.pdf) · [專題心得（PDF）](docs/AI導盲眼鏡專題心得.pdf) · [目前進度與目標（PDF）](docs/目前進度與目標.pdf)
- [導航整合企畫書：地端版（PDF）](docs/proposals/導盲眼鏡_導航整合企畫書_地端版.pdf) · [AWS Learner Lab 版（PDF）](docs/proposals/導盲眼鏡_導航整合企畫書_AWS_Learner_Lab版.pdf)
- [系統架構](docs/ARCHITECTURE.md) · [裝置實測紀錄](docs/DEVICE_FINDINGS.md) · [眼鏡佈建](docs/PROVISIONING.md) · [開發者指南](docs/DEVELOPER_GUIDE.md)
- [後端說明](remote/README.md) · [Cloudflare 通道部署](remote/deploy/cloudflare/README.md) · [AWS Lambda 部署](remote/deploy/aws/README.md) · [人臉註冊工具](local/tools/README.md)
- [2026-09-29 三版重整紀錄](docs/RESTRUCTURE_NOTES.md)

## 授權

原始碼採用 [MIT License](LICENSE)。第三方模型與函式庫依其各自的授權，
特別是 InsightFace 的模型權重僅限非商業研究使用，以 Ultralytics YOLO 訓練的模型適用 AGPL-3.0。
