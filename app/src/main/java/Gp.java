import java.io.*;
import java.nio.*;
import java.util.*;

public class Gp {
    static final int SZ = 4376;
    static int evN, sentN;
    static final Object LK = new Object();
    static final Set<Integer> down = new HashSet<Integer>();
    static final Map<Integer, Integer> MAP = new HashMap<Integer, Integer>();
    static final Set<String> active = Collections.synchronizedSet(new HashSet<String>());
    static double accX, accY, sx, sy, sens = 0.06, dz = 0.12, smooth = 0.5;
    static long wheelUntil;
    static boolean enabled = true, invY = false, moveDpad = false;
    static String trig = "both", only = null, idMode = "generic", srcKey = "2.4g";
    static RandomAccessFile uhid;

    static class Dev {
        String name = "", h = "", uniq = "";
        int vid, pid, ver;
        List<String> ev = new ArrayList<String>();
    }

    static final int[] RD = {
        0x05,0x01, 0x09,0x05, 0xA1,0x01,
        0x09,0x01, 0xA1,0x00,
        0x09,0x30, 0x09,0x31, 0x09,0x32, 0x09,0x35,
        0x15,0x00, 0x26,0xFF,0x00, 0x75,0x08, 0x95,0x04, 0x81,0x02,
        0xC0,
        0x05,0x02, 0x09,0xC5, 0x09,0xC4,
        0x15,0x00, 0x26,0xFF,0x00, 0x75,0x08, 0x95,0x02, 0x81,0x02,
        0x05,0x01, 0x09,0x39, 0x15,0x00, 0x25,0x07, 0x35,0x00, 0x46,0x3B,0x01,
        0x65,0x14, 0x75,0x04, 0x95,0x01, 0x81,0x42,
        0x75,0x04, 0x95,0x01, 0x81,0x03,
        0x65,0x00,
        0x05,0x09, 0x19,0x01, 0x29,0x0F, 0x15,0x00, 0x25,0x01, 0x75,0x01, 0x95,0x0F, 0x81,0x02,
        0x75,0x01, 0x95,0x01, 0x81,0x03,
        0xC0 };

    static void m(int bit, int... codes) {
        for (int c : codes) { Integer o = MAP.get(c); MAP.put(c, (o == null ? 0 : o) | (1 << bit)); }
    }

    // bits: 0=A 1=B 3=X 4=Y 6=L1 7=R1 8=L2 9=R2 10=Select 11=Start 13=L3 14=R3
    static void buildMap() {
        m(0, 18, 57, 28);
        m(1, 34, 14);
        m(3, 19, 45);
        m(4, 33);
        m(6, 15, 50);
        m(7, 16, 2, 3);
        m(10, 25);
        m(11, 1);
        m(13, 42);
        m(14, 29, 46, 274);
    }

    static boolean has(int... c) { for (int x : c) if (down.contains(x)) return true; return false; }
    static int ax(double v) { return Math.max(0, Math.min(255, (int) Math.round(128 + v * 127))); }
    static double shape(double v) {
        double a = Math.abs(v);
        if (a < 0.02) return 0;
        a = dz + (1 - dz) * Math.min(1, a);
        return v < 0 ? -a : a;
    }

    static byte[] build() {
        byte[] r = new byte[9];
        if (!enabled) {
            accX = accY = sx = sy = 0;
            r[0] = r[1] = r[2] = r[3] = (byte) 128; r[6] = 8;
            return r;
        }
        double mx = (has(32) ? 1 : 0) - (has(30) ? 1 : 0);
        double my = (has(31) ? 1 : 0) - (has(17) ? 1 : 0);
        int hx = 0, hy = 0;
        if (moveDpad) { hx = (int) mx; hy = (int) my; mx = 0; my = 0; }
        if (has(106, 47)) hx++;
        if (has(105, 44)) hx--;
        if (has(108)) hy++;
        if (has(103)) hy--;
        hx = Math.max(-1, Math.min(1, hx)); hy = Math.max(-1, Math.min(1, hy));
        if (mx != 0 && my != 0) { mx *= 0.7071; my *= 0.7071; }

        double dx = accX, dy = invY ? -accY : accY;
        accX = 0; accY = 0;
        sx = sx * smooth + dx * sens * (1 - smooth);
        sy = sy * smooth + dy * sens * (1 - smooth);

        int b = 0;
        for (int c : down) { Integer v = MAP.get(c); if (v != null) b |= v; }
        if (System.currentTimeMillis() < wheelUntil) b |= 1 << 7;
        boolean r2 = has(272, 97), l2 = has(273, 56);
        b &= ~((1 << 8) | (1 << 9));
        if (!trig.equals("axis")) { if (l2) b |= 1 << 8; if (r2) b |= 1 << 9; }
        boolean useAxis = !trig.equals("button");

        int hat = 8;
        if (hx == 0 && hy == -1) hat = 0; else if (hx == 1 && hy == -1) hat = 1;
        else if (hx == 1 && hy == 0) hat = 2; else if (hx == 1 && hy == 1) hat = 3;
        else if (hx == 0 && hy == 1) hat = 4; else if (hx == -1 && hy == 1) hat = 5;
        else if (hx == -1 && hy == 0) hat = 6; else if (hx == -1 && hy == -1) hat = 7;

        r[0] = (byte) ax(mx); r[1] = (byte) ax(my);
        r[2] = (byte) ax(shape(sx)); r[3] = (byte) ax(shape(sy));
        r[4] = (byte) (useAxis && l2 ? 255 : 0);
        r[5] = (byte) (useAxis && r2 ? 255 : 0);
        r[6] = (byte) hat; r[7] = (byte) (b & 0xff); r[8] = (byte) ((b >> 8) & 0xff);
        return r;
    }

