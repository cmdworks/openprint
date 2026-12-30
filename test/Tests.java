package com.mfc.print;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayDeque;
import java.util.Arrays;

/** Run with ./test.sh. */
public class Tests {
    public static void main(String[] args) throws Exception {
        dots();
        job();
        net();
        stuck();
        grey();
        style();
        money();
        bill();
        finish();
        item();
        totals();
        backup();
        raster();
        can();
        cable();
        pins();
        ipp();
        sale();
        barcode();
        make();
        designs();
        System.out.println("OK");
    }

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    private static int[] grey(int width, int height, int value) {
        int[] g = new int[width * height];
        Arrays.fill(g, value);
        return g;
    }

    private static int ones(byte[] dots) {
        int n = 0;
        for (byte b : dots) n += Integer.bitCount(b & 0xFF);
        return n;
    }

    private static void dots() {
        int[] row = {0, 255, 150, 255, 255, 255, 255, 255};
        check(Dots.pack(row, 8, 1, 0, false)[0] == (byte) 0x80, "light");
        check(Dots.pack(row, 8, 1, 1, false)[0] == (byte) 0xA0, "normal");
        check(Dots.pack(row, 8, 1, 2, false)[0] == (byte) 0xE0, "dark thickens black, not grey");
        check(Dots.pack(grey(9, 2, 0), 9, 2, 1, false).length == 4, "rows start on a new byte");
        int half = ones(Dots.pack(grey(64, 64, 128), 64, 64, 1, true));
        check(half > 1800 && half < 2300, "mid grey: " + half);
        for (int dark = 0; dark < 3; dark++) {
            check(ones(Dots.pack(grey(64, 64, 255), 64, 64, dark, true)) == 0, "white stays white");
            check(ones(Dots.pack(grey(64, 64, 0), 64, 64, dark, true)) == 4096, "black stays black");
        }
        check(ones(Dots.pack(grey(64, 64, 128), 64, 64, 2, true)) > half, "dark prints more");
        check(Dots.sample(8160, 576) == 8, "50 megapixels");
        check(Dots.sample(400, 576) == 1, "small picture");
        check(Dots.free(5, t -> t < 8) == 8, "a taken name moves on");
        check(Dots.free(5, t -> false) == 5, "a free name is kept");
    }

    /** A printer that answers from a list for each question; the last answer repeats, -1 is silence. */
    private static final class FakeLink implements Link {
        final int[] cover, paper, done;
        int covers, papers, dones, jobs;
        final ArrayDeque<Integer> unread = new ArrayDeque<>();
        boolean stuck, gone; // fails while sending; fails on anything asked after sending

        FakeLink(int[] cover, int[] paper, int[] done) {
            this.cover = cover;
            this.paper = paper;
            this.done = done;
            unread.add(0x72); // left over from earlier, and must be ignored
        }

        private void reply(int[] from, int at) {
            int b = from[Math.min(at, from.length - 1)];
            if (b >= 0) unread.add(b);
        }

        @Override public void write(byte[] d) throws IOException {
            if (gone && jobs > 0) throw new IOException("disconnected");
            if (stuck && d.length == 4) {
                jobs++;
                throw new IOException("stopped accepting data");
            }
            if (Arrays.equals(d, new byte[] {0x10, 4, 2})) reply(cover, covers++);
            else if (Arrays.equals(d, new byte[] {0x10, 4, 4})) reply(paper, papers++);
            else if (Arrays.equals(d, new byte[] {0x1D, 'r', 1})) reply(done, dones++);
            else jobs++;
        }

        @Override public int read(int timeoutMs) { return unread.isEmpty() ? -1 : unread.poll(); }
        @Override public void close() { }
    }

    private static void job(String what, FakeLink link, int jobs, Object expected) {
        Object got;
        try {
            got = Job.run(link, new byte[] {1, 2, 3, 4});
        } catch (Job.Problem e) {
            got = e.getMessage();
        } catch (IOException e) {
            got = e;
        }
        check(expected.equals(got), what + ": " + got);
        check(link.jobs == jobs, what + " sent " + link.jobs);
    }

    private static int[] a(int... replies) { return replies; }

