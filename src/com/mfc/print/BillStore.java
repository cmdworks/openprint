package com.mfc.print;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Every saved bill, kept for good, and the one still being written. */
final class BillStore extends SQLiteOpenHelper {
    private final Context context;

    BillStore(Context c) {
        super(c, "bills.db", null, 1);
        context = c;
    }

    static SharedPreferences shop(Context c) { return c.getSharedPreferences("shop", Context.MODE_PRIVATE); }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE bills (number INTEGER PRIMARY KEY AUTOINCREMENT, time INTEGER, total INTEGER, body TEXT)");
        db.execSQL("CREATE TABLE draft (id INTEGER PRIMARY KEY CHECK (id = 1), body TEXT)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int from, int to) { }

    synchronized Bill draft() {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT body FROM draft", null)) {
            if (c.moveToFirst()) return read(c.getString(0));
        } catch (JSONException e) {
            android.util.Log.e("MFC Print", "the unfinished bill could not be read", e);
        }
        return new Bill();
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
        bill.time = System.currentTimeMillis();
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues row = new ContentValues();
            row.put("time", bill.time);
            row.put("total", bill.total());
            row.put("body", write(bill));
            bill.number = (int) db.insertOrThrow("bills", null, row);
            keep(db, bill);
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
                lines.put(new JSONObject().put("name", l.name).put("quantity", l.quantity).put("unit", l.unit).put("rate", l.rate));
            return new JSONObject().put("number", bill.number).put("time", bill.time).put("customer", bill.customer)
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
        JSONArray lines = from.getJSONArray("lines");
        for (int i = 0; i < lines.length(); i++) {
            JSONObject l = lines.getJSONObject(i);
            bill.add(new Bill.Line(l.getString("name"), l.getLong("quantity"), l.getString("unit"), l.getLong("rate")));
        }
        return bill;
    }
}
