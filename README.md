# OOS eSIM Bridge

正體中文 | [English](README.en.md)

讓 OxygenOS 16 原廠的「SIM 和 eSIM 卡設定」直接管理插在實體卡槽裡的可拔 eSIM 卡（removable eUICC，例如 9eSIM 這類卡）。

LSPosed 模組，libxposed API 102，作用域 `com.android.phone`。後端用系統原廠的 eSIM 管理員（Google `com.google.android.euicc`），不需要 OpenEUICC。

## 為什麼要這個

OOS 的 eSIM 頁是照「機身有內建 eSIM 晶片，靠 GPIO 把卡槽 2 切過去」設計的：

- 頁面上的「eSIM」總開關其實是那個 GPIO。總開關關著，下面的 profile 全部變灰，不能切換。
- 打開總開關會讓卡槽 2 的實體卡消失。機身沒有晶片的話（例如國行硬體刷國際版韌體），卡槽 2 就空了，頁面上還關不回去。
- 「SIM 卡」區只列實體卡，卡槽裡是可拔 eSIM 卡時顯示「無 SIM 卡」。
- 刪除、編輯模式也都綁在總開關上。

系統其實讀得到可拔卡上的 profile（標準 API `EuiccManager`／`EuiccService`），只是原廠頁面不讓你用。這個模組把頁面接到標準 API 上。

## 功能

自動偵測可拔 eSIM 卡：`TelephonyManager.getUiccCardsInfo()` 裡 `isEuicc() && isRemovable()` 的卡。只有這張卡上的 profile 會被接手，實體卡和內建晶片照原廠流程。

- profile 列表不變灰，開關直接切換（`EuiccManager.createForCardId(卡).switchToSubscription`）。
- 「SIM 卡」區把卡槽裡啟用中的 eSIM profile 顯示出來，那一列的開關等於停用這個 profile。
- 「新增 eSIM」一直顯示，走原廠的下載流程。
- 編輯模式：「編輯／取消」按鈕照常出現，刪除走原廠的確認框和進度框，最後一步改成 `deleteSubscription`。
- 「行動網路」頁的 eSIM 入口照常出現。
- 沒有內建晶片時藏起總開關，避免誤按把卡槽 2 切斷。判斷方式：`persist.sys.oplus.radio.esim.eid` 是空的（OPLUS 讀到內建晶片的 EID 才會存），而且 GPIO 目前是 0。GPIO 已經是 1 時不藏，留著讓你關回來。
- 改名、「關於本機」的 EID 原廠本來就能用，不需要 hook。

切換、下載、刪除的結果都沿用原廠的完成廣播，成功或失敗的提示是原廠的畫面。

## 測試環境

| 項目 | 版本 |
|---|---|
| 手機 | OnePlus 13（國行 PJZ110 硬體，刷國際版 CPH2653） |
| 系統 | OxygenOS 16.0.10.600(EX01) |
| TeleService（`com.android.phone`） | 16.30.0 |
| LSPosed | 2.2.2（7954） |
| Root | KernelSU |
| 可拔 eSIM 卡 | SGP.22 2.2.2、BPP 2.3.1 |

實測通過：切換 profile、從「新增 eSIM」下載（Saily）、掃電信商給的 QR code 下載（台灣大哥大支援 SUCI 的 5G SA eSIM，換卡後 5G SA 正常）、改名、EID 顯示、編輯模式裡的刪除（刪掉換卡後失效的舊 profile）。

## 支援的 TeleService 版本

hook 的類別、欄位、方法是 TeleService（`com.android.phone`）混淆後的名字，每個系統大版本都會變。對照表在 `Names.java`，模組載入時逐份試，所有項目都對得上的那份才採用，日誌會寫 `using name table: ...`。

| 系統版本 | TeleService | 狀態 |
|---|---|---|
| OxygenOS 16.0.10.600 | 16.30.0 | 手機上實測 |
| ColorOS 17.0.0.102 | 17.7.10 | 從韌體的 TeleService 用 dexdump 核對過名稱（30 項全對上），還沒上機 |

都對不上時模組什麼都不掛，原廠頁面照舊，不會讓電話服務閃退。

### 新版本怎麼對名稱

從韌體解出 `system_ext/priv-app/TeleService/TeleService.apk`，用 jadx 反編譯，靠原廠留下的日誌字串找到每一項，再用 `dexdump` 確認真實名稱和簽章（jadx 會改掉部分名稱）：

