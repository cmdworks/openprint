# Print and Bill Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Printing that tells the truth about its result, on more printers, and a quick bill any small shop can print or share.

**Architecture:** Extend the existing app. Logic that needs no phone (dots, job result, money, bill, UPI link) goes in classes with no `android.*` imports, tested on the Mac. Connections sit behind one `Link` interface; the bill has its own screen class.

**Tech Stack:** Java 8 source, Android SDK 34, `build.sh`, SQLite and `org.json` from Android, Nayuki QR-Code-generator (MIT, copied in).

**Spec:** `docs/superpowers/specs/2026-12-27-print-and-bill-design.md`

## Global Constraints

- Package `com.mfc.print`, alias `mfc`, and the `mfcprint:` link never change.
- `minSdk` 24, `targetSdk` 34, no Gradle, no libraries except the copied QR source.
- Existing `printer` preferences keep working, including the old `le` flag.
- Money is `long` paise, quantity is `long` thousandths. No `float` or `double` for either.
- Before editing: `tracewise note --why "<why>" --before <files>`. Commit by named path. Never add `.DS_Store` or the stray `openprint/` folder.
- Every task ends with `./test.sh` printing `OK` and `./build.sh` printing the APK path. For test builds set `KEYSTORE` to a throwaway key outside the repo.

## Review Focus

1. A phone photo taken upright prints upright, though the camera stores it sideways (Task 1).
2. A 50-megapixel photo prints instead of crashing or being "too large" (Task 1).
3. Bengali or Hindi digits typed as a quantity or rate work: `৫.৩` is 5.3 (Task 5).
4. Tapping Print twice quickly makes one bill number, not two (Task 6).
5. Several files arriving in the same millisecond do not overwrite each other (Task 3).

## Files

| File (`src/com/mfc/print/` unless shown) | Job |
|---|---|
| `Dots.java` new | Grey pixels to printer dots, sharp or dithered |
| `Link.java` rewritten | The connection interface |
| `BluetoothLink.java`, `LowEnergyLink.java` new | Today's code from `Link`, plus reading replies |
| `NetLink.java`, `UsbLink.java` new | Wi-Fi and USB |
| `Job.java` new | Status, send, confirm, and the messages |
| `Money.java`, `Bill.java`, `Upi.java` new | Sums, limits, payment link |
| `BillStore.java` new | SQLite: bills and the draft |
| `BillSlip.java` new | Draws the bill |
| `BillScreen.java` new | The Bill tab |
| `ShareProvider.java` new | Lets a chosen app read one PNG |
| `src/io/nayuki/qrcodegen/` new | Copied QR source and licence |
| `test/Tests.java`, `test.sh` new | Checks that run without a phone |

---

## Release 1

### Task 1: Clear photos

**Files:** Create `Dots.java`, `test/Tests.java`, `test.sh`. Modify `Slip.java`, `Doc.java`, `Printer.java`, `MainActivity.java`.

**Interfaces, produces:**
- `Dots.pack(int[] grey, int width, int height, int dark, boolean photo) -> byte[]`: rows of `(width+7)/8` bytes, 1 is black. `dark` is 0, 1 or 2.
- `Dots.sample(int w, int h, int target) -> int`: largest power of two that keeps the width at or above `target`.
- `Doc.Page.draw(Bitmap page, boolean photo)`
- `Slip.raster(ByteArrayOutputStream out, Bitmap bmp, int dark, boolean photo)`
- `Slip.shown(Bitmap bmp, int dark, boolean photo) -> Bitmap`: exactly the dots that will print.

- [ ] **Step 1:** Commit the approved spec and this plan by path.
- [ ] **Step 2:** Write `test.sh`: compile the Android-free sources and `test/Tests.java` to a temp folder with `javac`, then run it. `Tests` is in package `com.mfc.print`, has `check(boolean, String)` that throws, and prints `OK` last.
- [ ] **Step 3:** Write the failing tests:

