# 系統架構圖

> 更新日期：2026-12-10。圖用 Mermaid 畫，GitHub 上會直接顯示成圖片。

## 1. 一張圖看懂整個系統

使用者只跟眼鏡說話。眼鏡負責「讓人安全」，能離線的功能都在眼鏡上做；手機只當 GPS；
需要即時資料或 LLM 的功能才送到遠端後端。

```mermaid
flowchart LR
  U(["視障使用者"])
  subgraph LOCAL["本地端 local/"]
    G["眼鏡 App<br/>Rokid Glasses（Android 12）<br/>語音、相機、離線 AI、導航"]
    P["手機 App<br/>Android 手機<br/>每秒一筆 GPS、開熱點"]
  end
  subgraph REMOTE["遠端 remote/"]
    B["FastAPI 後端<br/>Cloudflare 版：家中電腦＋通道<br/>AWS 版：Lambda＋DynamoDB"]
  end
  subgraph EXT["外部服務"]
    OAI["OpenAI gpt-4o-mini"]
    GR["Google Routes"]
    TDX["TDX 公車到站"]
    GV["Google Cloud Vision"]
    WX["天氣／新聞／網頁搜尋"]
  end
  U -->|說話、點觸控板| G
  G -->|語音播報、提示音| U
  P -->|"① 熱點直連，拿 GPS"| G
  P -.->|每秒上傳位置（備援）| B
  G -->|"HTTPS＋X-Api-Key"| B
  B --> OAI & GR & TDX & GV & WX
```

| 部分 | 資料夾 | 負責什麼 | 沒網路時 |
|---|---|---|---|
| 眼鏡 App | `local/app`、`local/ai`、`local/core`、`local/glasses`、`local/feature` | 語音指令、語音辨識、語音合成、障礙物、人臉、讀字、翻譯、導航狀態機、播報仲裁 | 安全功能照常運作 |
| 手機 App | `local/companion` | GPS、熱點直連伺服器、後端網址設定 | 熱點直連照常運作 |
| 後端 | `remote/app` | LLM 意圖、公車方案、到站時間、步行路線、確認公車、定位轉傳、助理記憶 | 無法使用 |
| 部署 | `remote/deploy/cloudflare`、`remote/deploy/aws` | 兩種上線方式，同一份後端程式 | — |

## 2. 三個版本

```mermaid
flowchart TB
  subgraph E["端側版（backup/edge-v1-local-only，凍結）"]
    E1["眼鏡 App「導盲眼鏡」<br/>只用眼鏡，沒有 LLM、沒有公車"]
  end
  subgraph C["Cloudflare 版（主力）"]
    C1["眼鏡「導盲眼鏡 CF」"] --> C2["Cloudflare 臨時通道"] --> C3["家中電腦 FastAPI :8001"]
    C4["手機「導盲定位 CF」"] -.->|":8765 直連"| C1
  end
  subgraph A["AWS 版"]
    A1["眼鏡「導盲眼鏡 AWS」"] --> A2["Lambda Function URL"] --> A3["Lambda（FastAPI＋Mangum）"] --> A4[("DynamoDB")]
    A5["手機「導盲定位 AWS」"] -.->|":8766 直連"| A1
  end
```

- Cloudflare 版和 AWS 版的 App 是同一份程式，用 Gradle `productFlavors`（`cloudflare`、`aws`）分開建置，套件名稱不同，可以同時裝。
- 三個版本可以同時裝在眼鏡上；打開哪一版，哪一版就接管相機和麥克風（受簽章保護的廣播），其他版本讓出來。端側版沒有這個機制，測試前要先關掉它。

| | 端側版 | Cloudflare 版 | AWS 版 |
|---|---|---|---|
| 後端位置 | 無 | 家中電腦 | AWS Lambda（us-west-2） |
| 網址 | — | 通道每次重開會變，可在手機上換 | 固定 |
| 手機位置存哪 | — | 後端記憶體 | DynamoDB（1 天自動刪除） |
| 確認公車 | — | YOLO 裁出 LED 看板 → Vision | 整張照片 → Vision（Lambda 放不下 torch） |
| 網頁搜尋 | — | 有（ddgs） | 沒有（超過 250 MB 上限） |
| 什麼時候不能用 | 永遠能用 | 電腦或通道沒開 | Learner Lab 沒開（回 502） |

