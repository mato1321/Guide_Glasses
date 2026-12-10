# 說明文件

| 文件 | PDF | 內容 |
|---|---|---|
| [ARCHITECTURE.md](ARCHITECTURE.md) | [PDF](pdf/ARCHITECTURE.pdf) | 系統架構圖：三端分工、三個版本、眼鏡內部流程、模組相依、後端 API、定位與搭公車流程 |
| [STATUS_AND_GOALS.md](STATUS_AND_GOALS.md) | [PDF](pdf/STATUS_AND_GOALS.pdf) | 目前進度與目標、AWS 版能不能用、已知問題 |
| [CHANGELOG.md](CHANGELOG.md) | [PDF](pdf/CHANGELOG.pdf) | 什麼時候改了什麼 |
| [FULL_VOICE_PLAN.md](FULL_VOICE_PLAN.md) | [PDF](pdf/FULL_VOICE_PLAN.pdf) | 計畫書：讓視障者從出門到回家都能只靠眼鏡、全語音 |
| [COMPETITION_QA.md](COMPETITION_QA.md) | [PDF](pdf/COMPETITION_QA.pdf) | 創業、AI、創新比賽可能被問的問題與建議回答 |
| [OPEN_SOURCE_AI_EVIDENCE.md](OPEN_SOURCE_AI_EVIDENCE.md) | [PDF](pdf/OPEN_SOURCE_AI_EVIDENCE.pdf) | 開源 AI 模型應用組佐證文件 |

每份文件都有 PDF 版，放在 [`pdf/`](pdf/) 資料夾（修改 .md 後要重新產生，見文末）。

操作與部署說明放在程式旁邊：

- 專案介紹、安裝與使用：根目錄 [README.zh-TW.md](../README.zh-TW.md)
- 眼鏡與手機 App：[local/README.md](../local/README.md)、人臉註冊工具 [local/tools/README.md](../local/tools/README.md)
- 後端：[remote/README.md](../remote/README.md)、[Cloudflare 部署](../remote/deploy/cloudflare/README.md)、[AWS 部署](../remote/deploy/aws/README.md)

## 舊文件

2026-12-10 以前的文件（專題計畫書、心得、操作卡 PDF、裝置實測紀錄 DEVICE_FINDINGS、開發者指南等）已從這個資料夾刪除，
但仍保存在 git 歷史中。程式註解裡提到的 `docs/DEVICE_FINDINGS.md`、`docs/TASKS.md` 等就是這些舊文件。要取回：

```bash
git show fff08ef:docs/DEVICE_FINDINGS.md          # 看單一檔案
git checkout fff08ef -- docs/                      # 把整個舊 docs 資料夾拿回來
```

## 重新產生 PDF

PDF 由 .md 轉成：pandoc 轉 HTML、mermaid.js 畫圖、Chrome 無頭模式列印，中文字型用 Noto Sans CJK TC。
修改 .md 之後，請 Claude 重新產生，或自行用同樣的流程轉檔。