    private static void job() {
        job("all well", new FakeLink(a(0x12), a(0x12), a(0)), 1, true);
        job("silent", new FakeLink(a(-1), a(-1), a(-1)), 1, false);
        job("noise", new FakeLink(a(0xFF), a(0xFF), a(0xFF)), 1, false);
        job("paper out before", new FakeLink(a(0x12), a(0x72), a(0)), 0, "The printer is out of paper.");
        job("cover open before", new FakeLink(a(0x16), a(0x12), a(0)), 0, "The printer cover is open.");
        job("paper out after", new FakeLink(a(0x12), a(0x12, 0x72), a(-1)), 1, "The printer is out of paper. The slip may be incomplete.");
        job("cover open after", new FakeLink(a(0x12, 0x16), a(0x12), a(-1)), 1, "The printer cover is open. The slip may be incomplete.");
        job("never finishes", new FakeLink(a(0x12), a(0x12), a(-1)), 1, false);
        FakeLink empty = new FakeLink(a(0x12), a(0x12, 0x72), a(0));
        empty.stuck = true;
        job("paper runs out while sending", empty, 1, "The printer is out of paper. The slip may be incomplete.");
        FakeLink broken = new FakeLink(a(0x12), a(0x12), a(0));
        broken.stuck = true;
        try {
            Job.run(broken, new byte[] {1, 2, 3, 4});
            throw new AssertionError("a failed send was called a success");
        } catch (IOException e) {
            check(e.getMessage().equals("stopped accepting data"), "the send error is kept: " + e.getMessage());
        }
        FakeLink lost = new FakeLink(a(0x12), a(0x12), a(0));
        lost.gone = true;
        job("connection lost after sending", lost, 1, false);
        job("stops answering", new FakeLink(a(0x12, -1), a(0x12, -1), a(0)), 1, false);
    }

    static void refused(Runnable r, String what) {
        try {
            r.run();
        } catch (IllegalArgumentException e) {
            return;
        }
        throw new AssertionError(what + " was accepted");
    }

    private static void net() throws Exception {
        check(NetLink.address("192.168.1.50", "").equals("192.168.1.50:9100"), "usual port");
        check(NetLink.address(" 10.0.0.7 ", "9101").equals("10.0.0.7:9101"), "own port");
        for (String host : new String[] {"", "999.1.1.1", "1.2.3", "printer", "1.2.3.4.5"}) refused(() -> NetLink.address(host, ""), host);
        for (String port : new String[] {"0", "70000", "x"}) refused(() -> NetLink.address("10.0.0.7", port), port);

        // A pretend Wi-Fi printer that never answers.
        byte[] data = new byte[300_000];
        new java.util.Random(1).nextBytes(data);
        java.io.ByteArrayOutputStream got = new java.io.ByteArrayOutputStream();
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            Thread printer = new Thread(() -> {
                try (Socket s = server.accept()) {
                    byte[] buf = new byte[4096];
                    for (int n; (n = s.getInputStream().read(buf)) > 0; ) got.write(buf, 0, n);
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            });
            printer.start();
            try (Link link = NetLink.open("127.0.0.1:" + server.getLocalPort())) {
                check(!Job.run(link, data), "a silent printer is not confirmed");
            }
            printer.join(5000);
        }
        byte[] all = got.toByteArray(); // two questions of three bytes come first
        check(Arrays.equals(Arrays.copyOfRange(all, 6, all.length), data), "every byte arrives");
    }

    private static void money() {
        check(Money.parse("5.3", 3) == 5300, "kg");
        check(Money.parse("৫.৩", 3) == 5300 && Money.parse("५.३", 3) == 5300, "Bengali and Hindi digits");
        check(Money.parse(".5", 2) == 50 && Money.parse(" 100 ", 2) == 10000 && Money.parse("7.", 2) == 700, "rate");
        for (String bad : new String[] {"", ".", "-1", "5,3", "1.234", "1.2.3", "1e5", "99999999999999999999"})
            refused(() -> Money.parse(bad, 2), "'" + bad + "'");
        check(Money.show(123150, false).equals("1,231.50"), "paise");
        check(Money.show(53000, false).equals("530") && Money.show(53000, true).equals("530.00"), "whole rupees");
        check(Money.show(5, false).equals("0.05") && Money.show(0, false).equals("0"), "small");
        check(Money.show(999_999_999, true).equals("99,99,999.99"), "Indian commas");
        check(Money.quantity(5300).equals("5.3") && Money.quantity(2000).equals("2") && Money.quantity(5).equals("0.005"), "quantity");
    }

    private static int qrSize(Bill bill) {
        return io.nayuki.qrcodegen.QrCode.encodeText(Upi.link(bill), io.nayuki.qrcodegen.QrCode.Ecc.MEDIUM).size;
    }

