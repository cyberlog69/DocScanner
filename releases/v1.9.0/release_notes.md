## 🚀 What's New in DocScanner v1.9.0 ("Smart Flows")

DocScanner v1.9.0 introduces **Smart Flows**: powerful multi-page document curation, interactive quadrilateral page re-cropping with perspective warp, temporal smart merge suggestions, and ML Kit OCR baseline auto-rotate correction — all operating **100% on-device and offline**.

---

### 🔁 Multi-Page Reorder & Live Sequence Preview
- **Accessible Page Reorder Dialog**: Reorder multi-page documents effortlessly using intuitive Move Up / Move Down controls and drag indicators.
- **Instant Synchronization**: Automatically re-indexes page sequences, refreshes cover thumbnails, concatenates searchable OCR text, and regenerates the PDF with the new page order.
- **Quick Shortcut**: Direct "Reorder Pages 🔁" shortcut positioned above thumbnail carousels and in the document action menu.

### ✂️ Interactive Quadrilateral Page Re-crop
- **4-Point Perspective Warp**: Adjust document boundaries with touch-draggable corner handles (TL, TR, BR, BL) directly on saved pages without re-scanning.
- **Hardware-Accelerated Warp**: Real-time perspective transformation using Android `Matrix.setPolyToPoly` Canvas projection with convex polygon validation.
- **Full Re-extraction Pipeline**: Re-runs offline OCR, updates cover thumbnails, and rebuilds the searchable PDF in place.

### 🪄 Smart Merge Suggestions
- **Session Proximity Detection**: Detects documents scanned in the same scanning session (<25 minutes) with matching categories or title patterns.
- **1-Tap Collation**: Dismissible banner at the top of the document list lets you merge scattered single-page captures into a cohesive multi-page document with one tap.

### 📐 Auto-Rotate Baseline Correction
- **OCR Text Angle Clustering**: Analyzes text line baselines and clusters angles into 0°, 90°, 180°, and 270° quadrants to detect sideways or upside-down scans.
- **Single-Page & Batch Operations**: Auto-rotate individual pages or auto-rotate all pages in a document upright in one click.

### ⌨️ Hardware Keyboard Navigation & A11y
- **External Keyboard & Tablet Support**: Dedicated shortcuts for power users:
  - `Ctrl+N`: New scan
  - `Ctrl+F`: Search documents
  - `Ctrl+R`: Rotate page 90°
  - `Ctrl+P`: Wi-Fi print document
  - `Ctrl+S` / `Ctrl+E`: Export PDF quality selection
  - `Delete`: Delete active page
  - `←` / `→` or `PageUp` / `PageDown`: Navigate pages
  - `Esc`: Clear search / selection / dismiss

---

### 🛡️ Privacy & Multiplatform Guarantee
- **100% Offline**: Zero cloud round-trips, zero analytics, zero telemetry.
- **Kotlin Multiplatform Core**: Geometric and heuristic algorithms implemented in `shared/commonMain` with full multiplatform parity.

---

### 📦 Release Assets
- **`DocScanner-Android-v1.9.0.apk`**: Standalone Android APK with bundled offline OCR models and OTA updater.
- **`DocScanner-iOS-v1.9.0.ipa`**: Sideloadable iOS application package (for Sideloadly / AltStore / Scarlet).
- **`DocScannerKit-iOS-Framework.zip`**: Multiplatform iOS native release framework binary.
