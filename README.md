# openprint (MFC Print)

Android app for thermal printers, 58 mm and 80 mm, and for inkjet, laser and dot-matrix printers. Plain Java, no Gradle and no libraries.

- Your shop name and logo, and three editable bill templates: simple, item table and small.
- Preview with zoom, saved printer, paper width, darkness, copies and recent slips.
- Ordinary Bluetooth and Bluetooth LE, ESC/POS. Wi-Fi (port 9100) and USB printers are in Beta.
- Inkjet and laser printers on A4, in colour or grey, by Wi-Fi or USB: those that take PWG or Apple
  Raster (most AirPrint and Mopria ones), and lasers that take PCL 5 (black only). Beta.
- Dot-matrix printers that take ESC/P, with 24 or 9 pins, by Wi-Fi or USB. Beta.
- Says when the paper is out or the cover is open, and "Printed" only when the printer confirms it.
- Appears in Android's printer list, so any app's **Print** can use it
  (turn it on once under Android Settings → Printing).
- Takes shared PDFs and pictures, up to 20 at once. Photos print in dot patterns.
- Makes quick bills: items by piece, kg or litre, a UPI QR code for the amount, print or share as a
  picture. Saved bills are numbered and kept on the phone.
- Saved items to sell with a tap; Cash, UPI or Due on each bill; history with daily totals; backup to
  a file and restore on a new phone.
- Barcodes on items (EAN-13, EAN-8 and UPC-A by camera; any kind with a USB or Bluetooth scanner that
  types), and stock counts that go down with each bill and back up if it is cancelled.
- Optional paper cut and cash drawer.
- Takes an `intent:` link from a web page:
  `intent://slip#Intent;scheme=mfcprint;package=com.mfc.print;S.gz=<data>;end`, where `<data>` is
  base64 of gzip of `MFC1`, then for each page its width and height (16-bit, big-endian) and the
  rows at one bit a dot.

## Licence

Copyright (C) 2026 theasmat. [GPL v3](LICENSE) or later: you may use, change and sell this app, but if you
share a changed version you must share its source code under the same licence. It comes with no warranty.

## Copied code

`src/io/nayuki/qrcodegen/` is from [QR-Code-generator](https://github.com/nayuki/QR-Code-generator)
(MIT, licence in each file), commit `9a217d443937f60cc56c1458c39a211d7f2d3af5`.

## Build

    ANDROID_HOME=<sdk> KEYSTORE=<file> ./build.sh

Needs a JDK, `platforms;android-34` and `build-tools;35.0.0`. The app is written to `out/mfc-print.apk`.

`./test.sh` runs the checks that need no phone.

Raise `--version-code` in `build.sh` for each release, and always sign with the same keystore
(alias `mfc`, password `android`), or phones must uninstall before they can update. Keep the
keystore out of git.