    private static void bill() {
        check(new Bill.Line("Katla", 6100, "kg", 11500).total() == 70150, "line");
        check(new Bill.Line("", 1005, "kg", 1000).total() == 1005, "exact");
        check(new Bill.Line("", 1, "kg", 500).total() == 1 && new Bill.Line("", 1, "kg", 499).total() == 0, "half up");
        check(new Bill.Line(" ", 1000, "pcs", 0).name.equals("Item"), "no name");
        refused(() -> new Bill.Line("", 0, "pcs", 100), "no quantity");
        refused(() -> new Bill.Line("", 1000, "pcs", -1), "negative rate");
        refused(() -> new Bill.Line("", 1000, "pcs", 1_000_000_000L), "too much money");
        refused(() -> new Bill.Line("", Long.MAX_VALUE, "pcs", 2), "overflow");

        Bill bill = new Bill();
        bill.number = 42;
        bill.shop = "Mondal Fish & Co";
        bill.upi = "shop@upi";
        check(Upi.link(bill) == null, "nothing to pay");
        bill.add(new Bill.Line("Rohu", 5300, "kg", 10000));
        bill.add(new Bill.Line("Katla", 6100, "kg", 11500));
        check(bill.total() == 123150, "total");
        check("upi://pay?pa=shop@upi&pn=Mondal%20Fish%20%26%20Co&am=1231.50&cu=INR&tn=Bill%2042".equals(Upi.link(bill)), "link: " + Upi.link(bill));
        bill.upi = "";
        check(Upi.link(bill) == null, "no UPI ID");
        for (String bad : new String[] {"", "shop", "a b@upi", "shop@", "a@b&am=1"}) check(!Upi.valid(bad), bad);
        check(Upi.valid("shop.1@okaxis"), "UPI ID");

        bill.upi = "shop@upi";
        check(qrSize(bill) >= 21 && qrSize(bill) <= 77, "QR size");
        bill.shop = new String(new char[20]).replace("\0", "মণ্ডল ");
        check(qrSize(bill) <= 77, "a long Bengali shop name still scans: " + qrSize(bill));
        bill.shop = new String(new char[29]).replace('\0', 'a') + "\uD83D\uDC1F fish";
        check(Upi.link(bill).contains("a%F0%9F%90%9F&am"), "the name is not cut inside a character");

        Bill rich = new Bill();
        rich.add(new Bill.Line("", 1000, "pcs", 999_999_999));
        refused(() -> rich.add(new Bill.Line("", 1000, "pcs", 1)), "total over the limit");
        check(rich.lines.size() == 1, "a refused line is not kept");
        rich.put(0, new Bill.Line("", 1000, "pcs", 999_999_999));
        check(rich.total() == 999_999_999, "a line can be replaced at the limit");
        rich.put(0, new Bill.Line("", 1000, "pcs", 100));
        rich.add(new Bill.Line("", 1000, "pcs", 100));
        refused(() -> rich.put(1, new Bill.Line("", 1000, "pcs", 999_999_999)), "replacing past the limit");
        check(rich.total() == 200, "a refused change keeps the old line");

        Bill big = new Bill();
        for (int i = 0; i < Bill.MAX_LINES; i++) big.add(new Bill.Line("", 1000, "pcs", 100));
        refused(() -> big.add(new Bill.Line("", 1000, "pcs", 100)), "line 101");
    }

    /** A printer that stops taking data must not leave the app waiting for ever. */
    private static void stuck() throws Exception {
        java.util.concurrent.CountDownLatch closed = new java.util.concurrent.CountDownLatch(1);
        java.io.OutputStream full = new java.io.OutputStream() {
            @Override public void write(int b) throws IOException {
                try {
                    closed.await();
                } catch (InterruptedException e) {
                    throw new IOException(e);
                }
                throw new IOException("socket closed");
            }
        };
        try {
            Link.send(full, closed::countDown, new byte[10], 0, 100);
            throw new AssertionError("a stuck printer was not noticed");
        } catch (IOException e) {
            check(e.getMessage().contains("paper"), e.getMessage());
        }
        java.io.ByteArrayOutputStream got = new java.io.ByteArrayOutputStream();
        byte[] data = new byte[3000];
        new java.util.Random(2).nextBytes(data);
        Link.send(got, () -> { throw new AssertionError("closed a working printer"); }, data, 0, 100);
        Thread.sleep(200);
        check(Arrays.equals(got.toByteArray(), data), "all pieces sent in order");
    }

    private static void grey() {
        check(Dots.grey(0xFFFFFFFF) == 255 && Dots.grey(0xFF000000) == 0, "white and black");
        check(Dots.grey(0xFFFF0000) < 130, "red writing prints");
        check(Dots.grey(0xFFFFFF00) > 205, "yellow paper stays white");
    }