    static void handle(int type, int code, int val) {
        synchronized (LK) {
            if (type == 1) {
                if (val != 2 && evN++ < 40) System.out.println("key " + code + "=" + val);
                if (val == 2) return;
                if (code == 88 && val == 1) { enabled = !enabled; down.clear(); Grab.set(enabled); System.out.println("bridge enabled=" + enabled); return; }
                if (val != 0) down.add(code); else down.remove(code);
            } else if (type == 2) {
                if (code == 0) accX += val; else if (code == 1) accY += val;
                else if (code == 8 && val != 0) wheelUntil = System.currentTimeMillis() + 70;
            }
        }
    }

    static void readDev(String path) {
        int sz = android.os.Process.is64Bit() ? 24 : 16;
        byte[] b = new byte[sz];
        ByteBuffer bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
        FileInputStream in = null;
        try {
            in = new FileInputStream(path);
            Grab.attach(path, in, srcKey, enabled);
            while (true) {
                int off = 0;
                while (off < sz) { int n = in.read(b, off, sz - off); if (n < 0) return; off += n; }
                handle(bb.getShort(sz - 8) & 0xffff, bb.getShort(sz - 6) & 0xffff, bb.getInt(sz - 4));
            }
        } catch (IOException e) {
            System.out.println("lost " + path + ": " + e);
        } finally {
            active.remove(path); Grab.detach(path);
            synchronized (LK) { down.clear(); }
            try { if (in != null) in.close(); } catch (IOException e) { }
        }
    }

    static List<Dev> devices() {
        List<Dev> out = new ArrayList<Dev>();
        try {
            BufferedReader r = new BufferedReader(new FileReader("/proc/bus/input/devices"));
            Dev d = new Dev();
            String l;
            while (true) {
                l = r.readLine();
                if (l == null || l.isEmpty()) {
                    if (!d.name.isEmpty()) {
                        for (String t : d.h.trim().split("\\s+")) if (t.startsWith("event")) d.ev.add("/dev/input/" + t);
                        out.add(d);
                    }
                    d = new Dev();
                    if (l == null) break;
                    continue;
                }
                if (l.startsWith("N: Name=")) d.name = l.substring(8).replace("\"", "");
                else if (l.startsWith("H: Handlers=")) d.h = l.substring(12);
                else if (l.startsWith("U: Uniq=")) d.uniq = l.substring(8).trim();
                else if (l.startsWith("I: ")) {
                    for (String t : l.substring(3).trim().split("\\s+")) {
                        int i = t.indexOf('=');
                        if (i < 0) continue;
                        try {
                            int v = Integer.parseInt(t.substring(i + 1), 16);
                            if (t.startsWith("Vendor")) d.vid = v;
                            else if (t.startsWith("Product")) d.pid = v;
                            else if (t.startsWith("Version")) d.ver = v;
                        } catch (NumberFormatException e) { }
                    }
                }
            }
            r.close();
        } catch (IOException e) { System.out.println("cannot read /proc/bus/input/devices: " + e); }
        return out;
    }

    static Map<String, String> scan() {
        Map<String, String> out = new LinkedHashMap<String, String>();
        for (Dev d : devices()) {
            if (d.uniq.equals("gpbridge")) continue;
            if (only != null && !d.name.toLowerCase().contains(only)) continue;
            for (String p : d.ev) out.put(p, d.name);
        }
        return out;
    }

    static void put(ByteBuffer b, int off, String s, int max) {
        byte[] x = s.getBytes();
        System.arraycopy(x, 0, b.array(), off, Math.min(x.length, max));
    }

