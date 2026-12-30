## DocScanner v1.9.2 — Multi-Page Scan & Append Fix

This patch release fixes a data-loss bug where multi-page scans or newly appended
scans could leave only the latest page images in the document preview.

### Scanning fixes

- **All scanned pages are kept.** Appending pages to an existing document now updates
  the document row in place instead of replacing it, so the database foreign-key
  cascade no longer deletes previously saved pages.
- **Fresh scans get their own document.** Starting a new scan from the document list
  now navigates without a placeholder document ID, so new scans create a separate
  document and show the rename dialog as expected.
- **Page files cannot overwrite each other.** New page indexes are calculated from
  the highest existing page index, and image files use unique names if a file
  already exists.
- **Gallery page appends use the same safe indexing**, so adding pages from the
  gallery continues after the last existing page.

### Verification

- Shared and Android unit tests pass.
- Verified on a vivo I2306 with multi-page gallery import, adding pages to an
  existing document, multi-page "Scan More Pages (Camera)" via ML Kit, and a fresh
  multi-page scan. The document list showed separate 2-page and 6-page documents
  with all prior pages preserved.

### Release assets

- `DocScanner-Android-v1.9.2.apk`