    private static void style() {
        Style s = new Style("simple");
        check(s.logo && s.contact && s.customer && s.qr, "all on");
        check(s.title("Shop").equals("Shop") && s.ending("").equals("Thank you"), "defaults");
        check(s.ending("Come again").equals("Come again"), "shop closing");
        s.heading = "Fresh Fish";
        s.closing = "Bye";
        check(s.title("Shop").equals("Fresh Fish") && s.ending("Come again").equals("Bye"), "own words");
        check(new Style("nonsense").id.equals("simple") && new Style("table").id.equals("table"), "ids");
        check(Style.oneLine(100, 200, 10, 310) && !Style.oneLine(101, 200, 10, 310), "fit");
    }

    private static void finish() {
        byte[] page = {'x'};
        check(Arrays.equals(Job.build(page, 2, false, false), new byte[] {0x1B, '@', 'x', 'x'}), "plain copies");
        check(Arrays.equals(Job.build(page, 2, true, false), new byte[] {0x1B, '@', 'x', 0x1D, 'V', 66, 0, 'x', 0x1D, 'V', 66, 0}), "cut each copy");
        check(Arrays.equals(Job.build(page, 1, false, true), new byte[] {0x1B, '@', 0x1B, 'p', 0, 25, (byte) 250, 'x'}), "drawer once, first");
    }

    private static void item() {
        for (Object[] bad : new Object[][] {{"  ", 100L}, {"Rohu", -1L}}) {
            try {
                new Item(0, (String) bad[0], "kg", (Long) bad[1], "", null);
                throw new AssertionError("a bad item was taken");
            } catch (IllegalArgumentException expected) { }
        }
        try {
            new Item(0, "Rohu", "sack", 100, "", null);
            throw new AssertionError("an unknown unit was taken");
        } catch (IllegalArgumentException expected) { }
        check(Backup.shopKey("name") && Backup.shopKey("table.qr") && !Backup.shopKey("asked") && !Backup.shopKey("x.qr"), "shop keys");
        check(Item.matches("Rohu (large)", "rohu") && Item.matches("Rohu", " ") && !Item.matches("Katla", "rohu"), "search");
    }

    private static Bill paid(long paise, String how) {
        Bill b = new Bill();
        b.add(new Bill.Line("x", 1000, "pcs", paise));
        b.paid = how;
        return b;
    }

    private static void totals() {
        Bill gone = paid(400, "Cash");
        gone.cancelled = true;
        Totals t = Totals.of(java.util.Arrays.asList(paid(100, "Cash"), paid(200, "UPI"), paid(300, "Due"), gone));
        check(t.cash == 100 && t.upi == 200 && t.due == 300 && t.total == 600 && t.count == 3, "day totals");
        java.util.TimeZone india = java.util.TimeZone.getTimeZone("Asia/Kolkata");
        java.util.Calendar c = java.util.Calendar.getInstance(india);
        c.clear();
        c.set(2026, 11, 27, 23, 59);
        long night = c.getTimeInMillis(), after = night + 2 * 60_000, noon = after + 12 * 3_600_000 - 60_000;
        check(Totals.day(night, india) != Totals.day(after, india), "midnight starts a day");
        check(Totals.day(after, india) == Totals.day(noon, india), "same day");
    }

    private static void refused(byte[] bytes, String what) {
        try {
            Backup.read(new java.io.ByteArrayInputStream(bytes));
            throw new AssertionError("took " + what);
        } catch (IOException expected) { }
    }