## 3. 眼鏡內部：一句話從聽到到說出

```mermaid
flowchart LR
  MIC["麥克風"] --> KWS["語音指令偵測<br/>sherpa-onnx KWS<br/>20 句固定指令"]
  TP["觸控板點一下"] --> ASR["串流語音辨識<br/>zipformer 中文"]
  KWS -->|"「我要說話」"| ASR
  KWS -->|固定指令| R["指令路由<br/>AssistantViewModel"]
  ASR -->|"簡轉繁後的句子"| R
  R -->|離線功能| F["障礙物 YOLOv8<br/>人臉 ML Kit＋InsightFace<br/>讀字 ML Kit OCR<br/>翻譯 ML Kit"]
  R -->|"對不到固定指令"| LLM["後端 /route<br/>LLM 判斷意圖或回答"]
  CAM["CameraX"] --> F
  F --> ARB["播報仲裁<br/>危險警示優先、可隨時喊停"]
  LLM --> ARB
  NAV["步行導航狀態機"] --> ARB
  ARB --> TTS["離線語音合成<br/>Matcha 中文／Piper 英文"]
  TTS --> SPK["喇叭（媒體音量 15/15）"]
```

## 4. Android 模組相依

```mermaid
flowchart TB
  app[":app<br/>眼鏡 App"]
  comp[":companion:companion-app<br/>手機 App"]
  fa[":feature:feature-assistant"]
  subgraph core["core"]
    dom[":core:core-domain<br/>純 Kotlin 邏輯"]
    com[":core:core-common"]
    db[":core:core-database<br/>人臉資料加密"]
  end
  subgraph ai["ai"]
    asr[":ai:ai-asr-offline"]
    tts[":ai:ai-tts-offline"]
    sp[":ai:ai-speech"]
    ag[":ai:ai-agent"]
    vi[":ai:ai-vision"]
    fc[":ai:ai-face"]
    oc[":ai:ai-ocr"]
    tr[":ai:ai-translate"]
    nv[":ai:ai-navigation"]
  end
  subgraph gl["glasses"]
    cam[":glasses:glasses-camerax"]
    sen[":glasses:glasses-sensors"]
  end
  app --> fa & core & ai & gl
  fa --> dom & com
  comp --> dom
  ai --> dom & com
  gl --> dom & com
```

`core-domain` 依功能分套件：`assistant`（語音指令、意圖路由）、`announce`（播報優先順序）、
`bus`、`navigation`、`face`、`obstacle`、`ocr`、`text`、`translate`、`readiness`、`speech`、
`backend`、`glasses`、`motion`。它不依賴 Android，所以大部分邏輯都能用單元測試驗證。

## 5. 後端 API

```mermaid
flowchart LR
  subgraph API["remote/app（FastAPI）"]
    H["GET /health<br/>不需金鑰"]
    RT["POST /route<br/>LLM 意圖＋工具迴圈"]
    BP["GET /bus-plans"]
    ETA["GET /eta"]
    OCR["POST /bus-ocr"]
    WR["GET /walking-route"]
    UL["POST /update-location"]
    CL["GET /current-location"]
    NT["GET/POST /navigation-target"]
    TR["POST /translate · GET /latest-text"]
  end
  KEY{{"X-Api-Key 驗證<br/>沒設金鑰就全部拒絕"}} --> RT & BP & ETA & OCR & WR & UL & CL & NT & TR
  RT --> OAI["OpenAI"] & TOOLS["天氣、新聞、網頁搜尋、長期記憶"]
  BP --> GR["Google Routes"]
  ETA --> TDX["TDX"]
  WR --> GR
  OCR --> YOLO["YOLO 看板（CF 版）"] --> GV["Google Vision"]
```

