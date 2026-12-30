<div align="center">

<h1>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/logo/horizontal/openprint-horizontal-reversed.svg">
    <img src="docs/logo/horizontal/openprint-horizontal-color.svg" alt="OpenPrint" width="420">
  </picture>
</h1>

**Bills and slips from your phone, on almost any printer.**

A free Android app for small shops. Make a bill, take a UPI payment and print it,<br>
or print PDFs and photos from any other app.

[![Latest release](https://img.shields.io/github/v/release/cmdworks/openprint?style=flat-square&label=release&color=1557D6)](https://github.com/cmdworks/openprint/releases/latest)
[![Android 7 or newer](https://img.shields.io/badge/Android-7%20or%20newer-1557D6?style=flat-square)](#install)
[![Licence: GPL v3](https://img.shields.io/badge/licence-GPL%20v3-1557D6?style=flat-square)](LICENSE)

**[Download the app](https://github.com/cmdworks/openprint/releases/latest)** &nbsp;·&nbsp;
[Printers](#printers) &nbsp;·&nbsp;
[Features](#features) &nbsp;·&nbsp;
[Build it](#build)

</div>

## Printers

| Type | Bluetooth | Wi‑Fi | USB | Works with |
|:--|:-:|:-:|:-:|:--|
| **Receipt**, 58 and 80 mm | Yes | Beta | Beta | ESC/POS printers, ordinary Bluetooth and Bluetooth LE |
| **Inkjet and laser**, A4 | – | Beta | Beta | Most AirPrint and Mopria printers, in colour or grey, and PCL 5 lasers in black |
| **Dot-matrix**, 24 or 9 pins | – | Beta | Beta | ESC/P printers |

*Beta* means it passes automated tests but has not been proven on real printers yet.
[Tell us](https://github.com/cmdworks/openprint/issues) how yours does.

## Features

<table>
  <tr>
    <td width="50%" valign="top">
      <h3>Sell</h3>
      <ul>
        <li>Quick bills by piece, kg or litre</li>
        <li>Saved items, sold with a tap</li>
        <li>UPI QR code for the exact amount</li>
        <li>Cash, UPI or Due on every bill</li>
        <li>Print the bill, or share it as a picture</li>
      </ul>
    </td>
    <td width="50%" valign="top">
      <h3>Keep track</h3>
      <ul>
        <li>Numbered bills, saved on the phone</li>
        <li>History with daily totals</li>
        <li>Barcodes by camera (EAN-13, EAN-8, UPC-A), or any kind by USB or Bluetooth scanner</li>
        <li>Stock that goes down with each bill, and back up if it is cancelled</li>
        <li>Backup to a file, restore on a new phone</li>
      </ul>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>Print anything</h3>
      <ul>
        <li>Shared PDFs and pictures, up to 20 at once</li>
        <li>Notes, QR codes and barcodes, alone or designed together with pictures, and saved to reprint</li>
        <li>Price labels with barcodes for your saved items</li>
        <li>Works from any app's <b>Print</b> button</li>
        <li>Clear photos, even on receipt paper</li>
        <li>Preview, darkness, paper width and copies</li>
        <li>Optional paper cut and cash drawer</li>
      </ul>
    </td>
    <td width="50%" valign="top">
      <h3>Make it yours</h3>
      <ul>
        <li>Your shop's name and logo on every bill</li>
        <li>Three bill styles you can edit: simple, item table and small</li>
        <li>Says when the paper is out or the cover is open</li>
        <li>Says "Printed" only when the printer confirms it</li>
      </ul>
    </td>
  </tr>
</table>

## Install

1. On the phone, open the [latest release](https://github.com/cmdworks/openprint/releases/latest) and download the `.apk` file.
2. Open it, and allow installing from that app when Android asks.
3. Choose your printer in **Settings**, then tap **Print a test**.

To print from other apps too, turn it on once under Android **Settings → Printing**.

## Build

Plain Java, with no Gradle and no libraries to download. You need a JDK, `platforms;android-34` and `build-tools;35.0.0`.

```sh
./test.sh                                         # checks that need no phone
ANDROID_HOME=<sdk> KEYSTORE=<file> ./build.sh     # writes out/openprint.apk
```

<details>
<summary><b>Signing and releases</b></summary>
<br>

GitHub tests and builds every push. To publish a release, raise `--version-code` and `--version-name`
in `build.sh`, push, then push a tag with the same version:

```sh
git tag v1.2 && git push origin v1.2
```

Releases are signed with the keystore in the repository secret `KEYSTORE_BASE64` (alias `mfc`, password
`android`). Always use the same keystore, or phones must uninstall before they can update. Keep it out of git.

</details>

<details>
<summary><b>Print from a web page</b></summary>
<br>

The app opens from an `intent:` link:

```
intent://slip#Intent;scheme=mfcprint;package=com.mfc.print;S.gz=<data>;end
```

`<data>` is base64 of gzip of `MFC1`, then for each page its width and height (16-bit, big-endian)
and the rows at one bit a dot.

</details>

## Licence

Copyright (C) 2026 theasmat. [GPL v3](LICENSE) or later: you may use, change and sell this app, but if you
share a changed version you must share its source code under the same licence. It comes with no warranty.

The QR code maker in `src/io/nayuki/qrcodegen/` is from
[QR-Code-generator](https://github.com/nayuki/QR-Code-generator) (MIT, licence in each file),
commit `9a217d443937f60cc56c1458c39a211d7f2d3af5`.