```java
// sharp: today's thresholds 130, 165, 205
check(Dots.pack(new int[]{0,255,150,255,255,255,255,255}, 8, 1, 1, false)[0] == (byte) 0xA0, "normal");
check(Dots.pack(new int[]{0,255,150,255,255,255,255,255}, 8, 1, 0, false)[0] == (byte) 0x80, "light");
// photo: mid grey is about half black; white and black stay pure at every darkness
int half = ones(Dots.pack(grey(64, 64, 128), 64, 64, 1, true));
check(half > 1800 && half < 2300, "mid grey");
for (int d = 0; d < 3; d++) {
    check(ones(Dots.pack(grey(64, 64, 255), 64, 64, d, true)) == 0, "white");
    check(ones(Dots.pack(grey(64, 64, 0), 64, 64, d, true)) == 4096, "black");
}
check(Dots.sample(8160, 6120, 576) == 8, "50 MP");
check(Dots.sample(400, 300, 576) == 1, "small");
```

- [ ] **Step 4:** Run `./test.sh`. Expected: compile error, no `Dots`.
- [ ] **Step 5:** Implement `Dots`. Sharp mode keeps today's rule exactly, including the extra dot beside dark pixels when `dark` is 2. Photo mode is Floyd-Steinberg against 128 after `v = 255 * (v/255)^g`, with `g` 0.8, 1.0, 1.4 for `dark` 0, 1, 2.
- [ ] **Step 6:** Use it in `Slip.raster` and `Slip.shown`, and show `Slip.shown` in the preview. `photo` is true only for files that are neither PDF nor `MFC1`.
- [ ] **Step 7:** In `Doc.render`, decode pictures with `inSampleSize = Dots.sample(...)` and turn them by their `android.media.ExifInterface` orientation before scaling. When the picture is on its side, use its stored height as the width for sampling. Raise `MAX_BYTES` to 40,000,000.
- [ ] **Step 8:** Run `./test.sh` and `./build.sh`. Commit `feat(print): clear photos, turned the right way up`.

### Task 2: Honest result

**Files:** Create `Job.java`, `BluetoothLink.java`, `LowEnergyLink.java`. Rewrite `Link.java`. Modify `Printer.java`, `Service.java`, `MainActivity.java`, `Tests.java`.

**Interfaces, produces:**
- `interface Link extends Closeable { void write(byte[] data) throws IOException; int read(int timeoutMs) throws IOException; }`. `read` gives one byte, or -1 if none came or the link cannot read.
- `BluetoothLink.open(BluetoothDevice) -> Link`, `LowEnergyLink.open(Context, BluetoothDevice) -> Link`
- `Job.run(Link link, byte[] data) -> boolean`: true if confirmed, false if the printer cannot say. Throws `IOException` with the user's message.
- `Printer.print(...)` now returns that boolean.

**Refines the spec:** `DLE EOT` answers at once, even while the slip is still printing. So "Printed." also needs an answer to `GS r 1` (`1D 72 01`), which a printer gives only after everything before it is done.

- [ ] **Step 1:** Write failing tests with a `FakeLink` that maps each question to a reply and records writes:

| Test | Replies | Expected |
|---|---|---|
| all well | `EOT 2`=0x12, `EOT 4`=0x12, `GS r`=0x00 | true, data written once |
| silent | none | false, data written once |
| paper out before | `EOT 4`=0x72 | throws "The printer is out of paper.", data not written |
| cover open before | `EOT 2`=0x16 | throws "The printer cover is open.", data not written |
| paper out after | first `EOT 4`=0x12, `GS r` none, second 0x72 | throws "The printer is out of paper. The slip may be incomplete." |
| never finishes | `EOT` fine, `GS r` none | false |
| noise | `EOT` replies 0xFF | false, data written once |