| 檔案 | 內容 |
|---|---|
| `main.py` | 金鑰驗證、`/route`、`/health`、`/ws` |
| `llm.py` | OpenAI 意圖解析、地名修正、系統提示詞、伺服器端工具迴圈 |
| `assistant_tools.py`、`assistant_memory.py` | 天氣、新聞、網頁搜尋；長期記憶（CF 存檔案、AWS 存 DynamoDB） |
| `bus_logic.py`、`navigation_logic.py` | 公車方案、到站時間、LED 看板辨識；步行路線 |
| `routers/` | `bus.py`、`location.py`、`navigation.py`、`translate.py` |
| `lambda_handler.py` | AWS 版的 Lambda 進入點（Mangum） |

## 6. 定位資料流

眼鏡本身沒有 GPS，位置一律來自手機。

```mermaid
sequenceDiagram
  participant P as 手機 App
  participant G as 眼鏡 App
  participant B as 後端
  loop 每秒
    P->>P: 取得 GPS
    P-->>B: POST /update-location（備援）
  end
  G->>P: ① 經熱點直接問（毫秒級，4G 斷了也能用）
  alt 手機有回應
    P-->>G: 座標＋age_ms
  else 連續 3 次失敗
    G->>B: ② GET /current-location
    B-->>G: 座標＋age_ms（含後端累加的時間）
  end
  G->>G: 超過 15 秒的座標一律丟棄
```

座標的新舊用各裝置自己的開機時間累加（`age_ms`），不依賴裝置時鐘，因為實測眼鏡時鐘快了 4 小時 15 分。

## 7. 一趟搭公車的完整流程

```mermaid
sequenceDiagram
  actor U as 使用者
  participant G as 眼鏡
  participant B as 後端
  participant X as 外部服務
  U->>G: 「我要說話」→ 嗶 →「帶我去台北車站」
  G->>B: POST /route
  B->>X: OpenAI 判斷意圖、修正地名
  G->>B: GET /bus-plans、/eta
  B->>X: Google Routes＋TDX
  G-->>U: 「建議搭 300 路，在○○站上車，下一班 5 分鐘」
  loop 步行導航
    G->>B: GET /walking-route
    G-->>U: 「往○○路走 42 公尺」
  end
  U->>G: 公車進站，面向車頭說「確認公車」
  G->>B: POST /bus-ocr（照片）
  B->>X: Google Vision 讀 LED 號碼
  G-->>U: 「號碼相符」或「不是 300 路」
```

實測時間（眼鏡發出請求到拿到結果）：

| 步驟 | Cloudflare 版 | AWS 版 |
|---|---|---|
| 經後端拿位置 | 0.9 秒 | 1.7 秒 |
| 查公車方案與到站 | 3.1 秒 | 7.2 秒 |
| 確認公車 | 8.5 秒 | 9.8 秒 |

AWS 版較慢是因為 Learner Lab 只能用美國區域，查 TDX 和 Google 要跨太平洋來回。

## 8. 安全與隱私設計

```mermaid
flowchart LR
  F["人臉照片"] -->|只在家用註冊工具上傳| REG["local/tools/face_enroll_server.py"]
  REG -->|"同步人臉"| G["眼鏡"]
  G -->|"512 維特徵，AES-GCM 加密<br/>金鑰在 Android Keystore"| DB[("眼鏡本機資料庫")]
  G -->|"X-Api-Key（fail-closed）"| B["後端"]
  B -->|"只存最新一筆位置"| LOC[("記憶體／DynamoDB")]
```

- 金鑰、人臉照片、定位資料、助理記憶都不進版控（見根目錄 `.gitignore`）。
- 後端除了 `/health` 一律驗證 `X-Api-Key`；沒設定金鑰時拒絕所有請求。
- 人臉辨識在眼鏡上離線執行，照片和特徵不會上傳。
- 連網版問 LLM 時會把最近 20 則對話紀錄送到 OpenAI，裡面可能有認出的名字和讀到的文字。這是目前已知的隱私取捨。
