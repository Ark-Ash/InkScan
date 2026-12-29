# Android tool checks

Use a disposable Android 10+ emulator with a working rear camera, at least 1 GB free storage, and no real InkScan documents or accounts. The suite creates documents and Downloads files. Never run this against your primary install.

Build the app with `python build.py`, `python build.py --ai` or `python build.py --lite` and install that APK on the emulator. Set `INK_SDK` as for the build and point `ADB` at adb or add adb to PATH. Replace the serial below with the test emulator's serial.

```sh
adb -s emulator-5584 install -r build/InkScan.apk
adb -s emulator-5584 shell pm grant ink.scan android.permission.CAMERA
python test/android/run.py emulator-5584 all
```

The runner signs a separate temporary instrumentation package using the build key. Do not distribute it. It tests the installed application. No QA classes are compiled into the app. A successful run ends with `INSTRUMENTATION_CODE: -1`. Groups include `io`, `edits`, `camera`, `layout`, `qr`, `pdf`, `ocr` and `routes`.

The harness drives Android views and supplies test content URIs in place of the system picker. It checks that the installed app has the permission used for a manual GitHub update check. Use a disposable emulator.
