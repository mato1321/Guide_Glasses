# 自製導盲眼鏡：準備清單、預算、定價與設計藍圖

> 更新日期：2026-12-10
>
> **所有金額都是估算**（新台幣，匯率以 1 美元 ≈ 32 元計），零件價格會隨通路、數量、時間變動，
> 下單前請以實際報價為準。有查到公開價格的會附上來源；其餘是依常見零售行情估計，標示為「估」。
> 功能需求來自 [../SCENARIOS.md](../SCENARIOS.md)。

## 一、為什麼要自製

目前用的 Rokid 眼鏡實測下來有幾個硬傷：**沒有 GPS、沒有 4G、語音辨識與 TTS 框架不能用、電池約 4 小時、
背景限制每次開機都會重設、沒有實體求救鍵、沒有測距感測器**。自製可以把這些一次補齊，也能控制成本和供貨。

## 二、三種設計方案

| | 方案 A：手機運算版 | **方案 B：口袋主機版（建議）** | 方案 C：一體式 |
|---|---|---|---|
| 構造 | 眼鏡只有感測器，用 USB-C 接使用者的 Android 手機，手機負責運算 | 眼鏡（感測器）＋口袋主機（運算、GPS、4G、電池），一條線連接 | 全部塞進鏡框 |
| 眼鏡重量 | 最輕（約 45 g，估） | 輕（約 50 g，估） | 重（80 g 以上，估） |
| 續航 | 看手機 | 8 小時以上（雙 21700 電池，估） | 2～4 小時 |
| 散熱 | 手機處理 | 主機在口袋，不燙臉 | 臉旁發熱，難處理 |
| 成本（量產估） | 最低，約 NT$3,500 | 中，約 NT$8,500 | 高，NT$15,000 以上 |
| 缺點 | 吃手機電、手機型號相容問題多 | 多一條線、一個盒子 | 開發難度最高、需要客製晶片板 |
| 適合 | 低價版、已有好手機的使用者 | **第一代產品** | 第三代以後 |

**建議第一代做方案 B**：主機板選能跑 Android 的 Rockchip RK3588S（內建約 6 TOPS NPU），
現有 `local/` 的 Android 程式可以大部分沿用，只要換掉 Rokid 專屬的部分。

## 三、系統方塊圖（方案 B）

```mermaid
flowchart LR
  subgraph G["眼鏡本體（3D 列印鏡框）"]
    CAM["廣角相機 120°<br/>USB UVC"]
    TOF["ToF 測距<br/>8×8 區域"]
    IMU["IMU 六軸"]
    MIC["MEMS 麥克風 ×2"]
    BC["骨傳導振子 ×2"]
    VIB["震動馬達 左／右"]
    BTN["按鍵：說話、求救"]
    HUB["鏡腳小板<br/>USB Hub＋MCU"]
    CAM & MIC --> HUB
    TOF & IMU & BTN & VIB --> HUB
    HUB --> BC
  end
  subgraph P["口袋主機"]
    SOC["RK3588S 主板<br/>8 GB RAM、NPU<br/>Android"]
    GNSS["GNSS 定位模組"]
    LTE["4G LTE 模組＋SIM"]
    BAT["雙 21700 電池<br/>BMS＋USB-C PD 充電"]
    SOS["求救鍵（備援）"]
    SOC --- GNSS & LTE & SOS
    BAT --> SOC
  end
  HUB <-->|"USB-C 線 1 m<br/>資料＋供電"| SOC
  SOC <-->|"藍牙／Wi-Fi"| PH["手機（選配）<br/>家人 App、設定"]
  SOC <-->|"4G"| CLOUD["remote/ 後端"]
```

## 四、設計藍圖

### 4.1 眼鏡俯視圖

![眼鏡俯視圖](images/glasses_top.svg)

- 相機與 ToF 放在鼻樑上方，朝正前方略向下 10°，同時看得到前方與地面。
- 兩側鏡腳各有一顆麥克風、骨傳導振子與震動馬達：左右震動可以指方向（例如過馬路時偏右就震右邊）。
- 求救鍵在右鏡腳、有凸點，要長按 3 秒才觸發，避免誤按。

