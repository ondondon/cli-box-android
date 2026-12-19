# CLI Box

**Android ARM64 · Alpha · 繁體中文**  [下載測試版 APK](https://github.com/ondondon/cli-box-android/releases/tag/v0.1.0-alpha.3) · [跨 App 接入](docs/INTEGRATION.md) · [Build and test](docs/BUILD.md)

CLI Box 是獨立的 Android 工具管理器，用來安裝、啟動和更新 AI 命令列工具，並提供文字分析介面。

**APK 不預載任何 AI CLI、模型或 Linux 執行檔。** 首次啟動不下載工具。每款都要由使用者按「下載安裝」並確認，才會下載所選套件。自動更新和跨 App 接收請求預設關閉。

## 開始使用

1. 在 64 位元 ARM Android 8.0 或以上裝置側載測試版。每款工具建議預留至少 1 GB。安裝期間保持 App 開啟。
2. 在「工具」選擇一款 CLI。第一次會同時下載 PRoot、兩個支援函式庫及 Debian 最小執行環境。無須另裝 Termux，無須 Root。
3. 安裝器會驗證檔案，執行版本檢查後才啟用新版本。在「管理」可測試啟動、登入或設定個人密鑰、選擇模型、更新及移除。
4. 「設定」可開啟每日自動更新。只處理已安裝的 CLI，限充電及非計量網絡，實際時間由 Android 安排。保留上一個版本供回復，回復時會關閉自動更新。

| 工具 | 個人使用方式 | 跨 App |
| --- | --- | --- |
| Codex | 透過官方 app-server 裝置碼登入 ChatGPT，選模型及分析文字 | 前景逐次確認 |
| Claude Code | 個人 Anthropic Console API Key，使用文字模式，獨立計費 | 不提供 |
| OpenCode | 個人 OpenCode Zen API Key，須指定 opencode/ 開頭的模型 ID | 不提供 |

模型清單不保證帳戶擁有使用權。登入、模型供應、地區及計費受供應商規則限制。請先查閱 [OpenAI 支援地區](https://help.openai.com/en/articles/7947663-chatgpt-supported-countries)、[Anthropic 地區政策](https://www.anthropic.com/legal/supported-regions) 及 [Claude Code 使用條款](https://code.claude.com/docs/en/legal-and-compliance)。只在獲支援的地區使用合資格帳戶。Claude 訂閱登入不會提供給第三方應用。

## 複製 Codex 裝置碼

在「工具」選擇 Codex →「管理」→「登入 ChatGPT」。出現裝置碼後，按右邊的「複製」，再按「前往官方登入頁」貼上。請只在自己發起的官方登入頁使用。

只有按掣時才會將當前裝置碼寫入剪貼簿，不會複製網址或其他文字。App 會按 [Android 剪貼簿指引](https://developer.android.com/develop/ui/views/touch-and-input/copy-paste) 標記敏感內容。取消或完成登入會移除按鈕，已複製的內容仍可能保留在系統或鍵盤的剪貼簿歷史。

## 從瀏覽器返回 CLI Box

**由 Alpha 1 或 Alpha 2 更新時直接覆蓋安裝，保留 App 資料。** 如之前已在瀏覽器授權，先到 Codex →「管理」→「檢查登入」。若舊版已留下登入檔案，Alpha 3 會在首次偵測到時向 Codex 確認。只有手機沒有可用登入才需要重新取碼。

- 登入期間會啟動臨時前景服務。瀏覽器完成授權後，從最近使用的 App 返回 CLI Box，或在通知仍顯示時按一下通知。通知不含裝置碼或網址。登入結束或取消後服務會停止。
- 瀏覽器確認授權後，CLI Box 會用新的 Codex 程序檢查本機登入狀態。這項檢查不會發送分析請求，亦不代表帳戶有模型額度。
- 如 Android 關閉了 App，重開後會按未完成登入的時間記錄檢查已保存帳戶，不會自動重新取碼。若授權尚未交回手機，舊裝置碼無法恢復。
- Android 11 或以上若提供相關記錄，復原時會在本機顯示上次因記憶體不足、崩潰或無回應退出的類別。此功能不讀取堆疊或上傳診斷記錄。前景服務仍可能被系統終止。

## 資料與權限

- 工具在手機執行，分析內容會送到供應商雲端，可能附帶環境、指令及工具資訊，並消耗額度。請勿輸入敏感資料。文字介面不提供通用終端。
- Codex 自行管理登入檔。另兩款工具的個人 API Key 用 Android Keystore 加密保存，啟動時經管道交給對應程序。CLI 可能自行保存記錄。解除安裝或登出不會撤銷雲端權限。
- 下載使用 HTTPS。npm 套件檢查登錄站簽署及 SHA-512。PRoot 和 Debian 來源固定版本及 SHA-256。簽署金鑰輪換、來源下架或套件結構改動時可能需要新版 APK。
- 每款 CLI 使用自己的 home，所有工具共用 App 身分。**PRoot 不提供安全隔離**。只安裝信任的工具。Linux 程序使用網絡提供的 DNS 位址，未必沿用 Android 私人 DNS。沒有提供根權限、共享儲存空間或一般 HTTP 代理。
- 開啟「連接」後，其他 App 可以要求查詢 Codex 模型或分析文字。每次都會顯示呼叫方、文字及交回結果的確認畫面。現有 OddsBeam AI v0.6.1 仍只支援 PocketPal，需另行整合。請保留離線模式，勿自動轉送雲端。

## 測試狀態

此版本供側載測試。Android 自 API 29 起限制新目標版本執行私有目錄的下載檔，本專案採用 target 28，未符合 Google Play 上架要求。手機廠商的安全設定、核心限制、背景程序管理或頁面大小可影響啟動。不要關閉裝置安全機制。

已跑 Android 建置、單元測試、APK 驗簽和 ARM64 Linux 相容性測試。尚未驗證 Android 實機、真實登入、付費分析、裝置更新排程及跨 App 操作。詳見 [測試說明](docs/BUILD.md)。

## English

CLI Box is a sideload-only Android ARM64 alpha with a Traditional Chinese interface. The APK contains no AI CLI binaries, model weights or Linux runtime. A user must confirm installation separately for each tool. Automatic updates are opt-in and limited to previously installed tools. Codex supports foreground, user-confirmed Android requests. Analysis uses cloud providers and may incur charges. The ARM64 Linux smoke test does not establish phone compatibility.

## 授權

CLI Box 原創程式碼採用 [MIT](LICENSE)。APK 使用 [XZ for Java](https://github.com/tukaani-project/xz-java) 1.10（0BSD）。按需下載的 [Termux PRoot](https://github.com/termux/proot)、[Debian](https://github.com/debuerreotype/docker-debian-artifacts)、[Codex](https://github.com/openai/codex)、[Claude Code](https://code.claude.com/) 和 [OpenCode](https://opencode.ai/) 等各自保留原有授權及條款。本專案獨立開發，未獲上述品牌背書。
