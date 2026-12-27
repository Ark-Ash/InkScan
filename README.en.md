# InkScan · 墨页

[简体中文](README.md) · **English**　|　[Report an issue](https://github.com/Ark-Ash/InkScan/issues)

**Turn a stack of handwritten notes into a single PDF.** InkScan captures pages as you turn them, corrects perspective and reduces shadows on paper. You can adjust the edges, crop a section and compare filters before saving. Scanning and image processing run on your Android device. No account is required.

**1.1**　·　Android 8.0+　·　English / 简体中文　·　By [ArkAsh](https://github.com/Ark-Ash)

## From camera to document

| Library | Scan preview | Page edges |
| :---: | :---: | :---: |
| ![Scan or import a file](docs/screenshots/home.png) | ![Check a page before saving](docs/screenshots/preview.png) | ![Magnified corner adjustment](docs/screenshots/edges.png) |
| **Crop** | **Filters** | **All tools** |
| ![Crop a section of a straightened page](docs/screenshots/crop.png) | ![Compare filters for handwriting](docs/screenshots/filters.png) | ![Document and image tools](docs/screenshots/tools.png) |

These screenshots show sample notes from an Android UI test. Camera results depend on lighting, focus and the condition of the paper.

### Scan your first notebook

1. **Frame the page.** Tap **EN → English** on the home screen, then **Scan**. Leave a little space around each edge and tap a line of text to focus. Wait for the page count to increase before turning the page. Use the shutter for blank or nearly identical pages.
2. **Check the edges.** Manual shots and single-page auto captures open a preview. Use **Edges** to adjust the four corners. Choose **Smart crop** or **Keep edges** and use **Rotate** for 0.1° adjustments. Continuous auto capture saves each page directly. Tap the last thumbnail to review it.
3. **Check the ink.** Try **Notes** for red ruling and colored annotations, **Pencil** for faint strokes, or the original colors for photos and IDs. Zoom in and compare minus signs, decimal points and superscripts with the original.
4. **Export.** Tap **Save PNG** in the capture preview for a lossless render from the original. HD preview shows the saved JPG dimensions. Long-press a page to save it to your gallery. Select several documents in the library to save every page as a photo, export one PDF per document or merge them into one image PDF in list order.

Open **All tools** to lay out both sides of an ID, split a book spread, stitch a long page or create a signature. Enable **Remove white background** to save a signature as a transparent PNG.

## Choose a build

| Feature | Standard | Lite |
| --- | --- | --- |
| Auto capture, note enhancement, cropping and signatures | On device | On device |
| JPG and image PDF export | Yes | Yes |
| Printed Simplified Chinese and English OCR | Bundled offline models | Requires your own vision API |
| On-device Word export, simple tables to Excel and searchable PDFs | Yes | No |

Standard can extract printed equation lines, find receipt fields, group questions for manual selection and pick key sentences offline. Translation requires a compatible translation app or your own provider. Both editions can remove colored marks and manually erase answers on a practice copy.

Handwriting enhancement improves the image. The offline OCR models are intended for printed text. Check any transcription of handwriting or formulas against the original. Both builds use the same app ID, `ink.scan`. Install one at a time. In Standard, **Settings → OCR language** controls recognition independently of the interface language.

## Files and privacy

InkScan stores documents in private app storage. Export important files before clearing app data or uninstalling. Originals can contain material outside your crop or beneath a redaction. Check that you are sharing the processed page.

Cloud tools are optional. To use them, configure your own HTTPS vision endpoint compatible with Chat Completions, its model ID and an API key in Settings. InkScan asks for confirmation before sending each selected page. Your provider sets pricing and data retention rules. Keep API keys out of the repository.

## Build from source

Install Python 3, JDK 17 or later, Android SDK Platform 35 and Build Tools 35.0.0. Set `ANDROID_HOME` or `INK_SDK` and put `java`, `javac`, `jar` and `keytool` on your `PATH`. Run one of these commands from the repository root.

```sh
python build.py         # Standard
python build.py --lite  # Lite
```

The script downloads and verifies dependencies and writes `build/InkScan.apk`. It clears `build/` on every run, so move the first APK elsewhere before building the other variant. The first build generates a local signing key. Back up `.sign/` privately. An APK signed with a different key cannot update an existing installation in place.

[Source](src) · [Tests](test) · [Detailed guide in Chinese](docs/guide.zh-CN.md)

## Third-party components

InkScan uses [Lucide](LUCIDE-LICENSE.txt) icons and [ZXing](ZXING-LICENSE.txt) for QR codes. Standard includes [Tesseract4Android and tessdata_fast](TESSERACT-LICENSE.txt). See the notices for [Leptonica](leptonica_src_leptonica-license.txt-LICENSE.txt), [libpng](libpng_src_LICENSE-LICENSE.txt) and [JPEG](JPEG-LICENSE.txt).

This software is based in part on the work of the Independent JPEG Group.
