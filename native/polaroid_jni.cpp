#include <jni.h>
#include "polaroid.h"

struct Path {
    JNIEnv* e; jstring s; const char* c;
    Path(JNIEnv* e_, jstring s_) : e(e_), s(s_), c(s_ ? e_->GetStringUTFChars(s_, NULL) : NULL) {}
    ~Path() { if (c) e->ReleaseStringUTFChars(s, c); }
};

// The small print for the screen: its width, then its dots. Null if it could not be made.
extern "C" JNIEXPORT jintArray JNICALL Java_com_polaroidcam_Print_quick(JNIEnv* e, jclass, jstring from, jint style, jint maxW, jint maxH, jfloat par) {
    Path f(e, from); polaroid::Small s; s.maxW = maxW; s.maxH = maxH; s.par = par;
    if (!f.c || maxW < 8 || maxH < 8 || !(par > .1f) || !polaroid::make(f.c, NULL, style, 0, true, &s)) return NULL;
    polaroid::dither(&s.px[0], s.w, s.h);
    jintArray a = e->NewIntArray((jsize)s.px.size() + 1); if (!a) return NULL;
    jint w = s.w; e->SetIntArrayRegion(a, 0, 1, &w); e->SetIntArrayRegion(a, 1, (jsize)s.px.size(), (const jint*)&s.px[0]);
    return a;
}

// Prepares any picture for the camera's 16-level screen, in place.
extern "C" JNIEXPORT void JNICALL Java_com_polaroidcam_Print_dither(JNIEnv* e, jclass, jintArray a, jint w) {
    const jsize n = e->GetArrayLength(a); if (w < 1 || n < w) return;
    jint* p = e->GetIntArrayElements(a, NULL); if (!p) return;
    polaroid::dither((uint32_t*)p, w, n / w); e->ReleaseIntArrayElements(a, p, 0);
}

extern "C" JNIEXPORT jboolean JNICALL Java_com_polaroidcam_Print_full(JNIEnv* e, jclass, jstring from, jstring to, jint style) {
    Path f(e, from), t(e, to);
    return f.c && t.c && polaroid::make(f.c, t.c, style, 95, false, NULL);
}
