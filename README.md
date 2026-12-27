# openprint (MFC Print)

Android app for Bluetooth thermal printers, 58 mm and 80 mm. Plain Java, no Gradle and no libraries.

- Preview with zoom, saved printer, paper width, darkness, copies and recent slips.
- Ordinary Bluetooth and Bluetooth LE, ESC/POS.
- Appears in Android's printer list, so any app's **Print** can use it
  (turn it on once under Android Settings → Printing).
- Takes a shared PDF or picture.
- Takes an `intent:` link from a web page:
  `intent://slip#Intent;scheme=mfcprint;package=com.mfc.print;S.gz=<data>;end`, where `<data>` is
  base64 of gzip of `MFC1`, then for each page its width and height (16-bit, big-endian) and the
  rows at one bit a dot.

## Build

    ANDROID_HOME=<sdk> KEYSTORE=<file> ./build.sh

Needs a JDK, `platforms;android-34` and `build-tools;35.0.0`. The app is written to `out/mfc-print.apk`.

Raise `--version-code` in `build.sh` for each release, and always sign with the same keystore
(alias `mfc`, password `android`), or phones must uninstall before they can update. Keep the
keystore out of git.
