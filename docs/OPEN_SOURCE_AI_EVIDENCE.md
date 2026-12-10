# 大專校院資訊應用服務創新競賽「開源 AI 模型應用組」佐證文件

> 更新日期：2026-12-10。路徑與網址已對應資料夾重整後的 `main`。

## （一）上架平台與網址

| 項目 | 內容 |
|---|---|
| 開源平台 | GitHub（公開儲存庫，任何人都可以瀏覽與下載原始碼） |
| 儲存庫網址 | https://github.com/mato1321/Guide_Glasses |
| 參賽版本 | `main` 分支 |
| 授權 | MIT License（儲存庫根目錄 `LICENSE`）；第三方模型與函式庫依其各自授權 |
| 主要語言 | Kotlin（眼鏡 App、手機 App）、Python（FastAPI 後端） |

## （二）作品簡介

「AI 導盲眼鏡（Guide Glasses）」是一套給視障者使用的輔助系統。使用者戴上 Rokid 智慧眼鏡後，
不需要看螢幕、也不需要觸碰按鈕，全程以語音操作，就能偵測前方障礙物、辨識已登錄的人、朗讀眼前文字，
並完成「查詢公車 → 步行導航至上車站 → 核對公車號碼」的出行流程。

系統由智慧眼鏡、Android 手機與後端伺服器三部分組成。障礙物偵測、人臉辨識、文字辨識、語音辨識與語音合成
都在眼鏡上離線執行；手機提供 GPS 定位，並透過熱點直接傳給眼鏡；後端負責語意理解、公車路線規劃、
到站時間查詢與公車車頭辨識。後端有兩種部署方式：家中電腦＋Cloudflare 通道，或 AWS Lambda。
整套原始碼皆公開於上述 GitHub 儲存庫。

## （三）儲存庫內容

| 路徑 | 內容 |
|---|---|
| `local/app` | 眼鏡 App：全語音操作介面（畫面上沒有按鈕）、前景服務、各項功能的組裝 |
| `local/companion` | 手機 App：GPS 定位回報、熱點直連伺服器、後端網址設定 |
| `local/core` | 功能邏輯：語音指令、公車規劃與核對、步行導航、播報優先順序仲裁、人臉資料加密儲存 |
| `local/ai` | 離線語音辨識與指令偵測、離線語音合成、障礙物偵測、人臉辨識、文字辨識、翻譯、定位與公車資料 |
| `local/glasses`、`local/feature` | 眼鏡相機與動作感測；助理的指令分派與提示音 |
| `local/tools` | 人臉註冊工具、語音指令偵測率測試腳本 |
| `local/shared/models` | 模型清單、取得來源與 SHA-256 校驗碼 |
| `remote` | FastAPI 後端：語意理解、公車方案與到站時間、步行路線、公車車頭辨識、API 金鑰驗證、自動化測試、Cloudflare 與 AWS 部署腳本 |
| `backup` | 端側版（不連網的早期版本）與組員原型，保留作為對照 |
| `docs` | 系統架構、進度、變更紀錄、計畫書與本文件 |

## （四）使用的開源 AI 模型

| 用途 | 模型 | 執行位置 | 授權 |
|---|---|---|---|
| 障礙物偵測（8 類） | `obstacle_yolov8.onnx`，**團隊自行訓練**（YOLOv8n-seg 為基礎） | 眼鏡 | AGPL-3.0（Ultralytics） |
| 公車 LED 看板偵測 | `best.pt`，**團隊自行訓練**（Ultralytics YOLO） | 後端（Cloudflare 版） | AGPL-3.0（Ultralytics） |
| 人臉特徵（512 維） | InsightFace `w600k_mbf`（MobileFaceNet、ArcFace） | 眼鏡 | 僅限非商業研究 |
| 語音指令偵測 | sherpa-onnx zipformer 關鍵詞偵測 | 眼鏡 | 依 sherpa-onnx 模型說明（框架本身為 Apache-2.0） |
| 中文串流語音辨識 | `sherpa-onnx-streaming-zipformer-small-ctc-zh-int8-2025-04-01` | 眼鏡 | 依 sherpa-onnx 模型說明（框架本身為 Apache-2.0） |
| 中文語音合成 | `matcha-icefall-zh-baker`＋HiFi-GAN 聲碼器 | 眼鏡 | 見模型說明 |
| 英文語音合成 | Piper `en_US-amy-medium`（VITS） | 眼鏡 | 見模型說明 |

另外使用 Google ML Kit（人臉偵測、文字辨識、翻譯）、OpenAI `gpt-4o-mini`（意圖解析、聊天）、
Google Cloud Vision（公車號碼辨識），這些是商用服務，不屬於開源模型。

## （五）團隊自行訓練並公開的模型

障礙物偵測模型 `obstacle_yolov8.onnx` 由團隊以 YOLOv8n-seg 為基礎，使用自行標註的影像資料集
（Roboflow：`lin-yung-yi/instancee-segment-_test2` v1）訓練，可辨識行人、汽車、機車、腳踏車、
一般障礙物等 5 類危險物，以及斑馬線、導盲磚、人行道等 3 類導引目標，轉成 ONNX 格式後隨儲存庫公開：

```
local/ai/ai-vision/src/main/assets/obstacle_yolov8.onnx
```

同一資料夾的 `README.md` 記載模型的輸入輸出格式與重新匯出的指令，其他團隊可以直接取用或在此基礎上微調。

## （六）取得與執行方式

1. **下載原始碼**
   ```bash
   git clone https://github.com/mato1321/Guide_Glasses.git
   ```
2. **Android**：以 Android Studio 開啟 `local` 資料夾，建置 `cloudflareDebug`（或 `awsDebug`），分別安裝到眼鏡與手機。
3. **後端**：在 `remote` 資料夾建立 Python 3.12 虛擬環境並安裝 `requirements.txt`，依 `.env.example` 填入金鑰後啟動；
   AWS 版依 `remote/deploy/aws/README.md` 部署。
4. **機密資料**：API 金鑰、簽章與個人資料（人臉照片、定位紀錄）一律不上傳，儲存庫只提供 `.env.example`、
   `keystore.properties.example` 等設定範本。
5. **大型模型**：語音辨識與指令偵測模型檔較大，未收錄於 Git；取得來源與驗證方式記載於 `local/shared/models/README.md`。

## （七）開發紀錄

儲存庫保留完整的 Git 提交紀錄，每一次修改都附上原因與實機測試結果，可追溯功能如何在真實裝置上被驗證與修正
（整理版見 `docs/CHANGELOG.md`）。目前 Android 端約有 420 個單元測試、後端有 73 個自動化測試，全部通過；
每次提交前皆檢查金鑰與個人資料未被加入。
