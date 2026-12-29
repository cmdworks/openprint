package com.mfc.print;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Every saved bill, kept for good, and the one still being written. */
final class BillStore extends SQLiteOpenHelper {
    private final Context context;

    BillStore(Context c) {
        super(c, "bills.db", null, 4);
        context = c;
    }

    static SharedPreferences shop(Context c) { return c.getSharedPreferences("shop", Context.MODE_PRIVATE); }

    /** The template as the shop last set it. */
    static Style style(Context c, String id) {
        SharedPreferences p = shop(c);
        Style s = new Style(id);
        s.heading = p.getString(s.id + ".heading", "");
        s.closing = p.getString(s.id + ".closing", "");
        s.logo = p.getBoolean(s.id + ".logo", true);
        s.contact = p.getBoolean(s.id + ".contact", true);
        s.customer = p.getBoolean(s.id + ".customer", true);
        s.qr = p.getBoolean(s.id + ".qr", true);
        return s;
    }

    static Style style(Context c) { return style(c, shop(c).getString("style", "simple")); }

    /** Saves the template and makes it the one new bills use. */
    static void choose(Context c, Style s) {
        shop(c).edit().putString("style", s.id)
            .putString(s.id + ".heading", s.heading).putString(s.id + ".closing", s.closing)
            .putBoolean(s.id + ".logo", s.logo).putBoolean(s.id + ".contact", s.contact)
            .putBoolean(s.id + ".customer", s.customer).putBoolean(s.id + ".qr", s.qr).apply();
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE bills (number INTEGER PRIMARY KEY AUTOINCREMENT, time INTEGER, total INTEGER, body TEXT)");
        db.execSQL("CREATE TABLE draft (id INTEGER PRIMARY KEY CHECK (id = 1), body TEXT)");
        onUpgrade(db, 1, 4);
    }

    /** Only adds, so an update never loses a bill. */
    @Override public void onUpgrade(SQLiteDatabase db, int from, int to) {
        if (from < 2) db.execSQL("CREATE TABLE items (id INTEGER PRIMARY KEY, name TEXT, unit TEXT, price INTEGER)");
        if (from < 3) {
            db.execSQL("ALTER TABLE bills ADD COLUMN paid TEXT NOT NULL DEFAULT 'Cash'");
            db.execSQL("ALTER TABLE bills ADD COLUMN cancelled INTEGER NOT NULL DEFAULT 0");
        }
        if (from < 4) {
            db.execSQL("ALTER TABLE items ADD COLUMN code TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE items ADD COLUMN stock INTEGER"); // null: not counted
        }
    }

