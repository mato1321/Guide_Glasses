# 說明文件

| 文件 | 內容 |
|---|---|
| [ARCHITECTURE.md](ARCHITECTURE.md) | 系統架構圖：三端分工、三個版本、眼鏡內部流程、模組相依、後端 API、定位與搭公車流程 |
| [STATUS_AND_GOALS.md](STATUS_AND_GOALS.md) | 目前進度與目標、AWS 版能不能用、已知問題 |
| [CHANGELOG.md](CHANGELOG.md) | 什麼時候改了什麼 |
| [FULL_VOICE_PLAN.md](FULL_VOICE_PLAN.md) | 計畫書：讓視障者從出門到回家都能只靠眼鏡、全語音 |
| [COMPETITION_QA.md](COMPETITION_QA.md) | 創業、AI、創新比賽可能被問的問題與建議回答 |
| [OPEN_SOURCE_AI_EVIDENCE.md](OPEN_SOURCE_AI_EVIDENCE.md) | 開源 AI 模型應用組佐證文件 |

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