### 4.2 眼鏡側視圖

![眼鏡側視圖](images/glasses_side.svg)

- 目標總重 ≤ 55 g，前後配重平衡；電池不放在鏡框裡（散熱與安全）。
- 骨傳導振子貼在顴骨，不塞住耳朵，使用者仍聽得到車聲與環境音。

### 4.3 口袋主機

![口袋主機](images/pocket_unit.svg)

- 外殼約 110 × 70 × 32 mm（估），背面夾子可夾腰帶或放口袋。
- 主機上也有一顆大求救鍵，眼鏡線斷了也能求救。

### 4.4 接線表

| 眼鏡端 | 介面 | 接到 | 備註 |
|---|---|---|---|
| 廣角相機 | USB 2.0 UVC | 鏡腳小板 USB Hub | 用 UVC 避免長 MIPI 排線 |
| MEMS 麥克風 ×2 | I2S → USB 音效（或 USB 麥克風模組） | USB Hub | 雙麥克風做降噪 |
| 骨傳導振子 ×2 | 類比，經 D 類放大器 | USB 音效卡輸出 | |
| IMU、ToF、按鍵、震動馬達 | I2C／GPIO | 鏡腳 MCU（例如 RP2040） | MCU 以 USB CDC 或 HID 回報主機 |
| USB Hub 上行 | USB-C（USB 2.0＋5V） | 口袋主機 | 單線供電與資料 |

### 4.5 軟體沿用

| 現有模組（`local/`） | 自製眼鏡要改的地方 |
|---|---|
| `glasses/glasses-camerax` | 改讀 USB UVC 相機 |
| `glasses/glasses-sensors` | 改讀 MCU 傳來的 IMU、ToF、按鍵 |
| `ai/ai-navigation` | 改用內建 GNSS，手機直連變成選配 |
| `ai/*` 其餘、`core/*`、`feature/*` | 幾乎不用改；YOLO 可改用 RK3588 的 NPU 加速 |
| `companion/` | 改成「家人 App」與設定工具 |

## 五、需要準備的東西

### 5.1 原型零件（一套，方案 B）

**價格是 2026-12-10 實際查到的單件價格**，美元以 1 USD ≈ NT$32 換算。每一項都附上商品連結；
「比價」連結是 BigGo 的台灣比價搜尋，點開後依價格排序，可以看到當天蝦皮、露天、PChome、momo 的最低價。
實測發現台灣平台上的開發板常被加價（例如 Orange Pi 5 在蝦皮有 NT$16,450 的賣場），
所以開發板、感測器建議直接向原廠或國外大型通路（Adafruit、SparkFun、Waveshare）訂購；
台灣買得到合理價格的（相機、Pico、記憶卡、行動電源）就在台灣買。標「估」的是查不到穩定單價、依行情估計的項目。