| 項目 | 找法 |
|---|---|
| profile 列表 adapter、綁定方法 | 字串 `ProfileListAdapter  onBindViewHolder` |
| profile item、總開關狀態方法 | adapter 綁定方法裡讀的 item 類別，和回傳 `Integer` 的 static 方法 |
| 列表開關回呼 | `onSwitchClick  open=`（`esim.settings.n.a`） |
| 依總開關更新畫面、重整列表 | `changeEnableEsimSwitch type:3`、`refreshEsimList()`（`EsimSettingsControl`） |
| 進度框、編輯模式、右側文字 | 上面兩個方法裡呼叫的 fragment 方法；關進度框是 `dismissProcessDialog:` |
| isLPAEnabled | `isLPAEnabled: `（`esim.ability.g`） |
| 刪除任務 | `delete_task`（`esim.ability.c`） |
| 「SIM 卡」區列表、SIM 列、SIM 列開關 | `addDefaultSimInfo subId=`（`esim.ability.b`），`mSimInfoAdapter navigateToSiminfoActivity` 旁邊呼叫的 `esim.settings.o.a` |

找齊後在 `Names.java` 加一份，放進 `TABLES`。

## 安裝

1. 從 Releases 下載 APK 安裝。
2. LSPosed 裡啟用「OOS eSIM 橋接」，作用域勾 `com.android.phone`。
3. 重啟電話服務讓模組載入（兩張卡會斷線約 10 秒）：

   ```sh
   adb shell su -c 'kill $(pidof com.android.phone)'
   ```

   或者直接重開機。
4. 系統的 eSIM 後端要是原廠的 Google eSIM 管理員。檢查：

   ```sh
   adb shell dumpsys econtroller | grep mSelectedComponent
   # 應該是 com.android.euicc.service.EuiccServiceImpl
   ```

## 如果你用 OpenEUICC

不需要。但如果裝了特權版 OpenEUICC 並讓它當系統後端，模組也可以掛進 `im.angry.openeuicc`（作用域多勾它）：OpenEUICC 的 `shouldIgnoreSlot` 只要系統回報有「不可拔的 eUICC」就會略過所有可拔卡，韌體回報一顆不存在的內建晶片時，系統對可拔卡的請求會全部失敗。模組把它改成只略過非 eUICC 的卡槽。已安裝版本有混淆，用方法簽章找，不寫死名稱。

## 卡槽 2 被切到內建晶片時怎麼救

總開關被打開、卡槽 2 的實體卡消失，頁面上又關不掉時，可以叫 OPLUS 框架自己跑一次完整的關閉流程，不用重開機：

```sh
# 先讓 HAL 的 GPIO 跟目前狀態一致（controller 看到「要求值等於目前值」會直接 return）
adb shell su -c 'service call vendor.oplus.hardware.esim.IOplusEsim/default 3 i32 1'
# 再叫框架關閉：UIM 斷電、GPIO 0、數據機設定、UIM 上電
adb shell su -c 'service call oplus_telephony_ext 26 i32 0'
```

`IOplusEsim` 的呼叫號碼：1 `getEsimGpio`、3 `setEsimGpio(int)`、4 `setHotswap`、5 `setUimPower(int)`。`setUimPower` 會斷卡片的電，不要亂叫。`oplus_telephony_ext` 的 26 是 `changeEsimStatus(int)`。號碼都是 OxygenOS 16.0.10.600 上的。只叫 `setEsimGpio(0)` 不夠，數據機那邊還記得卡槽 2 是 eSIM。

## 編譯

不用 Gradle，需要 Android SDK（build-tools 37.0.0、platform android-36）和 JDK 17 以上：

```sh
./build.sh            # 產出 out/esim_bridge.apk
```

`build.sh` 會從 Maven Central 下載 libxposed API 102（只用來編譯，不打包進 APK），用 `~/.android/debug.keystore` 簽章。換金鑰設 `KEYSTORE` 環境變數。

## 檔案

- `src/dev/op13/esimbridge/Entry.java`：全部的 hook。
- `src/dev/op13/esimbridge/Names.java`：TeleService 混淆名稱對照表（16、17）。
- `meta/META-INF/xposed/`：libxposed 的 `module.prop`、`scope.list`、`java_init.list`。
- `AndroidManifest.xml`、`res/`：模組名稱和說明。
- `build.sh`：編譯腳本。
