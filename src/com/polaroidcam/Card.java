package com.polaroidcam;

import android.os.Environment;
import java.io.File;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/** Finds new photos on the card and keeps the prints in POLAROID/. Used from one thread, except prints(). */
final class Card {
    private final File root;
    private final HashSet<String> known = new HashSet<String>();
    boolean rawSeen;                    // a RAW file arrived since the last fresh()

    Card() { this(findRoot()); }
    Card(File root) { this.root = root; }

    private static File findRoot() {
        File first = Environment.getExternalStorageDirectory();
        File[] all = { first, new File("/storage/sdcard1"), new File("/mnt/sdcard"), new File("/storage/extSdCard") };
        for (File r : all) if (!folders(r).isEmpty()) return r;
        return first;
    }

    private static List<File> folders(File root) {
        ArrayList<File> out = new ArrayList<File>();
        File[] all = new File(root, "DCIM").listFiles();
        if (all != null) for (File d : all) if (!d.getName().startsWith(".") && d.isDirectory()) out.add(d);
        return out;
    }

    /** Photos that were not there last time. The first call just learns what is on the card. */
    List<File> fresh() {
        ArrayList<File> out = new ArrayList<File>();
        rawSeen = false;
        for (File d : folders(root)) {
            String[] names = d.list();
            if (names == null) continue;
            for (String n : names) {
                String up = n.toUpperCase(Locale.US);
                boolean raw = up.endsWith(".ARW");
                if (!raw && !up.endsWith(".JPG")) continue;
                if (!known.add(d.getName() + "/" + n)) continue;
                if (raw) rawSeen = true; else out.add(new File(d, n));
            }
        }
        Collections.sort(out);
        return out;
    }

    /** Waits until the camera has finished writing a photo. */
    static boolean whole(File f) throws InterruptedException {
        long last = -1; int same = 0;
        for (int i = 0; i < 400; i++) {
            long n = f.length();
            same = n > 0 && n == last ? same + 1 : 0;
            if (same >= 2 && ended(f, n) || same >= 27) return true;      // 27: two seconds without growing
            last = n; Thread.sleep(75);
        }
        return false;
    }

    private static boolean ended(File f, long n) {
        RandomAccessFile r = null;
        try {
            r = new RandomAccessFile(f, "r");
            byte[] b = new byte[(int) Math.min(n, 131072)];               // the camera fills the last block with zeros
            r.seek(n - b.length); r.readFully(b);
            int i = b.length - 1;
            while (i > 0 && b[i] == 0) i--;
            return i > 0 && (b[i] & 0xFF) == 0xD9 && (b[i - 1] & 0xFF) == 0xFF;
        } catch (Exception e) { return false; }
        finally { if (r != null) try { r.close(); } catch (Exception e) { } }
    }

    File folder() { File d = new File(root, "POLAROID"); d.mkdirs(); return d; }

    /** Finished prints, oldest first. */
    List<File> prints() {
        ArrayList<File> out = new ArrayList<File>();
        String[] names = folder().list();
        if (names != null) for (String n : names) if (n.matches("POL\\d{5}\\.JPG")) out.add(new File(folder(), n));
        Collections.sort(out);
        return out;
    }

    /** Clears what a sudden power-off may have left half written. */
    void tidy() {
        String[] names = folder().list();
        if (names != null) for (String n : names) if (n.matches("POL\\d{5}\\.TMP")) new File(folder(), n).delete();
    }

    /** Where the next print goes. */
    File next() {
        List<File> all = prints();
        int n = all.isEmpty() ? 1 : Integer.parseInt(all.get(all.size() - 1).getName().substring(3, 8)) + 1;
        if (n > 99999) for (n = 1; new File(folder(), name(n)).exists(); ) n++;
        return new File(folder(), name(n));
    }

    private static String name(int n) { return String.format(Locale.US, "POL%05d.JPG", n); }
}