    private static void backup() throws IOException {
        Backup.Data d = new Backup.Data();
        d.shop.put("name", "মাছ ঘর");
        d.items.add(new Item(3, "রুই", "kg", 10000, "8901030865275", 7500L));
        d.items.add(new Item(4, "Katla", "kg", 11500, "", null));
        d.bills.add(new Backup.Row(7, 123456789L, 500, "Due", true, "{\"n\":1}"));
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        Backup.write(out, d);
        byte[] file = out.toByteArray();
        Backup.Data back = Backup.read(new java.io.ByteArrayInputStream(file));
        check(back.shop.equals(d.shop) && back.logo.length == 0, "shop and logo");
        Item i = back.items.get(0);
        check(back.items.size() == 2 && i.id == 3 && i.name.equals("রুই") && i.unit.equals("kg") && i.price == 10000, "item");
        Backup.Row r = back.bills.get(0);
        check(back.bills.size() == 1 && r.number == 7 && r.time == 123456789L && r.total == 500 && r.paid.equals("Due")
            && r.cancelled && r.body.equals("{\"n\":1}"), "bill");
        check(i.code.equals("8901030865275") && i.stock == 7500 && back.items.get(1).stock == null, "barcode and stock");
        refused(Arrays.copyOf(file, file.length / 2), "half a file");

        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream(); // as version 1.0 wrote it
        java.io.DataOutputStream old = new java.io.DataOutputStream(bytes);
        for (int n : new int[] {0x4D464342, 1, 0, 1, 0, 3, 4}) old.writeInt(n); // no shop details, one item, number 3
        old.writeBytes("Rohu");
        old.writeInt(2);
        old.writeBytes("kg");
        old.writeLong(10000);
        old.writeInt(0);
        old.writeInt(0);
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        crc.update(bytes.toByteArray());
        old.writeInt((int) crc.getValue());
        i = Backup.read(new java.io.ByteArrayInputStream(bytes.toByteArray())).items.get(0);
        check(i.id == 3 && i.name.equals("Rohu") && i.price == 10000 && i.code.isEmpty() && i.stock == null, "a backup from 1.0");
        byte[] changed = file.clone();
        changed[20] ^= 1;
        refused(changed, "a changed byte");
        refused(new byte[0], "an empty file");
        refused("hello".getBytes("UTF-8"), "hello");
    }

    private static void raster() throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[][] rows = {{-1, -1, -1, -1}, {-1, -1, -1, -1}, {0, 5, 9, 9}};
        Can grey = new Can("pwg");
        Raster.page(out, grey, 4, 3, (y, line) -> System.arraycopy(rows[y], 0, line, 0, 4));
        byte[] page = out.toByteArray();
        check(page.length > 1796 && new String(page, 0, 9, "US-ASCII").equals("PwgRaster"), "header");
        java.nio.ByteBuffer h = java.nio.ByteBuffer.wrap(page);
        check(h.getInt(276) == 300 && h.getInt(372) == 4 && h.getInt(376) == 3 && h.getInt(392) == 4 && h.getInt(400) == 18, "size fields");
        byte[] packed = Arrays.copyOfRange(page, 1796, page.length);
        // two equal white rows: repeat 1, four of 255; then 0 and 5 as literals, and two nines as a run
        check(Arrays.equals(packed, new byte[] {1, 3, -1, 0, (byte) 255, 0, 5, 1, 9}), "packed " + Arrays.toString(packed));