- [ ] **Step 2:** Run `./test.sh`. Expected: compile error, no `Job`.
- [ ] **Step 3:** Implement `Job`. Ask `10 04 02` and `10 04 04`, discarding unread bytes before each. A reply is valid if `(b & 0x93) == 0x12`; cover is `0x04` of reply 2, paper out is `0x60` of reply 4. Both questions together wait at most 1 second. After the data, if the printer answered before, wait for `GS r 1` up to 5 seconds plus 1 second per 8,000 bytes, at most 60, then ask both again. If it never answered, skip these.
- [ ] **Step 4:** Move today's code into the two Bluetooth links, keeping chunk sizes, delays, the insecure-socket retry and the 1.5 second wait before closing. `LowEnergyLink` subscribes to a notify or indicate channel in the same service if there is one.
- [ ] **Step 5:** In `Printer.print`, fall back from ordinary Bluetooth to LE only when `BluetoothLink.open` throws.
- [ ] **Step 6:** Show "Printed." or "Sent. This printer cannot confirm printing." Both count as success for the web return, waiting slips and `job.complete()`. `Job` messages are shown as they are; other errors keep today's "Could not print" text.
- [ ] **Step 7:** Run `./test.sh` and `./build.sh`. Commit `feat(print): say what the printer really did`.

### Task 3: Several files at once

**Files:** Modify `AndroidManifest.xml`, `Doc.java`, `MainActivity.java`, `Tests.java`. Create nothing.

**Interfaces, produces:** `Dots.free(long time, java.util.function.LongPredicate taken) -> long`: the first unused time at or after `time`.

- [ ] **Step 1:** Failing test: `Dots.free(5, t -> t < 8) == 8` and `Dots.free(5, t -> false) == 5`.
- [ ] **Step 2:** Implement it as a plain loop (`LongPredicate` needs API 24, which is the minimum) and use it for the file name in `Doc.save`.
- [ ] **Step 3:** Add a `SEND_MULTIPLE` filter for `application/pdf`, `image/*` and `*/*`, since mixed files arrive as `*/*`. Save the first 20 in the order shared, off the main thread. If more came: "Only the first 20 files were opened."
- [ ] **Step 4:** Show the first, with a "Print all (n)" button above Print. It prints in order and stops at the first failure with "File 2 of 5: " before the message. A file that cannot be opened is reported the same way.
- [ ] **Step 5:** Run `./test.sh` and `./build.sh`. Commit `feat(print): print several shared files`.

### Task 4: Wi-Fi and USB, release 0.6

**Files:** Create `NetLink.java`, `UsbLink.java`. Modify `AndroidManifest.xml`, `Printer.java`, `MainActivity.java`, `Tests.java`, `build.sh`, `README.md`.

**Interfaces, produces:**
- `NetLink.open(String hostPort) -> Link`, `NetLink.address(String host, String port) -> String`, both free of Android imports.
- `UsbLink.open(Context, String vendorProduct) -> Link`, `UsbLink.printers(Context) -> List<UsbDevice>` (devices with an interface of class 7).
- Preference `type`: `bt`, `le`, `net` or `usb`; `address` holds the MAC, `ip:port` or `vendor:product`.

- [ ] **Step 1:** Failing tests: `NetLink.address("192.168.1.50", "")` is `192.168.1.50:9100`; `"999.1.1.1"`, `""` and port `70000` throw `IllegalArgumentException`; a job through `NetLink` to a local `ServerSocket` delivers the same bytes.
- [ ] **Step 2:** Implement `NetLink` with a 5 second connect limit. Add the `INTERNET` permission.
- [ ] **Step 3:** Implement `UsbLink`: claim the class 7 interface, write to its bulk-out endpoint in 4,096-byte pieces, read from bulk-in if present. Declare `android.hardware.usb.host` with `required="false"`.
- [ ] **Step 4:** Chooser: add attached USB printers and "Add Wi-Fi printer…", both marked "(Beta)". It must open with Bluetooth off, listing Bluetooth printers only when it is on and allowed. Ask for USB access when one is chosen; register the reply receiver as not exported.
- [ ] **Step 5:** `Printer.print` picks the link by `type`; with none saved, use `le`. Check Bluetooth only for `bt` and `le`. Without USB access, throw "Start OpenPrint and allow the USB printer."
- [ ] **Step 6:** Set version code 6, name 0.6. Read the name shown in Settings from `PackageManager` instead of the fixed text. Update the README.
- [ ] **Step 7:** Run `./test.sh` and `./build.sh`. Commit `feat(print): Wi-Fi and USB printers`.
- [ ] **Step 8:** Stop for the user to try 0.6 on their printer: normal slip, paper out, cover open, photo, 3 files, printing from another app.

