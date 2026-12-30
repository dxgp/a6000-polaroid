package com.polaroidcam;

import java.io.File;
import java.io.FileWriter;

/** POLAROID/LOG.TXT on the card: what happened and how long prints took. Starts again when it gets long. */
final class Log {
    static File file;
    static synchronized void write(String s) {
        if (file == null) return;
        try {
            FileWriter w = new FileWriter(file, file.length() < 50000);
            w.write(android.os.SystemClock.elapsedRealtime() / 1000 + "s " + s + "\n"); w.close();
        } catch (Exception e) { }
    }
}