        Can colour = new Can("urf");
        colour.colour = true;
        colour.dpi = 600;
        out.reset();
        Raster.page(out, colour, 3, 1, (y, line) -> System.arraycopy(new byte[] {1, 2, 3, 1, 2, 3, 7, 8, 9}, 0, line, 0, 9));
        page = out.toByteArray();
        h = java.nio.ByteBuffer.wrap(page);
        check(page[0] == 24 && page[1] == 1 && page[2] == 1 && h.getInt(12) == 3 && h.getInt(16) == 1 && h.getInt(20) == 600, "URF header");
        check(Arrays.equals(Arrays.copyOfRange(page, 32, page.length), new byte[] {0, 1, 1, 2, 3, 0, 7, 8, 9}), "colour dots stay whole");
        check(Arrays.equals(colour.start(3), new byte[] {'U', 'N', 'I', 'R', 'A', 'S', 'T', 0, 0, 0, 0, 3}), "URF counts its pages");
        check(new String(grey.start(3), "US-ASCII").equals("RaS2"), "PWG start");
    }

    private static void can() throws IOException {
        Can c = Can.urf("V1.4,CP1,W8,SRGB24,RS300-600,DM1");
        check(c.colour && c.dpi == 300, "colour inkjet");
        c = Can.urf("W8,RS600");
        check(!c.colour && c.dpi == 600 && c.base() == 300, "a laser with 600 dpi alone is drawn at 300 and doubled");
        check(Can.urf("SRGB24,RS360-720").base() == 360, "Epson");
    }

    private static void cable() throws IOException {
        Can c = Can.cable("MFG:EPSON;CMD:ESCPL2,BDC,D4,ESCPR7,END4,URF;MDL:L3250;URF:CP1,W8,SRGB24,RS360;");
        check(c.format.equals("urf") && c.colour && c.dpi == 360, "Apple Raster by cable");
        check(Can.cable("MFG:HP;COMMAND SET:PJL,PCLXL,PCL,POSTSCRIPT;").format.equals("pcl"), "PCL laser");
        check(Can.cable("MFG:X;CMD:PJL,PWGRaster;").format.equals("pwg"), "PWG by cable");
        for (String id : new String[] {"MFG:HP;CMD:PCL3GUI,PJL;MDL:DeskJet;", "MFG:EPSON;CMD:ESCPL2,ESCPR1;", ""}) {
            try {
                Can.cable(id);
                throw new AssertionError("took " + id);
            } catch (Job.Problem expected) { }
        }
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        // two rows of 16 dots: the first ends blank, the second is empty
        Pcl.page(out, new byte[] {(byte) 0x80, 0, 0, 0}, 2, 0, 2, 7, 9);
        check(out.toString("ISO-8859-1").equals("\u001b*p7x9Y\u001b*r1A\u001b*b1W\u0080\u001b*b0W\u001b*rC\f"), "PCL page");
    }

    /** Acts on ESC/P the way the printer does, and gives back the dots it would print. */
    private static boolean[][] hammer(byte[] job, int wide, int tall) {
        boolean[][] paper = new boolean[tall][wide];
        int y = 0;
        for (int i = 0; i < job.length; ) {
            int b = job[i++] & 0xFF;
            if (b == '\r') continue;
            check(b == 0x1B, "only commands here, not " + b);
            int what = job[i++];
            if (what == 'J') {
                y += job[i++] & 0xFF;
                continue;
            }
            check(what == '*', "command " + what);
            boolean nine = job[i++] == 1;
            int columns = (job[i++] & 0xFF) | (job[i++] & 0xFF) << 8, rows = nine ? 8 : 24;
            for (int x = 0; x < columns; x++)
                for (int pin = 0; pin < rows; pin++)
                    if ((job[i + x * rows / 8 + pin / 8] & 0x80 >> pin % 8) != 0) paper[y + pin * (nine ? 3 : 1)][x] = true;
            i += columns * rows / 8;
        }
        check(y >= tall - 24, "the paper moves past the page: " + y);
        return paper;
    }

    private static void pins() {
        int wide = 300, tall = 55, stride = 38;
        byte[] dots = new byte[stride * tall];
        new java.util.Random(3).nextBytes(dots);
        for (int y = 0; y < tall; y++) dots[y * stride + stride - 1] &= 0xF0; // 300 is not a whole number of bytes
        for (int y = 20; y < 50; y++) Arrays.fill(dots, y * stride, (y + 1) * stride, (byte) 0);
        for (boolean nine : new boolean[] {false, true}) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            Pins.page(out, dots, wide, tall, nine);
            boolean[][] paper = hammer(out.toByteArray(), wide, tall + 24);
            for (int y = 0; y < tall; y++)
                for (int x = 0; x < wide; x++)
                    check(paper[y][x] == ((dots[y * stride + x / 8] & 0x80 >> x % 8) != 0), (nine ? "9" : "24") + " pins at " + x + "," + y);
        }
    }

    private static void sale() {
        Item soap = new Item(5, "Soap", "pcs", 4000, "012345678905", 2500L);
        check(soap.code.equals("0012345678905"), "a 12-digit code is the same as its 13-digit form");
        check(Item.code(" 0012345678905 ").equals(soap.code) && Item.code("AB-12").equals("AB-12"), "codes");
        check(soap.left().equals("2.5 left") && new Item(1, "x", "kg", 1, "", 0L).left().equals("none left")
            && new Item(1, "x", "kg", 1, "", null).left().isEmpty(), "what is left");
        Bill bill = new Bill();
        bill.sell(soap);
        bill.sell(soap);
        check(bill.lines.size() == 1 && bill.lines.get(0).quantity == 2000 && bill.lines.get(0).item == 5, "a second scan adds one more");
        bill.sell(new Item(5, "Soap", "pcs", 4500, "", null));
        check(bill.lines.size() == 2 && bill.total() == 12500, "a new price is a new line");
    }

    private static final String[] LEFT = {"0001101", "0011001", "0010011", "0111101", "0100011", "0110001", "0101111", "0111011", "0110111", "0001011"};
    private static final String[] FIRST = {"LLLLLL", "LLGLGG", "LLGGLG", "LLGGGL", "LGLLGG", "LGGLLG", "LGGGLL", "LGLGLG", "LGLGGL", "LGGLGL"};

    /** The bars of an EAN-13 or EAN-8 code, 1 for black, from the published tables. */
    private static String bars(String code) {
        String sides = code.length() == 13 ? FIRST[code.charAt(0) - '0'] : "LLLL";
        int from = code.length() == 13 ? 1 : 0, half = sides.length();
        StringBuilder all = new StringBuilder("101");
        for (int i = 0; i < half * 2; i++) {
            String left = LEFT[code.charAt(from + i) - '0'];
            String right = left.replace('0', 'x').replace('1', '0').replace('x', '1');
            if (i == half) all.append("01010");
            all.append(i >= half ? right : sides.charAt(i) == 'L' ? left : new StringBuilder(right).reverse());
        }
        return all.append("101").toString();
    }

    /** A camera's view of a code: uneven light, blur and noise, held upright (turned) or upside down. */
    private static String seen(String bars, double each, boolean turned, boolean flipped, int noise) {
        int w = 640, h = 480;
        byte[] view = new byte[w * h];
        java.util.Random r = new java.util.Random(4);
        int along = turned ? h : w;
        double start = (along - bars.length() * each) / 2;
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int a = turned ? y : x;
                if (flipped) a = along - 1 - a;
                double dark = 0;
                for (int k = 0; k < 8; k++) { // each camera dot sees a little of its neighbours
                    double at = (a - 0.5 + k / 4.0 - start) / each;
                    if (at >= 0 && at < bars.length() && bars.charAt((int) at) == '1') dark += 1 / 8.0;
                }
                double light = 120 + 100.0 * x / w;
                view[y * w + x] = (byte) Math.max(0, Math.min(255, light * (1 - 0.8 * dark) + r.nextInt(2 * noise + 1) - noise));
            }
        return Barcode.read(view, w, h);
    }

    private static void barcode() {
        for (String code : new String[] {"8901030865275", "4006381333931", "0012345678905", "96385074"}) {
            String bars = bars(code);
            for (int way = 0; way < 4; way++)
                for (double each : new double[] {2.3, 3, 4.1})
                    check(code.equals(seen(bars, each, way > 1, way % 2 == 1, 8)), code + " held way " + way + " at " + each);
        }
        check(seen(bars("8901030865279"), 3, false, false, 0) == null, "a wrong check digit");
        byte[] view = new byte[640 * 480];
        for (int i = 0; i < 200; i++) {
            new java.util.Random(i).nextBytes(view);
            check(Barcode.read(view, 640, 480) == null, "nothing there");
        }
    }

    private static void make() {
        for (String code : new String[] {"8901030865275", "4006381333931", "0012345678905", "96385074"}) {
            check(Make.ean(code).equals(bars(code)), "bars of " + code);
            check(code.equals(seen(Make.ean(code), 3, false, false, 8)), "read back " + code);
        }
        check(Make.ean("012345678905").equals(Make.ean("0012345678905")), "UPC-A");
        refused(() -> Make.ean("8901030865279"), "a wrong check digit");
        refused(() -> Make.ean("123"), "too short");
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int v = 0; v < Make.CODE128.length; v++) { // a mistyped table breaks one of these
            String p = Make.CODE128[v];
            int all = 0, black = 0;
            for (int i = 0; i < p.length(); i++) {
                all += p.charAt(i) - '0';
                if (i % 2 == 0) black += p.charAt(i) - '0';
            }
            check(seen.add(p) && (v == 106 ? all == 13 : all == 11 && black % 2 == 0), "Code 128 pattern " + v);
        }
        check(seen.size() == 107, "Code 128 patterns");
        check(Arrays.equals(Make.values("PJJ123C"), new int[] {104, 48, 42, 42, 17, 18, 19, 35, 55}), "letters");
        check(Arrays.equals(Make.values("1234"), new int[] {105, 12, 34, 82}), "digit pairs");
        check(Make.code128("A").length() == 3 * 11 + 13, "bars");
        refused(() -> Make.code128("caf\u00e9"), "not ASCII");
        check(Make.wifi("a;b", "p:\\q").equals("WIFI:T:WPA;S:a\\;b;P:p\\:\\\\q;;"), "escaped Wi-Fi");
        check(Make.wifi("open", "").equals("WIFI:T:nopass;S:open;;"), "open Wi-Fi");
    }

    private static void designs() throws IOException {
        java.io.File temp = java.nio.file.Files.createTempDirectory("design").toFile();
        java.io.File photo = new java.io.File(temp, "photo"), folder = new java.io.File(temp, "one"), cache = new java.io.File(temp, "cache");
        cache.mkdir();
        java.nio.file.Files.write(photo.toPath(), new byte[] {1, 2, 3});
        Piece words = new Piece(Piece.NOTE), picture = new Piece(Piece.PICTURE);
        words.first = "Sale \u20b9 5\ntoday";
        words.side = 1;
        picture.picture = photo;
        Piece.save(folder, "Offer", Arrays.asList(words, picture));
        check("Offer".equals(Piece.name(folder)), "name");
        java.util.List<Piece> back = Piece.load(folder, cache);
        Piece.delete(folder);
        check(!folder.exists() && Piece.name(folder) == null, "removed");
        check(back.size() == 2 && back.get(0).first.equals(words.first) && back.get(0).side == 1 && back.get(1).size == 2, "pieces");
        check(java.nio.file.Files.readAllBytes(back.get(1).picture.toPath()).length == 3, "the picture outlives the saved design");
        back.get(1).picture.delete();
        cache.delete();
        photo.delete();
        temp.delete();
    }

    /** One IPP value, with its name, or without for a further value of the same name. */
    private static void ippValue(java.io.DataOutputStream to, int tag, String name, byte[] value) throws IOException {
        to.write(tag);
        to.writeUTF(name);
        to.writeShort(value.length);
        to.write(value);
    }

    private static void ipp() throws Exception {
        final java.io.ByteArrayOutputStream got = new java.io.ByteArrayOutputStream();
        final int[] answer = {0};
        final String[] formats = {"image/pwg-raster"};
        com.sun.net.httpserver.HttpServer printer = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        printer.createContext("/", x -> { // everything but /ipp/printer is missing here
            java.io.ByteArrayOutputStream in = new java.io.ByteArrayOutputStream();
            byte[] piece = new byte[4096];
            for (int n; (n = x.getRequestBody().read(piece)) >= 0; ) in.write(piece, 0, n);
            java.io.ByteArrayOutputStream reply = new java.io.ByteArrayOutputStream();
            java.io.DataOutputStream out = new java.io.DataOutputStream(reply);
            boolean asked = in.toByteArray()[3] == 0x0B;
            if (!x.getRequestURI().getPath().equals("/ipp/printer")) {
                out.write(new byte[] {2, 0, 4, 6, 0, 0, 0, 1, 3});
            } else if (asked) {
                out.write(new byte[] {2, 0, 0, 0, 0, 0, 0, 1, 1});
                ippValue(out, 0x47, "attributes-charset", "utf-8".getBytes());
                out.write(4);
                ippValue(out, 0x49, "document-format-supported", "application/pdf".getBytes());
                ippValue(out, 0x49, "", formats[0].getBytes());
                ippValue(out, 0x32, "pwg-raster-document-resolution-supported", new byte[] {0, 0, 1, 104, 0, 0, 1, 104, 3});
                ippValue(out, 0x44, "pwg-raster-document-type-supported", "sgray_8".getBytes());
                ippValue(out, 0x44, "", "srgb_8".getBytes());
                ippValue(out, 0x44, "urf-supported", "W8".getBytes());
                ippValue(out, 0x44, "", "RS600".getBytes());
                out.write(3);
            } else {
                got.reset();
                in.writeTo(got);
                out.write(new byte[] {2, 0, (byte) (answer[0] >> 8), (byte) answer[0], 0, 0, 0, 1, 3});
            }
            x.sendResponseHeaders(200, asked ? 0 : reply.size()); // 0 sends it in chunks, as some printers do
            reply.writeTo(x.getResponseBody());
            x.close();
        });
        printer.start();
        java.io.File pages = java.io.File.createTempFile("pages", ".ras");
        java.nio.file.Files.write(pages.toPath(), new byte[] {42, 43});
        try {
            String at = "127.0.0.1:" + printer.getAddress().getPort();
            Ipp.Door door = () -> NetLink.open(at);
            Can can = Ipp.ask(door, at);
            check(can.format.equals("pwg") && can.path.equals("/ipp/printer") && can.dpi == 360 && can.colour, "what the printer takes");
            Ipp.print(door, at, can, "slip", pages, 1, 2);
            byte[] sent = got.toByteArray();
            check(sent[0] == 2 && sent[1] == 0 && sent[3] == 2, "Print-Job");
            String all = new String(sent, "ISO-8859-1");
            check(all.contains("ipp://" + at + "/ipp/printer") && all.contains("image/pwg-raster") && all.endsWith("RaS2*+*+"), "request");
            answer[0] = 0x040a;
            try {
                Ipp.print(door, at, can, "slip", pages, 1, 1);
                throw new AssertionError("a refusal was not noticed");
            } catch (Job.Problem e) {
                check(e.getMessage().contains("format"), e.getMessage());
            }
            formats[0] = "image/urf";
            can = Ipp.ask(door, at);
            check(can.format.equals("urf") && can.dpi == 600 && !can.colour, "an AirPrint printer");
            formats[0] = "image/jpeg";
            try {
                Ipp.ask(door, at);
                throw new AssertionError("a printer that takes neither was accepted");
            } catch (Job.Problem expected) { }
        } finally {
            printer.stop(0);
            pages.delete();
        }
    }
}