---

## Release 2

### Task 5: Bill sums

**Files:** Create `Money.java`, `Bill.java`, `Upi.java`. Modify `Tests.java`.

**Interfaces, produces:**
- `Money.parse(String text, int decimals) -> long`: throws `IllegalArgumentException` with a message to show.
- `Money.show(long paise, boolean always) -> String`: Indian commas; `always` keeps `.00`.
- `Money.quantity(long thousandths) -> String`
- `Bill` fields: `int number` (0 until saved), `long time`, `String customer, shop, address, phone, upi`, `List<Line> lines`; `long total()`.
- `Bill.Line(String name, long quantity, String unit, long rate)`; `long total()`.
- `Upi.valid(String id) -> boolean`, `Upi.link(Bill bill) -> String`: null when there is no valid ID or the total is zero.

- [ ] **Step 1:** Write failing tests:

```java
check(Money.parse("5.3", 3) == 5300, "kg");
check(Money.parse("৫.৩", 3) == 5300 && Money.parse("५.३", 3) == 5300, "local digits");
check(Money.parse(".5", 2) == 50 && Money.parse("100", 2) == 10000, "rate");
for (String bad : new String[]{"", ".", "-1", "5,3", "1.234", "1e5", "99999999999999999999"})
    throwsIllegal(() -> Money.parse(bad, 2));
check(new Bill.Line("Katla", 6100, "kg", 11500).total() == 70150, "line");
check(new Bill.Line("", 1005, "kg", 1000).total() == 1005, "exact");
check(new Bill.Line("", 1, "kg", 500).total() == 1, "half up");
throwsIllegal(() -> new Bill.Line("", 0, "pcs", 100));
throwsIllegal(() -> new Bill.Line("", 1000, "pcs", 1_000_000_000L));   // over 99,99,999.99
throwsIllegal(() -> new Bill.Line("", Long.MAX_VALUE, "pcs", 2));
check(Money.show(123150, false).equals("1,231.50") && Money.show(53000, false).equals("530"), "show");
check(Money.show(999999999, true).equals("99,99,999.99"), "commas");
check(Money.quantity(5300).equals("5.3") && Money.quantity(2000).equals("2"), "quantity");
// bill 42, shop "Mondal Fish & Co", UPI shop@upi, total 1231.50
check(Upi.link(bill).equals("upi://pay?pa=shop@upi&pn=Mondal%20Fish%20%26%20Co&am=1231.50&cu=INR&tn=Bill%2042"), "upi");
check(!Upi.valid("shop") && !Upi.valid("a b@upi") && Upi.valid("shop.1@okaxis"), "upi id");
```

- [ ] **Step 2:** Run `./test.sh`. Expected: compile error.
- [ ] **Step 3:** Implement. Read digits with `Character.digit(c, 10)` and multiply with `Math.multiplyExact`. `Bill.add(Line)` throws `IllegalArgumentException` if the total would pass the limit or there are already 100 lines, which keeps the picture under `MFC1`'s 20,000-dot height.
- [ ] **Step 4:** Run `./test.sh`. Commit `feat(bill): sums, limits and the UPI link`.

### Task 6: Shop details and saved bills

**Files:** Create `BillStore.java`. Modify `MainActivity.java` (Settings).

**Interfaces, produces:**
- `BillStore(Context)`; `Bill draft()` never null; `void keep(Bill draft)`; `Bill save(Bill draft)`; `int next()`.
- Preferences file `shop`: `name`, `address`, `phone`, `upi`.

- [ ] **Step 1:** Tables: `bills(number INTEGER PRIMARY KEY AUTOINCREMENT, time INTEGER, total INTEGER, body TEXT)` and `draft(id INTEGER PRIMARY KEY CHECK (id = 1), body TEXT)`. `body` is `org.json` with the shop details inside.
- [ ] **Step 2:** `save` returns the bill unchanged if it already has a number. Otherwise, in one transaction and `synchronized`, it copies in the shop details and time, inserts the bill, and writes the numbered bill back as the draft. A crash or double tap then cannot use two numbers.
- [ ] **Step 3:** Settings gains Shop with the four fields. An invalid UPI ID is refused with "This does not look like a UPI ID, for example name@bank."
- [ ] **Step 4:** Run `./test.sh` and `./build.sh`. Commit `feat(bill): shop details and saved bills`.