| # | 項目 | 建議商品（連結） | 單價 | 數量 | 小計（NT$） | 比價 |
|---|---|---|---|---|---|---|
| 1 | 主機板 RK3588S、8 GB、6 TOPS NPU | [Radxa ROCK 5C 8GB（ameriDroid）](https://ameridroid.com/products/radxa-rock-5c-8gb) | US$108.95 | 1 | 3,486 | [BigGo](https://biggo.com.tw/s/rock%205c) |
| 1' | （替代）Orange Pi 5 8GB，含 5V/4A 電源 | [Amazon](https://www.amazon.com/dp/B0BN17BRYY) | US$195.99 | — | — | [BigGo](https://biggo.com.tw/s/orange%20pi%205) |
| 2 | 系統儲存：高耐久 microSD 64 GB | [SanDisk High Endurance 64GB（momo）](https://www.momoshop.com.tw/product/6623475) | NT$949 | 1 | 949 | [BigGo](https://biggo.com.tw/s/sandisk%20high%20endurance%2064gb) |
| 3 | 散熱片＋小風扇 | 依主機板選原廠散熱套件 | 估 NT$300 | 1 | 300 | [BigGo](https://biggo.com.tw/s/rock%205c%20heatsink) |
| 4 | GNSS 定位（u-blox MAX-M10S） | [SparkFun GPS-18037](https://www.sparkfun.com/sparkfun-gnss-receiver-breakout-max-m10s-qwiic.html) | US$45.95 | 1 | 1,470 | [BigGo](https://biggo.com.tw/s/max-m10s) |
| 5 | GNSS 天線（被動式陶瓷，u.FL） | 搭配 4 號的 SMA 轉接或小型陶瓷天線 | 估 NT$150 | 1 | 150 | [BigGo](https://biggo.com.tw/s/gps%20%E9%99%B6%E7%93%B7%E5%A4%A9%E7%B7%9A%20ipex) |
| 6 | 4G LTE Cat-4 模組（含台灣 B1/B3/B7/B8/B28） | [Waveshare Quectel EG25-G mPCIe](https://www.waveshare.com/eg25-g-mpcie.htm) | US$79.99 | 1 | 2,560 | [BigGo](https://biggo.com.tw/s/eg25-g) |
| 7 | mPCIe 轉 USB 轉接板＋SIM 卡座 | 依 6 號選相容轉接板 | 估 NT$400 | 1 | 400 | [BigGo](https://biggo.com.tw/s/mini%20pcie%20%E8%BD%89%20usb%204g) |
| 8 | 4G 軟性天線（IPEX） | [SparkFun WRL-17841](https://www.sparkfun.com/wide-band-4g-lte-internal-lora-antenna.html) | US$2.50 | 2 | 160 | [BigGo](https://biggo.com.tw/s/4g%20fpc%20%E5%A4%A9%E7%B7%9A%20ipex) |
| 9 | 電源：10,000 mAh 行動電源（原型先用現成品，安全又有認證） | [小米 自帶線行動電源 10000 口袋版（PChome）](https://24h.pchome.com.tw/prod/DYAO44-A900HTK3V) | NT$549 | 1 | 549 | [BigGo](https://biggo.com.tw/s/%E5%B0%8F%E7%B1%B3%E8%A1%8C%E5%8B%95%E9%9B%BB%E6%BA%90%2010000) |
| 10 | 廣角相機（USB UVC，115°，800 萬畫素） | [Arducam IMX179 USB 115°](https://www.arducam.com/product/8mp-imx179-usb-camera-module-with-wide-angle-115h-m12-lens-for-windows-linux-android-and-mac-os/) | US$59.99 | 1 | 1,920 | [BigGo](https://biggo.com.tw/s/arducam%20usb%20camera) |
| 10' | （替代）樹莓派 Camera Module 3 Wide（CSI 介面，需短排線） | [天瓏](https://www.tenlong.com.tw/products/10720000874) | NT$1,519 | — | — | [BigGo](https://biggo.com.tw/s/camera%20module%203%20wide) |
| 11 | ToF 8×8 測距（VL53L5CX） | [Adafruit 6503](https://www.adafruit.com/product/6503) | US$19.95 | 1 | 638 | [BigGo](https://biggo.com.tw/s/vl53l5cx) |
| 12 | IMU 六軸（LSM6DSOX） | [Adafruit 4438](https://www.adafruit.com/products/4438) | US$11.95 | 1 | 382 | [BigGo](https://biggo.com.tw/s/lsm6dsox) |
| 13 | MEMS 麥克風（PDM） | [Adafruit 3492](https://www.adafruit.com/products/3492) | US$4.95 | 2 | 317 | [BigGo](https://biggo.com.tw/s/pdm%20mems%20%E9%BA%A5%E5%85%8B%E9%A2%A8) |
| 14 | 骨傳導振子（8Ω 1W） | [Adafruit 1674](https://www.adafruit.com/product/1674) | US$8.95 | 2 | 573 | [BigGo](https://biggo.com.tw/s/%E9%AA%A8%E5%82%B3%E5%B0%8E%20%E6%8C%AF%E5%AD%90) |
| 15 | I2S D 類放大器（MAX98357A） | [Adafruit 3006](https://www.adafruit.com/products/3006) | US$5.95 | 2 | 381 | [BigGo](https://biggo.com.tw/s/max98357a) |
| 16 | 震動馬達 | [Adafruit 1201](https://www.adafruit.com/product/1201) | US$1.95 | 2 | 125 | [BigGo](https://biggo.com.tw/s/%E9%9C%87%E5%8B%95%E9%A6%AC%E9%81%94%20%E6%89%81%E5%B9%B3) |
| 17 | 鏡腳 MCU（RP2040，整合感測器、麥克風、按鍵、震動） | [Raspberry Pi Pico W（天瓏）](https://www.tenlong.com.tw/products/10210000918) | NT$342 | 1 | 342 | [BigGo](https://biggo.com.tw/s/raspberry%20pi%20pico) |
| 18 | 小型 USB Hub 板（相機＋MCU 共用一條線） | 依尺寸挑選 | 估 NT$250 | 1 | 250 | [BigGo](https://biggo.com.tw/s/usb%20hub%20%E6%A8%A1%E7%B5%84) |
| 19 | 按鍵、LED、凸點貼 | 一般電子材料行 | 估 NT$150 | 1 組 | 150 | [BigGo](https://biggo.com.tw/s/%E8%BC%95%E8%A7%B8%E9%96%8B%E9%97%9C) |
| 20 | 鏡腳小板打樣＋SMT（5 片） | [JLCPCB 組裝報價](https://jlcpcb.com/help/article/pcb-assembly-price)：設定費 US$8.18、鋼板 US$1.53，另加板費與零件 | 估 NT$1,000 | 1 | 1,000 | — |
| 21 | 高柔性 USB-C 線 1 m | 一般 3C 通路 | 估 NT$300 | 1 | 300 | [BigGo](https://biggo.com.tw/s/usb-c%20%E5%BD%88%E7%B0%A7%E7%B7%9A) |
| 22 | 鏡框 3D 列印（SLS 尼龍代工） | 台灣 3D 列印代工 | 估 NT$1,200 | 1 | 1,200 | [BigGo](https://biggo.com.tw/s/sls%203d%E5%88%97%E5%8D%B0%E4%BB%A3%E5%B7%A5) |
| 23 | 主機外殼（自己 FDM 列印的線材費） | — | 估 NT$200 | 1 | 200 | — |
| 24 | 螺絲、熱縮套、鼻墊、鏡片 | — | 估 NT$500 | 1 組 | 500 | — |
| 25 | 國際運費、關稅（攤提到每套） | Adafruit、SparkFun、Waveshare 合併下單 | 估 NT$1,000 | 1 | 1,000 | — |
| | **合計** | | | | **約 19,300** | |

比原本的估計（約 14,750）貴了約 4,500 元，主要是**主機板與 4G 模組實際價格比預期高**。可以省錢的地方：

- 先不裝 4G（第 6～8 項，省約 3,100 元），原型階段用手機熱點上網。
- 主機板改用 Radxa Zero 3W（RK3566，郵票大小，US$15 起；[ameriDroid](https://ameridroid.com/collections/vendors/products/radxa-zero-3w) 4GB 版 US$41.95），NPU 較弱但便宜很多，適合方案 A 或低階版。
- 相機改用 10' 的 Camera Module 3 Wide（NT$1,519），但要改用 CSI 短排線，主機要靠近相機。
### 5.2 工具與設備（一次性）

| 項目 | 金額（估） | 備註 |
|---|---|---|
| 3D 印表機（FDM，入門級） | 12,000～20,000 | 外型試做；最終版送 SLS 代工 |
| 溫控烙鐵、熱風槍 | 4,000 | |
| 三用電表、邏輯分析儀、USB 電流表 | 2,000 | |
| 可調電源供應器 | 2,500 | |
| 電池安全箱、防火袋 | 1,000 | 鋰電池實驗一定要有 |
| 各式模組、麵包板、杜邦線 | 3,000 | |
| **合計** | **約 25,000～33,000** | |

### 5.3 原型階段總預算

| 項目 | 金額（估） |
|---|---|
| 原型 3 套（開發、測試、展示各一）＋20% 備品 | 約 69,500 |
| 工具與設備 | 約 30,000 |
| PCB 改版 2～3 次 | 約 10,000 |
| 試用者交通、保險、禮品（5 位視障朋友） | 約 15,000 |
| 雲端與 API（半年） | 約 10,000 |
| 預備金 15% | 約 20,000 |
| **原型階段合計** | **約 15.5 萬** |

## 六、量產成本（估，1,000 台）

量產時改用客製主機板（RK3588S 核心模組）、射出成型外殼，單價會比原型低很多。

| 項目 | 每台（估） |
|---|---|
| 電子零件 BOM（核心模組、感測器、通訊、電池） | 5,800 |
| 鏡框與主機殼（射出成型＋表面處理） | 500 |
| 組裝、燒錄、測試 | 800 |
| 包裝、點字／語音說明、配件（充電器、線、夾子） | 400 |
| 保固準備金（約售價的 2%） | 600 |
| 物流與倉儲 | 200 |
| SIM 卡第一年數據（低流量方案） | 300 |
| **每台變動成本** | **約 8,600** |

### 一次性費用（量產前）

| 項目 | 金額（估） | 備註 |
|---|---|---|
| 工業設計與人因設計 | 50～100 萬 | 外型、重量配置、配戴舒適度 |
| 模具（鏡框、主機殼、按鍵） | 80～150 萬 | |
| 電路設計與 EVT／DVT 打樣 | 60～100 萬 | |
| 認證：NCC 射頻、BSMI、電池、SAR | 40～80 萬 | 有 4G 模組要做 SAR，費用較高 |
| 首批備料（1,000 台 × 約 6,300） | 約 630 萬 | 營運資金，賣出後回收 |
| **一次性合計（不含備料）** | **約 230～430 萬** | |

## 七、要賣多少才不會虧錢

### 7.1 參考市場價格

| 產品 | 價格 | 來源 |
|---|---|---|
| Envision Glasses | US$1,899～3,499（約 NT$61,000～112,000） | onedayadvisor（2026-12） |
| OrCam MyEye 3 Pro | US$3,689～4,490（約 NT$118,000～144,000） | 同上 |
| Ally Solos Glasses | US$699（約 NT$22,000，含一年服務） | 同上 |
| Ray-Ban Meta（一般消費型，可搭配 Be My Eyes） | US$379～449（約 NT$12,000～14,000） | 同上 |

台灣的身障輔具補助目前**沒有「智慧導盲眼鏡」這個項目**。相近項目的補助上限（低收入戶全額，中低收入 75%、一般戶 50%）：
可攜式擴視機 40,000 元、視障用螢幕報讀軟體 12,000 元、語音手機（智慧型）8,000 元、聽書機 3,500 元
（臺北榮總輔具補助資源手冊，2023 版）。爭取列入補助項目，是能不能大量銷售的關鍵之一。

### 7.2 損益平衡計算

假設：

- 每台變動成本 **NT$8,600**（上表）。
- 通路抽成 **20%**（輔具商、視障團體、電商平台）；直營銷售則為 0。
- 第一年固定成本 **NT$800 萬**：一次性費用取中間值 330 萬，加上營運 470 萬（4 位全職人員、辦公、雲端、行銷、保險）。
- 售價含一年雲端服務；第二年起訂閱 NT$299／月，雲端與 API 成本約 NT$80／月。

| 售價 | 扣通路後收入 | 每台毛利 | 第一年要賣幾台才打平 | 毛利率 |
|---|---|---|---|---|
| NT$19,900 | 15,920 | 7,320 | **約 1,093 台** | 46% |
| NT$24,900 | 19,920 | 11,320 | **約 707 台** | 57% |
| **NT$29,900（建議）** | 23,920 | 15,320 | **約 523 台** | 64% |
| NT$39,900 | 31,920 | 23,320 | **約 344 台** | 73% |

公式：打平台數 = 第一年固定成本 ÷（售價 ×（1 − 通路抽成）− 每台變動成本）。

**建議售價 NT$29,900**：約是 Envision 入門款的一半，又比一般消費型智慧眼鏡多了導航、公車、離線安全功能；
若能爭取到 50% 補助，使用者自付約 NT$15,000。

### 7.3 訂閱收入

第二年起每位使用者每月貢獻約 NT$219（299 − 80）。1,000 位訂閱者一年約 **NT$263 萬**，可以負擔約一半的營運固定成本。

### 7.4 市場規模的現實檢查

⚠️ 台灣領有身障證明的視覺障礙者約 5～6 萬人（請以衛福部最新統計核對），再加上未領證的低視能長者。
賣到 523 台，大約是視障人口的 1%，第一年就做到並不容易。所以要同時準備：

- **B2B／B2G**：視障協會、重建院、特教學校、地方政府的採購與租借計畫。
- **租用方案**：月租 NT$990，降低門檻。
- **海外**：中文市場（港、星、馬）與英文市場（語音與地圖已支援英文）。
- **方案 A 低價版**：用使用者自己的手機運算，售價 NT$9,900～12,900。

## 八、開發時程

```mermaid
gantt
  dateFormat YYYY-MM-DD
  title 自製眼鏡開發時程（估）
  axisFormat %Y-%m
  tickInterval 1month
  section 原型
  零件採購與麵包板驗證         :p1, 2027-01-04, 30d
  鏡框 3D 列印與配戴測試       :p2, after p1, 30d
  Android 移植（相機、感測、GNSS）:p3, after p1, 45d
  原型 3 套完成、視障朋友試用   :p4, after p3, 30d
  section 工程驗證 EVT
  客製電路板、主機外殼          :e1, after p4, 45d
  section 設計驗證 DVT
  工業設計、模具、認證預測      :d1, after e1, 60d
  section 量產驗證 PVT
  正式認證、小量試產 100 台     :v1, after d1, 60d
```

| 階段 | 產出 | 驗收標準 |
|---|---|---|
| 原型 | 3 套可戴的眼鏡＋口袋主機 | 現有所有功能都能在新硬體上跑；連續使用 6 小時 |
| EVT | 客製電路板 | 重量 ≤ 55 g、續航 ≥ 8 小時、跌落 1 m 不壞 |
| DVT | 量產外觀、模具 | 5 位以上視障者試用一週，舒適度與易用性達標 |
| PVT | 100 台試產 | 良率 ≥ 95%，取得 NCC 與 BSMI |

## 九、風險

| 風險 | 對策 |
|---|---|
| 鋰電池安全（起火、膨脹） | 選有認證的電芯與 BMS；主機外殼留洩壓；不在鏡框內放大電池 |
| 臉部發熱 | 運算放口袋主機，眼鏡只放感測器 |
| 線材斷裂 | 高柔性線、可替換接頭、鏡腳出線處做應力消除 |
| 主板停產或缺貨 | 選有長期供貨承諾的核心模組；軟體保持可移植 |
| 自訓模型不夠準 | 持續蒐集資料；過馬路類功能只做警示 |
| 認證被退件 | 用已認證的 4G／Wi-Fi 模組，縮短認證範圍；先做預測試 |

## 資料來源

- [Radxa Zero 3W 售價 US$15 起（Hackster）](https://www.hackster.io/news/radxa-unveils-the-npu-equipped-zero-3w-and-wired-ethernet-zero-3e-sbcs-starting-at-15-c8ab512961c0)、[Radxa 官網規格](https://radxa.com/products/zeros/zero3w)
- [Orange Pi 5（RK3588S）首發 US$60 起（CNX Software）](https://www.cnx-software.com/2022/11/11/orange-pi-5-most-affordable-rockchip-rk3588s-sbc/)
- [視障智慧眼鏡價格比較，2026-12 查核（onedayadvisor）](https://www.onedayadvisor.com/2026/08/best-smart-glasses-for-visually.html)
- [身心障礙者輔具費用補助資源手冊（臺北榮總，2023 版）](https://wd.vghtpe.gov.tw/rc/files/%E8%BA%AB%E5%BF%83%E9%9A%9C%E7%A4%99%E8%80%85%E8%BC%94%E5%85%B7%E8%B2%BB%E7%94%A8%E8%A3%9C%E5%8A%A9%E8%B3%87%E6%BA%90%E6%89%8B%E5%86%8A-1120417%E7%89%88.pdf)
