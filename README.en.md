# InkScan · 墨页

[简体中文](README.md) · **English**　|　[Report an issue](https://github.com/Ark-Ash/InkScan/issues)

**Turn a stack of handwritten notes into a single PDF.** InkScan highlights paper edges, corrects perspective and reduces shadows. Tap the shutter for each page and adjust the edges, crop and filters before saving. Scanning runs on your Android device. No account is required.

**1.1.9-test · 24**　·　Android 8.0+　·　English / 简体中文　·　By [ArkAsh](https://github.com/Ark-Ash)

> **Choose Standard for everyday scanning.** It covers documents, exams and math notes, handwriting removal, printed text recognition and PDF export. **Choose Formula only if you need to select a handwritten math expression and convert it to LaTeX.** Paper detection and scan quality are identical across editions. The Formula model needs about 110 MB of cache on first use.

[Download Standard (16.8 MiB)](https://github.com/Ark-Ash/InkScan/releases/download/v1.1.9-test24/InkScan-1.1.9-test24-Standard.apk) · [All editions and checksums](https://github.com/Ark-Ash/InkScan/releases/tag/v1.1.9-test24) · [Stable release](https://github.com/Ark-Ash/InkScan/releases/latest)

**1.1.9 test**　Capture each page manually. Smart crop detects small sheets and partially visible paper. In Notes mode it can extend visible red rulings over a missing corner. Switch to Keep edges to disable this step.

Import, recognition and export menus now follow the active screen theme.

## From camera to document

| Library | Scan preview | Page edges |
| :---: | :---: | :---: |
| ![Scan or import a file](docs/screenshots/home.png) | ![Check a page before saving](docs/screenshots/preview.png) | ![Magnified corner adjustment](docs/screenshots/edges.png) |
| **Crop** | **Filters** | **All tools** |
| ![Crop a section of a straightened page](docs/screenshots/crop.png) | ![Compare filters for handwriting](docs/screenshots/filters.png) | ![Document and image tools](docs/screenshots/tools.png) |

These screenshots show sample notes from an Android UI test. Camera results depend on lighting, focus and the condition of the paper.

### Scan your first notebook

1. **Frame the page.** Tap **Scan**. Leave space around the paper and tap text to focus. Tap the white shutter to capture a page.
2. **Check the edges.** Use **Edges** to adjust the corners. Choose **Smart crop** or **Keep edges** and use **Rotate** for 0.1° adjustments. Tap **Continue** to save the page and return to the camera.
3. **Check the ink.** Try **Notes** for red ruling and colored annotations, **Pencil** for faint strokes, or the original colors for photos and IDs. Zoom in and compare minus signs, decimal points and superscripts with the original.
4. **Export.** Tap **Save PNG** in the capture preview for a lossless render from the original. HD preview shows the saved JPG dimensions. Long-press a page to save it to your gallery. Select several documents in the library to save every page as a photo, export one PDF per document or merge them into one image PDF in list order.

Open **All tools** to lay out both sides of an ID, split a book spread, stitch a long page or create a signature. Enable **Remove white background** to save a signature as a transparent PNG.

## Choose a build

| Feature | **Standard** | Lite | Formula |
| --- | --- | --- | --- |
| APK size | 16.8 MiB | 1.1 MiB | 118.2 MiB |
| Scanning, editing, signatures, JPG and image PDFs | Yes | Yes | Yes |
| Short equation detection, formula correction and handwriting removal | Yes | Yes | Yes |
| Chinese and English print OCR, searchable PDFs | Yes | No | Yes |
| Word export, simple tables to Excel | Yes | No | Yes |
| Receipt fields, question grouping, key sentences | Yes | No | Yes |
| Selected handwritten equation to LaTeX | No | No | Yes |

All three editions use the same app ID `ink.scan`. Choose one to install. You can set the interface language in Settings. Standard and Formula also let you set the OCR language. Check limits, fractions and scripts against the original.

## Files and privacy

InkScan stores documents in private app storage. Export important files before clearing app data or uninstalling. Originals can contain material outside your crop or beneath a redaction. Check that you are sharing the processed page.

Processing stays on device. InkScan contacts GitHub only when you select **Settings → About InkScan → Check for updates**. Copy the profile and download links offline or tap a link to open it in your browser. Check the receiving app or file location when sharing or saving a document.

## Build from source

Install Python 3, JDK 17 or later, Android SDK Platform 35 and Build Tools 35.0.0. Set `ANDROID_HOME` or `INK_SDK` and put `java`, `javac`, `jar` and `keytool` on your `PATH`. Run one of these commands from the repository root.

```sh
python build.py         # Standard
python build.py --lite  # Lite
python build.py --ai    # Formula
```

The script downloads and verifies dependencies and writes `build/InkScan.apk`. It clears `build/` on every run, so move the first APK elsewhere before building the other variant. The first build generates a local signing key. Back up `.sign/` privately. An APK signed with a different key cannot update an existing installation in place.

[Source](src) · [Tests](test) · [Detailed guide in Chinese](docs/guide.zh-CN.md)

## Third-party components

InkScan uses [Lucide](LUCIDE-LICENSE.txt) icons and [ZXing](ZXING-LICENSE.txt) for QR codes. Standard and Formula include [Tesseract4Android and tessdata_fast](TESSERACT-LICENSE.txt). See the notices for [Leptonica](leptonica_src_leptonica-license.txt-LICENSE.txt), [libpng](libpng_src_LICENSE-LICENSE.txt) and [JPEG](JPEG-LICENSE.txt).

The Formula edition uses [UniMERNet Tiny and ONNX Runtime](ai/MODELS.txt). Paper detection uses a classifier trained on a subset of [SmartDoc 2015](SMARTDOC-LICENSE.txt).

This software is based in part on the work of the Independent JPEG Group.
