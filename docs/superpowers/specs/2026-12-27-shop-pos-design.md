# Shop setup, templates and local POS: design

Status: waiting for approval. Follows `2026-12-27-print-and-bill-design.md` (releases 1 and 2).

## Why

Any small shop should be able to put in its own details, pick a good-looking bill, and sell with a
few taps, offline. The built-in "Mondal Fish Center" test slip goes.

Lines marked **(call)** were filled in while writing and can be changed.

## Must not break

- Package `com.mfc.print`, signing key, `mfcprint:` link, printing of shared files.
- Saved printer, settings, shop details and bills from 0.7 survive the update.
- Plain Java, no Gradle, Android 7 and up. No login, no network except a Wi-Fi printer.
- Money stays whole paise. Saved bill amounts never change.

## Approaches

1. **Three ready-made bill styles with switches (chosen).** Always fits the paper, quick to set up.
2. **Free drag-and-drop designer.** Any layout, but much more work and easy to break on 58 mm.
3. **Text templates with placeholders.** Flexible, but a typo breaks a bill and alignment is hard.

"Templates" means bill designs only; no tokens, price lists or notices.

## Release 0.8: your shop and templates

- **First open:** a shop form with name (required), address, phone, UPI ID, closing line and an
  optional logo. "Later" skips it; it is asked again at the first bill. All editable in Settings.
- **Logo:** picked with Android's file picker and copied into the app, at most 576 dots wide.
- **Styles:** Simple (today's layout, the default), Item table (Item, Qty, Rate, Amt columns),
  Small (one line per item). On 58 mm a long name takes its own line rather than shrinking text.
- **Each style has:** heading (empty means the shop name), closing line, and switches for logo,
  address and phone, customer, and UPI QR code. A live preview shows the exact dots.
- A saved bill keeps its style and switches, so it reprints as it was. Bills from 0.7 use Simple.
- **Test slip removed.** With nothing to show, the Print tab says how to share a file, with a
  "New bill" button. Settings → Printer → "Print a test" prints a sample bill marked TEST, in the
  chosen style, with no QR code and no bill number. **(call)**
- The app opens on the Bill tab; a shared file or web slip still opens the Print tab. **(call)**

## Release 0.9: saved items

- Items: name, unit (pcs, kg, litre) and price. Add, edit and delete in one list.
- The Bill tab shows saved items as large buttons with a search box. A tap asks for the quantity,
  with the price filled in and changeable for that bill. "Other item" enters one by hand.
- Changing or deleting a saved item does not touch saved bills.

## Release 1.0: history and backup

- **Payment:** Cash (default), UPI or Due, chosen on the bill and printed on it. A saved bill's
  payment can be changed later, for example Due to Cash; its items and amounts cannot.
- **Cancel bill:** keeps the number, marks it Cancelled and leaves it out of totals. **(call)**
- **History:** bills by day, newest first, with the day's total split into Cash, UPI and Due.
  Each can be opened, printed, shared, copied or cancelled. It replaces nothing: the Recent tab
  stays for shared files, and History opens from the Bill tab. **(call)**
- **Backup:** "Save backup" writes one file (shop, logo, styles, items, bills) where the user
  picks. "Restore" reads it back only while the app has no saved bills, so numbers cannot clash.
  A damaged file changes nothing. **(call)**

## Left out

GST, stock, customer credit ledger, staff logins, cloud sync, barcodes, other slip types, Bengali
and Hindi menus.

## Checks

- `./test.sh` covers the database-independent rules: day totals with cancelled bills, column
  fitting, backup reading of good and damaged files.
- On the phone and printer, each release: update over the previous one with bills present, all
  three styles at 58 and 80 mm, a Bengali item name, a logo, and scanning the QR code.
- 0.7 has not yet been checked on a printer. Do that before 0.8, which draws with the same code.

## Left to the builder

Spacing, label wording, class layout. Keep new screens out of `MainActivity`.