    static void create(String name, int vid, int pid, int ver) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(SZ).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0, 11);
        put(b, 4, name, 127);
        put(b, 132, "gpbridge", 63);
        put(b, 196, "gpbridge", 63);
        b.putShort(260, (short) RD.length);
        b.putShort(262, (short) 3);
        b.putInt(264, vid); b.putInt(268, pid); b.putInt(272, ver); b.putInt(276, 0);
        for (int i = 0; i < RD.length; i++) b.put(280 + i, (byte) RD[i]);
        uhid.write(b.array());
    }

    static void send(byte[] rep) {
        try {
            ByteBuffer b = ByteBuffer.allocate(SZ).order(ByteOrder.LITTLE_ENDIAN);
            b.putInt(0, 12); b.putShort(4, (short) rep.length);
            for (int i = 0; i < rep.length; i++) b.put(6 + i, rep[i]);
            synchronized (uhid) { uhid.write(b.array()); }
        } catch (IOException e) { System.out.println("uhid write failed: " + e); System.exit(1); }
    }

    public static void main(String[] args) throws Exception {
        for (String s : args) {
            int i = s.indexOf('=');
            if (i < 0) continue;
            String k = s.substring(0, i), v = s.substring(i + 1);
            if (k.equals("sens")) sens = Double.parseDouble(v);
            else if (k.equals("dz")) dz = Double.parseDouble(v);
            else if (k.equals("smooth")) smooth = Double.parseDouble(v);
            else if (k.equals("invy")) invY = v.equals("1");
            else if (k.equals("move")) moveDpad = v.equals("dpad");
            else if (k.equals("trig")) trig = v;
            else if (k.equals("only")) only = v.toLowerCase();
            else if (k.equals("id")) idMode = v;
            else if (k.equals("src")) srcKey = v.toLowerCase();
            else if (k.equals("grab")) Grab.want = v.equals("1");
        }
        buildMap();
        if (idMode.equals("xbox")) { RD[15] = 0x33; RD[17] = 0x34; RD[31] = 0x01; RD[33] = 0x32; RD[35] = 0x35; }
        for (Dev d : devices())
            System.out.println("device: " + d.name + " vid=" + Integer.toHexString(d.vid) + " pid=" + Integer.toHexString(d.pid) + " handlers=" + d.h.trim() + " uniq=" + d.uniq);
        String name = "VirtualPad";
        int vid = 0x1209, pid = 0x4750, ver = 1;
        if (idMode.equals("xbox")) {
            name = "Xbox 360 Controller";
            vid = 0x045e; pid = 0x028e; ver = 0x0110;
        } else if (idMode.equals("clone")) {
            Dev src = null;
            for (Dev d : devices()) {
                if (d.uniq.equals("gpbridge") || !d.name.toLowerCase().contains(srcKey)) continue;
                if (src == null || (d.h.contains("js") && !src.h.contains("js"))) src = d;
            }
            if (src != null) { name = src.name; vid = src.vid; pid = src.pid; ver = src.ver; }
            else System.out.println("WARNING: no device matching '" + srcKey + "' found, using generic identity");
        }
        try {
            uhid = new RandomAccessFile("/dev/uhid", "rw");
            create(name, vid, pid, ver);
        } catch (Exception e) {
            System.out.println("FAILED to create virtual gamepad: " + e);
            System.out.println("This device blocks /dev/uhid for the shell user.");
            return;
        }
        System.out.println("virtual gamepad created as '" + name + "' vid=" + Integer.toHexString(vid) + " pid=" + Integer.toHexString(pid)
            + " sens=" + sens + " dz=" + dz + " smooth=" + smooth + " trig=" + trig);
        Thread rd = new Thread(new Runnable() { public void run() {
            try { byte[] t = new byte[SZ]; while (uhid.read(t) > 0) { } } catch (IOException e) { } } });
        rd.setDaemon(true); rd.start();
        Thread sc = new Thread(new Runnable() { public void run() {
            while (true) {
                Map<String, String> devs = scan();
                for (Map.Entry<String, String> e : devs.entrySet()) {
                    final String p = e.getKey();
                    if (active.add(p)) {
                        System.out.println("reading " + p + " (" + e.getValue() + ")");
                        Grab.names.put(p, e.getValue());
                        Thread t = new Thread(new Runnable() { public void run() { readDev(p); } });
                        t.setDaemon(true); t.start();
                    }
                }
                try { Thread.sleep(2000); } catch (InterruptedException x) { return; }
            }
        } });
        sc.setDaemon(true); sc.start();
        Runtime.getRuntime().addShutdownHook(new Thread() { public void run() {
            try {
                ByteBuffer b = ByteBuffer.allocate(SZ).order(ByteOrder.LITTLE_ENDIAN);
                b.putInt(0, 1);
                synchronized (uhid) { uhid.write(b.array()); }
            } catch (Exception e) { } } });
        Thread.sleep(500);
        byte[] last = null;
        while (true) {
            Thread.sleep(4);
            byte[] rep;
            synchronized (LK) { rep = build(); }
            if (last == null || !Arrays.equals(rep, last)) { send(rep); last = rep; if (sentN++ < 60) System.out.println("report " + Arrays.toString(rep)); }
        }
    }
}
