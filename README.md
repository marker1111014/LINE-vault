# LINE 檔案庫 (LineFileVault)

專為 Android（實測對象：OPPO A79 5G / Android 15 ColorOS 15）自用打造的 **LINE 下載檔案收歸與檢視工具**。

## 主要功能

- **LINE 一鍵收歸儲存**：註冊為系統「開啟方式（`ACTION_VIEW`）」與「分享（`ACTION_SEND` / `ACTION_SEND_MULTIPLE`）」目標；從 LINE 點開檔案並選擇「LINE 檔案庫」時，立即自動存入本地 `Download/LINE_Vault/`（具備大小 + CRC32 防重複），並在進入預覽時明確提示「已將檔案存入本地」。
- **專注的資料夾視圖**：僅保留 **「LINE 收歸保險箱」** 與 **「我的最愛」** 兩種位置檢視，搭配檔案類型篩選、排序、關鍵字搜尋與個人備註。
- **批量刪除檔案**：長按任一檔案或點擊頂部多選按鈕即可進入多選模式，支援全選與批量刪除。
- **ZIP 與多格式壓縮檔瀏覽器**：
  - 自動偵測 `UTF-8` 與台灣 Windows 常見 `Big5 / MS950` 中文檔名編碼（並支援手動切換 `Shift-JIS` / `GBK`）。
  - 支援加密 ZIP / 7z 密碼解鎖。
  - 免整包解壓即可直接點看壓縮檔內的圖片、PDF、純文字或轉交外部 App；亦可單檔或全部解壓至 `Download/LINE_Vault/Extracted/`（含 Zip Slip 防護）。
  - 支援 `.zip`、`.7z`、`.tar`、`.tar.gz` / `.tgz`、`.tar.bz2`、`.rar`（RAR4；RAR5 提供一鍵外部開啟）。
- **多格式檢視與系統轉開**：
  - 內建雙指縮放圖片瀏覽（Coil）、多頁 PDF 瀏覽（`PdfRenderer`）、純文字檢視（`UTF-8` / `Big5` 切換 + 複製）、影片/音訊播放（Media3 `ExoPlayer`）。
  - Office 文件（`.docx` / `.xlsx` / `.pptx`）及其他格式可透過 `FileProvider` 一鍵呼叫手機已安裝的 App 開啟或分享。
- **極簡方角介面**：全介面採用俐落直角設計（`0dp` 方角）。

## 雲端建置與下載安裝

每次推送到 `main` 分支（或手動觸發 Workflow），GitHub Actions 會自動執行單元測試、建置簽章版 Release APK、驗證簽章並發佈至本儲存庫的 **Releases** 頁面。
