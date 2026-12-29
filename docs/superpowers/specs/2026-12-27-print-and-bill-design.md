# Reliable printing and quick bill: design

Status: approved 2026-12-27. Covers releases 1 and 2 of 4.

## Why

Make openprint the best thermal print and bill app for any small shop: no ads, no login, works
offline, prints Bengali properly. NokoPrint covers more printers but has ads and makes no bills.
We do not compete on inkjet or laser.

"Any small shop", the release order and what is left out were agreed in conversation.
Lines marked **(call)** were filled in while writing and can be changed.

## Must not break

- Package `com.mfc.print`, the signing key and the `mfcprint:` link stay, so installed phones can
  update and the existing web app keeps working. **(call)**
- Plain Java, no Gradle, Android 7 (API 24) and up.
- Existing saved printer and settings carry over.

## Approaches

1. **Extend this app in plain Java (chosen).** Small, builds today, reuses the preview, Recent and
   printing. Screens are written by hand, so new ones go in their own classes.
2. **Rebuild with Gradle, Kotlin and Compose.** Easier large screens, but rewrites working code
   and gives the shop nothing new.
3. **Make bills in a web page and print through the link.** Quick to change, but adds a second
   thing to install and weakens offline use.

## Release 1: reliable printing

### Honest result

Ask the printer for its status (`DLE EOT 2` and `DLE EOT 4`) before and after each job.

| Printer's answer | What the user sees |
|---|---|
| Paper out, before the job | "The printer is out of paper." Nothing is sent. |
| Cover open, before the job | "The printer cover is open." Nothing is sent. |
| Either one, after the job | The same message, plus "The slip may be incomplete." |
| All well, after the job | "Printed." |
| No valid answer | "Sent. This printer cannot confirm printing." |

- Many cheap printers never answer. Wait at most 1 second, print anyway, and never call silence
  an error. Ignore replies that do not have the fixed status bits (`byte & 0x93 == 0x12`).
- A known problem must not trigger today's switch from ordinary Bluetooth to LE, and neither may a
  failure after data was sent: both could print twice. Switch only if the connection never opened.
- LE status needs a notify channel in the same service; without one, treat it as no answer.
- Jobs from Android's print list fail with the same messages. "Sent" counts as complete there, and
  for returning to the web page.

### Clear photos

Shared pictures are printed with dithering (Floyd-Steinberg), so greys become dot patterns.
PDFs, web slips and bills keep today's sharp black and white. The Darkness setting applies to both.
The preview shows the dots that will print.

### Several files at once

Accept Android's "share multiple". Each file becomes its own slip in Recent. Open the first and
offer "Print all (n)", in the order shared. Stop at the first failure and say which file it was.
At most 20 files, which is what Recent keeps; say so if more are shared. **(call)**

### Wi-Fi and USB

- Wi-Fi: "Add Wi-Fi printer" asks for an IP address and port (default 9100). No network search.
  **(call)**
- USB: attached printers appear in the chooser. Android asks for access once. From the print list,
  missing access gives "Start OpenPrint and allow the USB printer."
- Save a connection type (`bt`, `le`, `net`, `usb`). With none saved, use the old `le` setting.
- Bluetooth permission and Bluetooth being on are required only for Bluetooth printers.
- One saved printer at a time, as today.

## Release 2: quick bill

### Shop details

Settings gains Shop: name, address, phone and UPI ID. Only the name is required, and it is asked
for at the first bill. Without a UPI ID there is no QR code.

### Bill tab

Tabs become Print, Bill, Recent, Settings.

    Bill 42                     New bill
    Customer (optional)
    Rohu     5.3 kg × 100         530.00
    Katla    6.1 kg × 115         701.50
    + Add item
    TOTAL                      ₹1,231.50
    [ Share ]                  [ Print ]

- Add item: name (optional, prints as "Item"), quantity (default 1), unit (pcs, kg, litre), rate.
  The line total updates while typing. Tap a line to edit or remove it.
- Quantity takes up to 3 decimals, rate up to 2. Quantity must be above zero and rate zero or more.
  A line or bill total is at most ₹99,99,999.99.
- Money is kept in whole paise and quantity in thousandths, never as decimals in floating point.
  Each line is rounded half up to a paisa; the total is the sum of the rounded lines.
- Totals show paise only when there are any on the printed bill. **(call)**
- An unfinished bill survives closing the app.

### Saving and numbering

- The first Print or Share saves the bill and gives it the next number, starting at 1. A failed
  print does not use another number. The screen shows the expected number until then.
- A saved bill cannot be edited, so paper and record always match. "Copy to new bill" corrects a
  mistake. Print and Share can be repeated.
- Bills are kept in the phone's built-in SQLite database and never trimmed. Shop details are stored
  with each bill, so an old one reprints as it was. Browsing old bills is release 3; until then
  recent ones reprint from Recent.
- Android's automatic backup stays on. Backup to a file is release 3.

### Printed bill

Shop name, address and phone; bill number and time; customer; lines; total; UPI QR code; "Thank
you". Long item names wrap. It is drawn as a picture, so any script the phone shows will print.
It is stored in the app's own `MFC1` dot form, so preview, Recent and printing work unchanged.

The QR code holds `upi://pay` with UPI ID, shop name, amount, `INR` and the bill number. It uses
whole dots per square and a 4-square white border. The app does not check whether payment arrived.

QR drawing needs an encoder. Copy in Nayuki's MIT-licensed Java source with its licence, rather
than writing one or adding a build system. **(call)**

### Share

Sends the bill as a PNG through Android's share list, which includes WhatsApp. A small read-only
provider exposes only that file, to only the chosen app.

## Not in these releases

- Release 3: saved items, logo, bill history, daily total, customer dues, backup to a file.
- Release 4: GST, barcodes and labels, Bengali and Hindi menus.
- Not planned: inkjet, laser, stock, staff accounts, cloud sync, ads.
- Play Store publishing. It needs a newer target version, a private signing password and a listing.

## Checks

- A `test.sh` runs plain Java assertions, without a phone, for line totals, rounding, limits,
  number parsing, printer status bytes and the UPI link.
- `build.sh` builds each release; the version code goes up each time.
- By hand on a real printer: 58 mm and 80 mm, paper out, cover open, photo, 3 shared files, a
  Bengali bill, scanning the QR code with a UPI app, and updating over version 0.5.
- Wi-Fi and USB need such printers. Until tested, label them "Beta" in the chooser.

## Left to the builder

Class layout, exact spacing and wording of small labels. Keep the bill screen, bill sums and
connection types out of `MainActivity`, which is already the largest file.