### Task 7: The printed bill

**Files:** Create `BillSlip.java`, `src/io/nayuki/qrcodegen/`. Modify `Doc.java`, `build.sh`, `test.sh`, `Tests.java`, `README.md`.

**Interfaces, produces:** `BillSlip.draw(Bill bill, int width) -> Bitmap`; `Doc.save(Context, Bitmap) -> File` in `MFC1` form.

- [ ] **Step 1:** Copy `QrCode`, `QrSegment`, `BitBuffer` and `DataTooLongException` from the `java/` folder of `github.com/nayuki/QR-Code-generator` at one named commit. Keep their licence headers and record the commit in the README. Read them before building. Add the folder to both scripts.
- [ ] **Step 2:** Test: `QrCode.encodeText(Upi.link(bill), QrCode.Ecc.MEDIUM).size` is between 21 and 77.
- [ ] **Step 3:** Draw, top to bottom: shop name, address, phone, rule, "Bill n" and time, customer, rule, lines, rule, TOTAL, QR code, "Thank you". Skip empty parts. Use `StaticLayout` so long names wrap and never touch the amount. A line reads `5.3 kg × 100`, with the amount at the right.
- [ ] **Step 4:** QR squares are whole dots: `min(8, width / (size + 8))`, with 4 white squares on every side.
- [ ] **Step 5:** Run `./test.sh` and `./build.sh`. Commit `feat(bill): draw the bill with a UPI code`.

### Task 8: The Bill tab

**Files:** Create `BillScreen.java`. Modify `MainActivity.java`. Create `res/drawable/ic_bill.xml`.

**Interfaces, consumes:** Tasks 5 to 7. **Produces:** `BillScreen(MainActivity owner)`, `View view()`, `void refresh()`. `MainActivity` gains `void printSlip(File slip)`, and its view helpers become package-private.

- [ ] **Step 1:** Tabs become Print, Bill, Recent, Settings. Check that a saved tab number from before the change cannot open the wrong screen: save the tab by name.
- [ ] **Step 2:** Build the screen as sketched in the spec. The item dialog uses decimal keyboards that still accept local digits, shows the line total while typing, and keeps itself open with the message if a value is refused.
- [ ] **Step 3:** Call `BillStore.keep` after every change. With no items, Print and Share are disabled.
- [ ] **Step 4:** Print: ask for the shop name if missing, `save`, draw, `Doc.save`, `printSlip`. Reuse the file for repeat prints at the same paper width.
- [ ] **Step 5:** A saved bill shows "Copy to new bill" in place of the editing controls. "New bill" on an unsaved bill with items asks first.
- [ ] **Step 6:** Give every tappable control a label for screen readers and at least 48 dp of height.
- [ ] **Step 7:** Run `./test.sh` and `./build.sh`. Commit `feat(bill): Bill tab`.

### Task 9: Share, release 0.7

**Files:** Create `ShareProvider.java`. Modify `AndroidManifest.xml`, `BillScreen.java`, `build.sh`, `README.md`.

- [ ] **Step 1:** `ShareProvider`: authority `com.mfc.print.share`, `exported="false"`, `grantUriPermissions="true"`. It serves only names matching `bill-[0-9]+\.png` from `cache/share`, read-only, and answers `getType` and `query` with name and size.
- [ ] **Step 2:** Share: `save`, write the PNG after deleting older ones, then `ACTION_SEND` with `EXTRA_STREAM`, `ClipData` and `FLAG_GRANT_READ_URI_PERMISSION` through a chooser.
- [ ] **Step 3:** Set version code 7, name 0.7. Update the README.
- [ ] **Step 4:** Run `./test.sh` and `./build.sh`. Commit `feat(bill): share a bill as a picture`.
- [ ] **Step 5:** Stop for the user to check on a phone: print and share a Bengali bill at 58 mm and 80 mm, scan the code with a UPI app, close the app mid-bill, double-tap Print, and update over 0.5 signed with the same key.
