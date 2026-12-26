import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class Grab {
    static boolean want = false;
    static final int EVIOCGRAB = 0x40044590;
    static final Map<String, String> names = new ConcurrentHashMap<String, String>();
    static final Map<String, FileDescriptor> fds = new ConcurrentHashMap<String, FileDescriptor>();

    static void attach(String path, FileInputStream in, String key, boolean on) {
        if (!want) return;
        String n = names.get(path);
        if (n == null || !n.toLowerCase().contains(key)) return;
        try {
            FileDescriptor fd = in.getFD();
            fds.put(path, fd);
            if (on) ioctl(path, fd, true);
        } catch (IOException e) { System.out.println("grab attach failed " + path + ": " + e); }
    }

    static void detach(String path) { fds.remove(path); }

    static void set(boolean on) {
        for (Map.Entry<String, FileDescriptor> e : fds.entrySet()) ioctl(e.getKey(), e.getValue(), on);
    }

    static void ioctl(String path, FileDescriptor fd, boolean on) {
        try {
            Object os = Class.forName("libcore.io.Libcore").getField("os").get(null);
            Method two = null;
            for (Method m : os.getClass().getMethods()) {
                if (!m.getName().equals("ioctlInt")) continue;
                Class<?>[] p = m.getParameterTypes();
                if (p.length == 3) {
                    Object ref = p[2].getConstructor(int.class).newInstance(on ? 1 : 0);
                    m.invoke(os, fd, EVIOCGRAB, ref);
                    System.out.println("grab " + (on ? "ON " : "OFF ") + path + " -> ok (3-arg)");
                    return;
                }
                if (p.length == 2) two = m;
            }
            if (two != null) {
                if (on) {
                    two.invoke(os, fd, EVIOCGRAB);
                    System.out.println("grab ON " + path + " -> ok (2-arg, cannot release until STOP)");
                } else System.out.println("grab release not supported here; press STOP to release " + path);
                return;
            }
            System.out.println("grab: no ioctlInt method found");
        } catch (Throwable t) {
            Throwable c = t.getCause() != null ? t.getCause() : t;
            System.out.println("grab FAILED " + path + ": " + c);
        }
    }
}
