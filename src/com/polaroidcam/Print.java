package com.polaroidcam;

/** The print engine (native/polaroid.h). style: 0 Classic, 1 Modern. */
final class Print {
    static { System.loadLibrary("polaroid"); }
    /** A small print for the screen: its width, then its dots. par: how much wider than tall a screen dot is. */
    static native int[] quick(String photo, int style, int maxW, int maxH, float par);
    /** Mixes colours in fine dots, because the camera's screen has only 16 levels of each. */
    static native void dither(int[] dots, int w);
    static native boolean full(String photo, String to, int style);
}
