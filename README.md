# AqurFish

AqurFish 是一個 `PaperMC 1.21.x` 釣魚插件，將原版釣魚結果替換成 `MythicMobs` 定義的物品或生物，並提供可控的來餌速度與拋物拉回手感。

## 功能特色

- 釣魚獎勵改為 MythicMobs 內容，不再使用原版掉落表。
- 支援 `MYTHIC_ITEM` 與 `MYTHIC_MOB` 兩種獎勵類型。
- 來餌速度可用秒數設定，支援「固定值 + 浮動值」。
- 物品與生物可從浮標位置飛向玩家，保留釣上來的拋物感。
- 已修正收竿重複觸發問題，避免右鍵連點刷獎勵。

## 環境需求

- Java `21`
- Paper `1.21.x`（目前以 `1.21.11` 開發）
- MythicMobs `5.x`（目前以 `5.12.0` 編譯）

## 安裝方式

1. 將 `AqurFish-1.0.0.jar` 放入 `plugins/`。
2. 確認伺服器已安裝 MythicMobs。
3. 啟動伺服器一次，會產生預設設定檔。
4. 修改設定後重啟伺服器。

## 檔案結構

首次啟動後，`plugins/AqurFish/` 會有：

- `config.yml`：全域設定（公告、來餌速度、拋物手感）。
- `rewards/mythic-items.yml`：Mythic 物品獎勵池。
- `rewards/mythic-mobs.yml`：Mythic 生物獎勵池。

## 設定說明

### `config.yml`

`announce-result`
- `true/false`
- 是否在玩家釣到獎勵時顯示訊息。

`bite-speed`
- `enabled`：是否啟用自訂來餌速度。
- `base-seconds`：來餌主等待基準秒數。
- `variance-seconds`：來餌主等待浮動秒數。
- `lure-seconds`：魚靠近後到咬鉤的基準秒數。
- `lure-variance-seconds`：咬鉤階段浮動秒數。
- `apply-lure-enchantment`：是否讓釣竿附魔影響等待時間。
- `rain-influenced`：是否讓下雨影響速度。
- `sky-influenced`：是否讓露天狀態影響速度。

等待時間範圍公式：

- 主等待時間 = `base-seconds ± variance-seconds`
- 咬鉤時間 = `lure-seconds ± lure-variance-seconds`

`reel-animation`
- `enabled`：是否啟用「從浮標飛向玩家」效果。
- `spawn-y-offset`：生成高度微調（相對浮標）。
- `target-y-offset`：飛行目標高度（相對玩家腳下）。
- `max-velocity`：速度上限，避免飛太快。
- `item-horizontal-speed`：物品水平速度。
- `item-vertical-boost`：物品拋物高度。
- `item-pickup-delay-ticks`：物品可撿取延遲。
- `mob-horizontal-speed`：生物水平速度。
- `mob-vertical-boost`：生物拋物高度。

想讓拋物更高：

- 調大 `item-vertical-boost`
- 調大 `mob-vertical-boost`

## 獎勵池格式

### `rewards/mythic-items.yml`

```yml
items:
  - id: ExampleFishItem
    amount: 1
    weight: 80
```

### `rewards/mythic-mobs.yml`

```yml
mobs:
  - id: ExampleFishMob
    amount: 1
    weight: 20
```

欄位說明：

- `id`：MythicMobs 內定義的物品或生物 ID。
- `amount`：數量（物品數量或生物生成隻數）。
- `weight`：權重，用於機率抽選。

## 權重機率計算

`weight` 是相對權重，不是固定百分比。  
例如：

- 物品 A：`weight: 80`
- 生物 B：`weight: 20`

總權重 = `100`，機率約為：

- A = `80%`
- B = `20%`

## 行為說明

- 玩家拋竿後，插件在 `FISHING` 狀態套用來餌速度參數。
- 玩家收竿觸發 `CAUGHT_FISH` 後，原版釣到的實體會被移除。
- 插件會從獎勵池依權重抽出一個獎勵。
- 插件會發放 Mythic 物品或生成 Mythic 生物。
- 若開啟拋物動畫，獎勵會從浮標方向飛向玩家。

## 指令

目前版本沒有提供指令，修改設定後請重啟伺服器套用。

## 常見問題

Q: 為什麼釣不到任何東西？

- 檢查 `rewards/mythic-items.yml` 與 `rewards/mythic-mobs.yml` 是否有資料。
- 檢查 `id` 是否對應 MythicMobs 內實際存在的 ID。
- 權重 `weight` 必須大於 `0`。

Q: 怎麼做出「完全固定」來餌時間？

- 設 `bite-speed.variance-seconds: 0.0`
- 設 `bite-speed.lure-variance-seconds: 0.0`

Q: 不想要拋物動畫，直接給物品/原地生物可以嗎？

- 設 `reel-animation.enabled: false`

## 建置

```powershell
.\gradlew.bat build
```

輸出 jar 位置：

`build/libs/AqurFish-1.0.0.jar`
