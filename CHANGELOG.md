# Changelog

## Unpublished

### 🛠 Breaking changes

### 🎉 New features

### 🐛 Bug fixes

### 💡 Others

_This version does not introduce any user-facing changes._

## 2026.12.30.2

### 🐛 Bug fixes

- Stop crashing with "Cannot round NaN value" when the view has no width or height. Pages are shown once it has room, at the page they were on.
- Stop crashing inside PDFium when a document is closed while its pages are being drawn.
- Free the open pages of a document when it is closed.

## 2026.12.30.1

### 🎉 New features

- Add `.cropMargins(Boolean)` to crop the blank margins around the content of the pages.

### 🐛 Bug fixes

- Stop a document that was replaced while loading from showing over the newer one.
- Fit pages to the view when it is resized while the document loads.

## 2026.02.03.1

### 🐛 Bug fixes

- Fixes rendering on Android 7 by downgrading `io.legere:pdfiumandroid` to `1.0.32` (#8 by @kishannareshpal)

## 2026.01.07.2

### 🎉 New features

- Add `.autoCenterOnResize(Boolean)` to control whether the view should automatically center when its resized (https://github.com/kishannareshpal/AndroidPdfViewer/pull/7 by @kishannareshpal)

## 2026.01.07.1

### 🐛 Bug fixes

- Ensure `.contentPadding` is taken as `dp` instead of `px` (#5 by @kishannareshpal)

### 💡 Others

- Cut-off `CHANGELOG.md` and archive it to `ORIGINAL_CHANGELOG.md` and maintain a new `CHANGELOG.md` for this fork (by @kishannareshpal)
- Tidy release instructions in `README.md`

## 2026.01.05.5

_This version does not introduce any user-facing changes._

### 💡 Others

- Update README (by @kishannareshpal)

## 2026.01.05.4

_This version does not introduce any user-facing changes._

### 💡 Others

- Revert required kotlin version from `2.3.x` to `2.1.10` because most projects rely on this Kotlin `2.1.x to 2.2.x` still (2dc0597081aa064627163c643532288ad72687fa by @kishannareshpal)

## 2026.01.05.3

_This version does not introduce any user-facing changes._

### 💡 Others

- Update README (05119920f8565987a68f29bc72589a03798b8291 e810c30aab67f2a485f9ffb52e338370b848a27c d9d94eb854d5eead890f01ac4446e9233745d0b8 by @kishannareshpal)

## 2026.01.05.2

### 💡 Others

- Update listener interfaces to `fun interfaces` (https://github.com/kishannareshpal/AndroidPdfViewer/pull/2 by @kishannareshpal)
- Bump internal dependencies (https://github.com/kishannareshpal/AndroidPdfViewer/pull/3 by @kishannareshpal)
- Bump minSdk version (https://github.com/kishannareshpal/AndroidPdfViewer/pull/4 by @kishannareshpal)

## 2026.01.05.1

### 🎉 New features

- Add support for content padding (https://github.com/kishannareshpal/AndroidPdfViewer/pull/1 by @kishannareshpal)

## Older versions

_Please find the archived changelog for older versions at [docs/ORIGINAL_CHANGELOG.md](./docs/ORIGINAL_CHANGELOG.md)_