    synchronized List<Item> items() {
        List<Item> all = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT id, name, unit, price, code, stock FROM items ORDER BY name COLLATE NOCASE", null)) {
            while (c.moveToNext()) all.add(new Item(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3), c.getString(4), c.isNull(5) ? null : c.getLong(5)));
        }
        return all;
    }

    /** The item with this barcode, or null. */
    synchronized Item find(String code) {
        String wanted = Item.code(code);
        if (!wanted.isEmpty()) for (Item item : items()) if (item.code.equals(wanted)) return item;
        return null;
    }

    synchronized void keep(Item item) {
        Item same = find(item.code);
        if (same != null && same.id != item.id) throw new IllegalArgumentException(same.name + " already has this barcode");
        ContentValues row = row(item);
        // the time, as a deleted item's number must not come back: a cancelled bill would then restock the wrong item
        row.put("id", item.id != 0 ? item.id : System.currentTimeMillis());
        getWritableDatabase().replaceOrThrow("items", null, row);
    }

    private static ContentValues row(Item item) {
        ContentValues row = new ContentValues();
        row.put("name", item.name);
        row.put("unit", item.unit);
        row.put("price", item.price);
        row.put("code", item.code);
        row.put("stock", item.stock);
        return row;
    }

    synchronized void remove(long id) { getWritableDatabase().delete("items", "id = " + id, null); }

    synchronized Bill draft() {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT body FROM draft", null)) {
            if (c.moveToFirst()) {
                Bill draft = read(c.getString(0));
                // a saved bill's payment may have changed since this copy was kept
                Bill saved = draft.number == 0 ? null : bill(draft.number);
                return saved != null ? saved : draft;
            }
        } catch (JSONException e) {
            android.util.Log.e("OpenPrint", "the unfinished bill could not be read", e);
        }
        return new Bill();
    }

    /** A saved bill, or null. */
    synchronized Bill bill(int number) {
        List<Bill> found = query("WHERE number = " + number);
        return found.isEmpty() ? null : found.get(0);
    }

    /** Saved bills, newest first. */
    synchronized List<Bill> bills(int offset, int limit) { return query("ORDER BY number DESC LIMIT " + limit + " OFFSET " + offset); }

    private List<Bill> query(String rest) {
        List<Bill> all = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT number, body, paid, cancelled FROM bills " + rest, null)) {
            while (c.moveToNext()) {
                try {
                    Bill bill = read(c.getString(1));
                    bill.number = c.getInt(0); // the body was written before the number was known
                    bill.paid = c.getString(2);
                    bill.cancelled = c.getInt(3) != 0;
                    all.add(bill);
                } catch (JSONException | IllegalArgumentException e) {
                    android.util.Log.e("OpenPrint", "bill " + c.getInt(0) + " could not be read", e);
                }
            }
        }
        return all;
    }

    /** Each day's totals, from the columns alone, so a long history stays quick. */
    synchronized Map<Long, Totals> days(TimeZone zone) {
        Map<Long, Totals> days = new HashMap<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT time, total, paid, cancelled FROM bills", null)) {
            while (c.moveToNext()) {
                long day = Totals.day(c.getLong(0), zone);
                Totals t = days.get(day);
                if (t == null) days.put(day, t = new Totals());
                t.add(c.getLong(1), c.getString(2), c.getInt(3) != 0);
            }
        }
        return days;
    }

    /** Everything worth keeping: shop, styles, items and bills. The logo is added by the caller. */
    synchronized Backup.Data export() {
        Backup.Data data = new Backup.Data();
        for (Map.Entry<String, ?> e : shop(context).getAll().entrySet())
            if (!e.getKey().equals("asked")) data.shop.put(e.getKey(), String.valueOf(e.getValue()));
        data.items.addAll(items());
        try (Cursor c = getReadableDatabase().rawQuery("SELECT number, time, total, paid, cancelled, body FROM bills ORDER BY number", null)) {
            while (c.moveToNext())
                data.bills.add(new Backup.Row(c.getInt(0), c.getLong(1), c.getLong(2), c.getString(3), c.getInt(4) != 0, c.getString(5)));
        }
        return data;
    }

    /** Puts a backup into an app with no saved bills; everything goes in, or nothing does. */
    synchronized void restore(Backup.Data data) throws IOException {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            if (next() != 1) throw new IOException("This phone already has saved bills, so the numbers would clash.");
            db.delete("items", null, null);
            for (Item item : data.items) {
                ContentValues row = row(item);
                row.put("id", item.id); // the bills refer to it
                db.insertOrThrow("items", null, row);
            }
            for (Backup.Row r : data.bills) {
                read(r.body); // a bill that cannot be read back is not taken
                if (r.number < 1) throw new IOException("The backup file is damaged.");
                ContentValues row = new ContentValues();
                row.put("number", r.number);
                row.put("time", r.time);
                row.put("total", r.total);
                row.put("paid", r.paid);
                row.put("cancelled", r.cancelled ? 1 : 0);
                row.put("body", r.body);
                db.insertOrThrow("bills", null, row);
            }
            db.setTransactionSuccessful();
        } catch (JSONException | RuntimeException e) {
            throw new IOException("The backup file is damaged.");
        } finally {
            db.endTransaction();
        }
        SharedPreferences.Editor shop = shop(context).edit().clear().putBoolean("asked", true);
        for (Map.Entry<String, String> e : data.shop.entrySet()) {
            String key = e.getKey();
            if (!Backup.shopKey(key)) continue;
            if (key.endsWith(".logo") || key.endsWith(".contact") || key.endsWith(".customer") || key.endsWith(".qr"))
                shop.putBoolean(key, e.getValue().equals("true"));
            else shop.putString(key, e.getValue());
        }
        shop.apply();
    }

    /** Keeps a saved bill's payment and cancellation; its items never change. Cancelling puts them back in stock. */
    synchronized void mark(Bill bill) {
        ContentValues row = new ContentValues();
        row.put("paid", bill.paid);
        row.put("cancelled", bill.cancelled ? 1 : 0);
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            // only the first time: a cancelled bill must not be put back twice
            if (bill.cancelled && db.update("bills", row, "cancelled = 0 AND number = " + bill.number, null) == 1) stock(db, bill, 1);
            else if (!bill.cancelled) db.update("bills", row, "number = " + bill.number, null);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    /** Counts a bill's items out of the stock (-1) or back in (1): those that are counted, and sold in the same unit. */
    private static void stock(SQLiteDatabase db, Bill bill, int way) {
        for (Bill.Line l : bill.lines)
            if (l.item != 0) db.execSQL("UPDATE items SET stock = stock + ? WHERE id = ? AND unit = ? AND stock IS NOT NULL",
                new Object[] {way * l.quantity, l.item, l.unit});
    }

    synchronized void keep(Bill draft) { keep(getWritableDatabase(), draft); }

    private void keep(SQLiteDatabase db, Bill draft) {
        ContentValues row = new ContentValues();
        row.put("id", 1);
        row.put("body", write(draft));
        db.replaceOrThrow("draft", null, row);
    }

    /** The number the next saved bill will get. */
    synchronized int next() {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT IFNULL(MAX(number), 0) + 1 FROM bills", null)) {
            c.moveToFirst();
            return c.getInt(0);
        }
    }

    /** Gives the bill its number. A bill that has one is returned as it is, so a double tap uses one number. */
    synchronized Bill save(Bill bill) {
        if (bill.number != 0) return bill;
        SharedPreferences shop = shop(context);
        bill.shop = shop.getString("name", "");
        bill.address = shop.getString("address", "");
        bill.phone = shop.getString("phone", "");
        bill.upi = shop.getString("upi", "");
        bill.closing = shop.getString("closing", "");
        bill.style = style(context);
        bill.time = System.currentTimeMillis();
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues row = new ContentValues();
            row.put("time", bill.time);
            row.put("total", bill.total());
            row.put("body", write(bill));
            row.put("paid", bill.paid);
            bill.number = (int) db.insertOrThrow("bills", null, row);
            keep(db, bill);
            stock(db, bill, -1);
            db.setTransactionSuccessful();
        } catch (RuntimeException e) {
            bill.number = 0;
            throw e;
        } finally {
            db.endTransaction();
        }
        return bill;
    }

    private static String write(Bill bill) {
        try {
            JSONArray lines = new JSONArray();
            for (Bill.Line l : bill.lines)
                lines.put(new JSONObject().put("name", l.name).put("quantity", l.quantity).put("unit", l.unit).put("rate", l.rate).put("item", l.item));
            Style s = bill.style;
            JSONObject style = new JSONObject().put("id", s.id).put("heading", s.heading).put("closing", s.closing)
                .put("logo", s.logo).put("contact", s.contact).put("customer", s.customer).put("qr", s.qr);
            return new JSONObject().put("paid", bill.paid).put("closing", bill.closing).put("style", style).put("number", bill.number).put("time", bill.time).put("customer", bill.customer)
                .put("shop", bill.shop).put("address", bill.address).put("phone", bill.phone).put("upi", bill.upi)
                .put("lines", lines).toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e); // only text and whole numbers go in
        }
    }

    private static Bill read(String body) throws JSONException {
        JSONObject from = new JSONObject(body);
        Bill bill = new Bill();
        bill.number = from.getInt("number");
        bill.time = from.getLong("time");
        bill.customer = from.getString("customer");
        bill.shop = from.getString("shop");
        bill.address = from.getString("address");
        bill.phone = from.getString("phone");
        bill.upi = from.getString("upi");
        bill.closing = from.optString("closing");
        bill.paid = from.optString("paid", "Cash");
        JSONObject style = from.optJSONObject("style"); // bills from 0.7 have none
        if (style != null) {
            bill.style = new Style(style.getString("id"));
            bill.style.heading = style.getString("heading");
            bill.style.closing = style.getString("closing");
            bill.style.logo = style.getBoolean("logo");
            bill.style.contact = style.getBoolean("contact");
            bill.style.customer = style.getBoolean("customer");
            bill.style.qr = style.getBoolean("qr");
        }
        JSONArray lines = from.getJSONArray("lines");
        for (int i = 0; i < lines.length(); i++) {
            JSONObject l = lines.getJSONObject(i);
            bill.add(new Bill.Line(l.getString("name"), l.getLong("quantity"), l.getString("unit"), l.getLong("rate"), l.optLong("item")));
        }
        return bill;
    }
}
