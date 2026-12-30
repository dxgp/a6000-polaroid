// In-camera Polaroid prints. One pass over the photo, keeping only a band of 320 rows (about 2 MB), integer maths per
// pixel, no NEON. Shares the work between the camera's four cores: one thread reads the photo, two make the picture,
// and the caller's thread writes the print. The result does not depend on timing.
#pragma once
#include <algorithm>
#include <vector>
#include <math.h>
#include <pthread.h>
#include <setjmp.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <jpeglib.h>
#include "polaroid_luts.h"

namespace polaroid {
enum { CELL = 16, REACH = 14, LOOK = CELL * 16, RING = LOOK + 64, OUT = 64, STEP = 8, MAKERS = 2, SOFT = 4, G = 256 };
struct Style { double bloom, vignette, grain; };
static const Style STYLES[2] = {{.14, .22, 1.1}, {.07, .20, 1.0}};
static const uint8_t PAPER[3] = {231, 234, 236};
typedef std::vector<int32_t> Ints; typedef std::vector<float> Floats;

struct Tables {
    uint16_t lin[1594];      // softened pixel (sum of 25 weights, / 4) -> linear light, 0..16383
    uint16_t raw[256];       // plain pixel -> linear light
    uint16_t pos[4096];      // linear light / 4 -> position in the colour table, 8 bits of fraction
    int8_t grain[G * G];     // repeating film grain, standard deviation 28
    static double toLin(double v) { return v <= .04045 ? v / 12.92 : pow((v + .055) / 1.055, 2.4); }
    Tables() {
        for (int i = 0; i < 1594; i++) { double v = i * 4 / 6375.0; lin[i] = (uint16_t)(16383 * toLin(v > 1 ? 1 : v) + .5); }
        for (int i = 0; i < 256; i++) raw[i] = (uint16_t)(16383 * toLin(i / 255.0) + .5);
        for (int i = 0; i < 4096; i++) {
            double x = i / 4095.0, v = x <= .0031308 ? x * 12.92 : 1.055 * pow(x, 1 / 2.4) - .055;
            pos[i] = (uint16_t)(v * 8191 + .5);
        }
        const int n = G / 2; Floats a(n * n), b(n * n), t(n * n); uint32_t s = 2463534242u;
        for (int i = 0; i < n * n; i++) {
            float v = -6;
            for (int k = 0; k < 12; k++) { s ^= s << 13; s ^= s >> 17; s ^= s << 5; v += (s >> 8) / 16777216.f; }
            a[i] = b[i] = v;
        }
        for (int pass = 0; pass < 3; pass++) {       // small wrapping blur: clumps the grain
            for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) t[y*n+x] = (b[y*n+(x+n-1)%n] + b[y*n+x] + b[y*n+(x+1)%n]) / 3;
            for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) b[y*n+x] = (t[(y+n-1)%n*n+x] + t[y*n+x] + t[(y+1)%n*n+x]) / 3;
        }
        for (int i = 0; i < n * n; i++) b[i] = .5f * a[i] + 1.5f * b[i];
        Floats g(G * G); double sum = 0;
        for (int y = 0; y < G; y++) for (int x = 0; x < G; x++) {
            const int y0 = y / 2, x0 = x / 2, y1 = (y0 + (y & 1)) % n, x1 = (x0 + (x & 1)) % n;
            const float v = (b[y0*n+x0] + b[y0*n+x1] + b[y1*n+x0] + b[y1*n+x1]) / 4;
            g[y*G+x] = v; sum += v * v;
        }
        const double k = 28 / sqrt(sum / (G * G));
        for (int i = 0; i < G * G; i++) { double v = g[i] * k; grain[i] = (int8_t)(v > 127 ? 127 : v < -127 ? -127 : v); }
    }
};

inline uint8_t clamp8(int v) { v = (v + 128) >> 8; return (uint8_t)(v < 0 ? 0 : v > 255 ? 255 : v); }

// Tetrahedral lookup; the grey axis stays exact. noise is in 1/256 of a level.
inline void look(const uint8_t* lut, int r, int g, int b, int noise, uint8_t* out) {
    enum { DR = 3, DG = 99, DB = 3267 };
    const uint8_t* c = lut + (r >> 8) * DR + (g >> 8) * DG + (b >> 8) * DB;
    int f1 = r & 255, f2 = g & 255, f3 = b & 255, d1 = DR, d2 = DG, d3 = DB, t;
    if (f1 < f2) { t = f1; f1 = f2; f2 = t; t = d1; d1 = d2; d2 = t; }
    if (f2 < f3) { t = f2; f2 = f3; f3 = t; t = d2; d2 = d3; d3 = t; }
    if (f1 < f2) { t = f1; f1 = f2; f2 = t; t = d1; d1 = d2; d2 = t; }
    const uint8_t *c1 = c + d1, *c2 = c1 + d2, *c3 = c2 + d3;
    for (int k = 0; k < 3; k++) out[k] = clamp8((256 - f1) * c[k] + (f1 - f2) * c1[k] + (f2 - f3) * c2[k] + f3 * c3[k] + noise);
}

struct Bands { Ints band[2], line; Floats acc; int row[2]; };      // each maker thread has its own

// The glow is worked out on a grid 16 times smaller: a tight and a wide blur of the highlights.
struct Glow {
    int w, h, mc, mr, done; double strength; Floats sum, small, wide, k1, k2;
    std::vector<uint16_t> ix; std::vector<uint8_t> fx;
    void init(int w_, int h_, double unit, double s) {
        w = w_; h = h_; mc = (w + CELL - 1) / CELL; mr = (h + CELL - 1) / CELL; done = 0; strength = s;
        sum.assign(mc * 3, 0); small.assign(mc * mr * 3, 0); wide = small;
        kernel(k1, 10.5 * unit / CELL); kernel(k2, 46 * unit / CELL);
        ix.resize(w); fx.resize(w);
        for (int x = 0; x < w; x++) {
            int p = 2 * x - CELL + 1, i = p < 0 ? 0 : p >> 5, f = p < 0 ? 0 : p & 31;
            if (i > mc - 2) { i = mc - 2; f = 32; }
            ix[x] = i * 3; fx[x] = f;
        }
    }
    static void kernel(Floats& k, double sigma) {
        k.resize(2 * REACH + 1); double t = 0;
        for (int i = -REACH; i <= REACH; i++) t += k[i + REACH] = (float)exp(-.5 * i * i / (sigma * sigma));
        for (size_t i = 0; i < k.size(); i++) k[i] = (float)(k[i] / t);
    }
    void add(const Tables& t, const uint8_t* px, int y) {
        for (int c = 0; c < mc; c++) {
            uint32_t s[3] = {0, 0, 0}; const int e = (c + 1) * CELL < w ? (c + 1) * CELL : w;
            for (int x = c * CELL; x < e; x++, px += 3)
                for (int k = 0; k < 3; k++) { int v = (int)t.raw[px[k]] - 6553; if (v > 0) s[k] += v; }   // only light above 0.4
            for (int k = 0; k < 3; k++) sum[c*3+k] += (float)s[k] / (e - c * CELL);
        }
        if ((y + 1) % CELL && y + 1 < h) return;
        const float rows = (float)(y % CELL + 1); float* o1 = &small[done * mc * 3]; float* o2 = &wide[done * mc * 3];
        for (int c = 0; c < mc; c++) for (int i = -REACH; i <= REACH; i++) {
            const int q = c + i < 0 ? 0 : c + i >= mc ? mc - 1 : c + i;
            for (int k = 0; k < 3; k++) { o1[c*3+k] += sum[q*3+k] * k1[i+REACH] / rows; o2[c*3+k] += sum[q*3+k] * k2[i+REACH] / rows; }
        }
        sum.assign(mc * 3, 0); done++;
    }
    const Ints& at(int r, Bands& t) const {           // one finished grid row, blurred downwards too
        const int slot = r & 1;
        Ints& band = t.band[slot]; Floats& acc = t.acc;
        if (t.row[slot] == r) return band;
        acc.assign(mc * 3, 0);
        for (int i = -REACH; i <= REACH; i++) {
            const int q = r + i < 0 ? 0 : r + i >= mr ? mr - 1 : r + i; const float *a = &small[q*mc*3], *b = &wide[q*mc*3];
            for (int c = 0; c < mc * 3; c++) acc[c] += a[c] * k1[i+REACH] + b[c] * k2[i+REACH];
        }
        t.row[slot] = r;
        for (int c = 0; c < mc * 3; c++) band[c] = (int)(acc[c] * strength + .5);
        return band;
    }
    void line(int y, Bands& t) const {
        int p = 2 * y - CELL + 1, i = p < 0 ? 0 : p >> 5, f = p < 0 ? 0 : p & 31;
        if (i > mr - 2) { i = mr - 2; f = 32; }
        const Ints &a = at(i, t), &b = at(i + 1, t);
        for (int c = 0; c < mc * 3; c++) t.line[c] = (a[c] * (32 - f) + b[c] * f) >> 5;
    }
};

inline int tri(const uint8_t* const* r, int i) {     // 9 rows, weights 1 2 3 4 5 4 3 2 1
    return r[0][i] + r[8][i] + 2 * (r[1][i] + r[7][i]) + 3 * (r[2][i] + r[6][i]) + 4 * (r[3][i] + r[5][i]) + 5 * r[4][i];
}
inline void soften(const uint8_t* s, uint8_t* d, int w) {
    for (int x = 0; x < w; x++) for (int k = 0; k < 3; k++, d++) {
        const uint8_t* p = s + x * 3 + k; int v = 5 * p[0];
        for (int i = 1; i <= SOFT; i++) v += (SOFT + 1 - i) * (p[x < i ? -x * 3 : -i * 3] + p[x + i >= w ? (w - 1 - x) * 3 : i * 3]);
        *d = (uint8_t)((v * 5243 + 65536) >> 17);
    }
}

// Reads, and with set >= 0 writes, a tag value in the photo's EXIF block. Every offset is checked.
struct Exif {
    uint8_t* d; size_t n; bool le;
    uint32_t get(size_t p, int c) const { uint32_t v = 0; if (p + c > n) return 0; for (int i = 0; i < c; i++) v |= (uint32_t)d[p+i] << 8 * (le ? i : c-1-i); return v; }
    void put(size_t p, int c, uint32_t v) { if (p + c <= n) for (int i = 0; i < c; i++) d[p+i] = (uint8_t)(v >> 8 * (le ? i : c-1-i)); }
    bool open(uint8_t* data, size_t len) {
        if (len < 14 || memcmp(data, "Exif\0\0", 6)) return false;
        d = data + 6; n = len - 6; le = d[0] == 'I'; return true;
    }
    uint32_t tag(uint32_t ifd, uint32_t id, long set = -1) {
        const uint32_t count = get(ifd, 2);
        for (uint32_t i = 0; i < count && ifd + 2 + (i + 1) * 12 <= n; i++) {
            const size_t e = ifd + 2 + i * 12;
            if (get(e, 2) != id) continue;
            const int size = get(e + 2, 2) == 3 ? 2 : 4;
            if (set >= 0) put(e + 8, size, (uint32_t)set);
            return get(e + 8, size);
        }
        return 0;
    }
    void resized(int w, int h) {
        const uint32_t ifd = get(4, 4), sub = tag(ifd, 0x8769);
        if (sub) { tag(sub, 0xA002, w); tag(sub, 0xA003, h); }
        put(ifd + 2 + get(ifd, 2) * 12, 4, 0);       // drop the thumbnail of the unprinted photo
    }
};

struct Err { jpeg_error_mgr pub; jmp_buf* jump; };
inline void fail(j_common_ptr c) { longjmp(*((Err*)c->err)->jump, 1); }
inline void quiet(j_common_ptr) {}

// What the photo's header says: which way up, its size, and where Sony's 1616 x 1080 preview starts (0 if none).
struct Head { int turn, w, h; long preview; };
inline Head look_at(FILE* f) {
    Head o = {1, 0, 0, 0}; uint8_t m[4]; std::vector<uint8_t> b; long at = 2;
    for (int i = 0; i < 40; i++) {
        if (fseek(f, at, SEEK_SET) || fread(m, 1, 4, f) != 4 || m[0] != 0xFF || m[1] == 0xDA) break;
        const size_t n = m[2] << 8 | m[3]; if (n < 2) break;
        const bool size = m[1] >= 0xC0 && m[1] <= 0xC2;
        if (size || m[1] == 0xE1 || m[1] == 0xE2) {
            b.assign(n - 2, 0); if (n > 2 && fread(&b[0], 1, n - 2, f) != n - 2) break;
            if (size && n >= 8) { o.h = b[1] << 8 | b[2]; o.w = b[3] << 8 | b[4]; }
            Exif x;
            if (m[1] == 0xE1 && n > 2 && x.open(&b[0], b.size())) o.turn = x.tag(x.get(4, 4), 0x0112);
            if (m[1] == 0xE2 && b.size() > 14 && !memcmp(&b[0], "MPF\0", 4)) {
                x.d = &b[4]; x.n = b.size() - 4; x.le = b[4] == 'I';
                const uint32_t list = x.tag(x.get(4, 4), 0xB002), from = x.get(list + 16 + 8, 4);   // the second picture in the file
                if (list && from) o.preview = at + 8 + (long)from;
            }
        }
        at += 2 + (long)n;
    }
    if (o.preview) {                                 // trust it only if a JPEG really starts there
        if (fseek(f, o.preview, SEEK_SET) || fread(m, 1, 3, f) != 3 || m[0] != 0xFF || m[1] != 0xD8 || m[2] != 0xFF) o.preview = 0;
    }
    return o;
}

// The print scaled down for the screen, as Android colours. par: how much wider than tall a screen dot is.
struct Small {
    int maxW, maxH; double par; int w, h; std::vector<uint32_t> px;       // in: the first three. out: the rest
    std::vector<uint32_t> sum, cnt; std::vector<int> col; int row, rows;
    void begin(int W, int H) {
        double hh = maxH, ww = hh * W / H / par; if (ww > maxW) { hh *= maxW / ww; ww = maxW; }
        w = (int)ww < W ? (int)ww : W; h = (int)hh < H ? (int)hh : H; if (w < 1) w = 1; if (h < 1) h = 1;
        px.assign((size_t)w * h, 0); sum.assign(w * 3, 0); cnt.assign(w, 0); col.resize(W); row = rows = 0;
        for (int x = 0; x < W; x++) { col[x] = (int)((int64_t)x * w / W); cnt[col[x]]++; }
    }
    void add(const uint8_t* p, int y, int W, int H) {
        for (int x = 0; x < W; x++, p += 3) { uint32_t* s = &sum[col[x] * 3]; s[0] += p[0]; s[1] += p[1]; s[2] += p[2]; }
        rows++;
        if (y + 1 < H && (int)((int64_t)(y + 1) * h / H) == row) return;
        for (int x = 0; x < w; x++) {
            const uint32_t n = cnt[x] * rows, *s = &sum[x * 3];
            px[(size_t)row * w + x] = 0xFF000000u | (s[0] + n / 2) / n << 16 | (s[1] + n / 2) / n << 8 | (s[2] + n / 2) / n;
        }
        sum.assign(w * 3, 0); row++; rows = 0;
    }
};

inline void paper(const Tables& t, uint8_t* o, int w, int y, int in0, int in1) {   // in0..in1: the shaded edge round the picture
    const int8_t* n = t.grain + (y * 7 % G) * G;
    for (int x = 0; x < w; x++) {
        const int d = (x >= in0 && x < in1) ? 26 : 0;
        for (int k = 0; k < 3; k++) *o++ = clamp8((PAPER[k] - d) * 256 + n[(x * 5 + y) % G] * 8);
    }
}

struct Work {                                        // everything shared by the threads; lives outside any setjmp frame
    jpeg_decompress_struct in; jpeg_compress_struct out; Err err[2]; FILE* f[2];
    const Tables* t; int style, w, h, x0, y0, L, W, edge; bool soft;    // soft: off for the small print, which is soft enough already
    std::vector<uint8_t> scan, ring, lines; std::vector<uint16_t> ax; std::vector<int> vig; Glow g; Bands bands[MAKERS];
    pthread_mutex_t lock; pthread_cond_t moved; bool stop; int have, next, written; bool ready[OUT / STEP];
    Work() : stop(false), have(0), next(0), written(0) {
        memset(&in, 0, sizeof in); memset(&out, 0, sizeof out); f[0] = f[1] = NULL; memset(ready, 0, sizeof ready);
        pthread_mutex_init(&lock, NULL); pthread_cond_init(&moved, NULL);
    }
    ~Work() { pthread_mutex_destroy(&lock); pthread_cond_destroy(&moved); }
    void give_up() { pthread_mutex_lock(&lock); stop = true; pthread_cond_broadcast(&moved); pthread_mutex_unlock(&lock); }
};

inline void* reader(void* p) {                       // photo -> softened rows and glow
    Work& m = *(Work*)p; jmp_buf jump; m.err[0].jump = &jump;
    if (setjmp(jump)) { m.give_up(); return NULL; }
    JSAMPROW in = &m.scan[0];
    for (int have = 0; have < m.h; ) {
        const int to = have + STEP < m.h ? have + STEP : m.h;
        pthread_mutex_lock(&m.lock);
        while (!m.stop && to > m.written - SOFT + RING) pthread_cond_wait(&m.moved, &m.lock);
        const bool stop = m.stop; pthread_mutex_unlock(&m.lock);
        if (stop) return NULL;
        for (; have < to; have++) {
            while ((int)m.in.output_scanline <= m.y0 + have) if (!jpeg_read_scanlines(&m.in, &in, 1)) longjmp(jump, 1);
            m.g.add(*m.t, in + m.x0 * 3, have);
            uint8_t* row = &m.ring[(size_t)(have % RING) * m.w * 3];
            if (m.soft) soften(in + m.x0 * 3, row, m.w); else memcpy(row, in + m.x0 * 3, m.w * 3);
        }
        pthread_mutex_lock(&m.lock); m.have = have; pthread_cond_broadcast(&m.moved); pthread_mutex_unlock(&m.lock);
    }
    return NULL;
}

inline void picture_row(Work& m, Bands& band, int y, int top, uint8_t* out) {
    const Tables& t = *m.t; const Style& s = STYLES[m.style]; const uint8_t* lut = POLAROID_LUT[m.style]; const int w = m.w, h = m.h;
    const int amp = (int)(s.grain * 256 / 28 + .5), edge = m.edge;
    paper(t, out, m.W, y + top, m.L - edge, m.L + w + edge);
    const uint8_t* r[9];
    for (int i = 0; i < 9; i++) { int q = y + i - SOFT; q = q < 0 ? 0 : q >= h ? h - 1 : q; r[i] = &m.ring[(size_t)(q % RING) * w * 3]; }
    m.g.line(y, band);
    const double q = 2.0 * y / (h - 1) - 1; const int ay = (int)(512 * q * q);
    // Shift the grain sideways every 256 rows so its repeat does not show.
    const int8_t* gr = t.grain + (y % G) * G; const int gx = (y / G) * 97; uint8_t* o = out + m.L * 3;
    for (int x = 0; x < w; x++, o += 3) {
        const int v = m.vig[m.ax[x] + ay], f = m.g.fx[x]; const int32_t* a = &band.line[m.g.ix[x]]; int p[3];
        for (int k = 0; k < 3; k++) {
            int l = t.lin[(m.soft ? tri(r, x * 3 + k) : 25 * r[4][x * 3 + k]) >> 2] + ((a[k] * (32 - f) + a[k+3] * f) >> 5);
            l = (l * v) >> 14; p[k] = t.pos[l > 4095 ? 4095 : l];
        }
        look(lut, p[0], p[1], p[2], gr[(x + gx) % G] * amp, o);
    }
}

struct Maker { Work* m; int id, top; };
inline void* maker(void* p) {                        // softened rows -> finished rows, eight at a time
    Work& m = *((Maker*)p)->m; Bands& band = m.bands[((Maker*)p)->id]; const int top = ((Maker*)p)->top;
    for (;;) {
        pthread_mutex_lock(&m.lock);
        while (!m.stop && m.next < m.h && m.next >= m.written + OUT) pthread_cond_wait(&m.moved, &m.lock);
        const int y0 = m.next, y1 = y0 + STEP < m.h ? y0 + STEP : m.h, need = y1 - 1 + LOOK < m.h ? y1 - 1 + LOOK : m.h;
        m.next = y0 + STEP;
        while (!m.stop && y0 < m.h && m.have < need) pthread_cond_wait(&m.moved, &m.lock);
        const bool stop = m.stop || y0 >= m.h; pthread_mutex_unlock(&m.lock);
        if (stop) return NULL;
        for (int y = y0; y < y1; y++) picture_row(m, band, y, top, &m.lines[(size_t)(y % OUT) * m.W * 3]);
        pthread_mutex_lock(&m.lock); m.ready[y0 % OUT / STEP] = true; pthread_cond_broadcast(&m.moved); pthread_mutex_unlock(&m.lock);
    }
}

// Runs in the caller's thread. jump: where to go if the photo or the card gives trouble.
inline bool print(Work& m, const Head& hd, bool from_preview, int quality, int target, Small* small, jmp_buf& jump) {
    jpeg_decompress_struct* d = &m.in; jpeg_compress_struct* c = &m.out; const Style& s = STYLES[m.style]; const Tables& t = *m.t;
    jpeg_create_decompress(d); jpeg_stdio_src(d, m.f[0]); if (!from_preview) jpeg_save_markers(d, JPEG_APP0 + 1, 0xFFFF);
    jpeg_read_header(d, TRUE);
    Exif ex; jpeg_saved_marker_ptr mark = d->marker_list;
    while (mark && !ex.open(mark->data, mark->data_length)) mark = mark->next;
    const int turn = hd.turn; const bool side = turn == 6 || turn == 8;   // camera held upright: the print is built lying on its side
    // Decode straight to about the size wanted, so nothing has to be resized.
    d->scale_denom = 8; d->scale_num = 1;
    while (d->scale_num < 8 && (int)(d->image_height * d->scale_num / 8) < target) d->scale_num++;
    d->out_color_space = JCS_RGB; d->dct_method = JDCT_IFAST; d->do_fancy_upsampling = FALSE;
    jpeg_start_decompress(d);
    const int sw = d->output_width, sh = d->output_height;
    int w, h;                                        // the picture is 1000 wide and 1025 tall once upright
    if (side) { h = sh; w = h * 1025 / 1000; if (w > sw) { w = sw; h = w * 1000 / 1025; } }
    else      { h = sh; w = h * 1000 / 1025; if (w > sw) { w = sw; h = w * 1025 / 1000; } }
    if (w < 64 || h < 64) longjmp(jump, 1);
    const double unit = (side ? h : w) / 1000.0;
    const int S = (int)(74 * unit), T = (int)(78 * unit), B = (int)(285 * unit), edge = (int)(3 * unit);
    const int L = turn == 6 ? T : turn == 8 ? B : S, R = turn == 6 ? B : turn == 8 ? T : S;
    const int top = side ? S : turn == 3 ? B : T, bottom = side ? S : turn == 3 ? T : B;
    const int W = L + w + R, H = top + h + bottom;
    m.w = w; m.h = h; m.x0 = (sw - w) / 2; m.y0 = (sh - h) / 2; m.L = L; m.W = W;

    m.scan.resize(sw * 3); m.ring.resize((size_t)RING * w * 3); m.lines.resize((size_t)OUT * W * 3); m.ax.resize(w); m.vig.resize(1026);
    m.edge = edge;
    m.g.init(w, h, unit, s.bloom); if (small) small->begin(W, H);
    for (int i = 0; i < MAKERS; i++) {
        Bands& b = m.bands[i]; b.row[0] = b.row[1] = -1; b.band[0].resize(m.g.mc * 3); b.band[1] = b.band[0]; b.line = b.band[0]; b.acc.resize(m.g.mc * 3);
    }
    for (int x = 0; x < w; x++) { double q = 2.0 * x / (w - 1) - 1; m.ax[x] = (uint16_t)(512 * q * q); }
    for (int i = 0; i < 1026; i++) m.vig[i] = (int)(4096 * (1 - s.vignette * pow(i / 1024.0, 1.3)) + .5);

    if (m.f[1]) {
        jpeg_create_compress(c); jpeg_stdio_dest(c, m.f[1]);
        c->image_width = W; c->image_height = H; c->input_components = 3; c->in_color_space = JCS_RGB;
        jpeg_set_defaults(c); jpeg_set_quality(c, quality, TRUE); c->dct_method = JDCT_IFAST; jpeg_start_compress(c, TRUE);
        if (mark) { ex.resized(W, H); jpeg_write_marker(c, JPEG_APP0 + 1, mark->data, mark->data_length); }
    }
    std::vector<uint8_t> blank(W * 3);
    pthread_t id[1 + MAKERS]; Maker job[MAKERS]; volatile int started = 0; volatile bool good = false;
    if (!pthread_create(&id[0], NULL, reader, &m)) {
        started = 1;
        for (int i = 0; i < MAKERS; i++) { job[i].m = &m; job[i].id = i; job[i].top = top; if (pthread_create(&id[started], NULL, maker, &job[i])) break; started = started + 1; }
    }
    jmp_buf here;
    if (started < 2) m.give_up();                    // one maker is enough
    else if (!setjmp(here)) {
        m.err[1].jump = &here;
        for (int Y = 0; Y < H; Y++) {
            const int y = Y - top; JSAMPROW out;
            if (y >= 0 && y < h) {
                if (y % STEP == 0) {                 // the rows before this one are done with
                    pthread_mutex_lock(&m.lock);
                    if (y) { m.written = y; m.ready[(y - STEP) % OUT / STEP] = false; pthread_cond_broadcast(&m.moved); }
                    while (!m.stop && !m.ready[y % OUT / STEP]) pthread_cond_wait(&m.moved, &m.lock);
                    const bool stop = m.stop; pthread_mutex_unlock(&m.lock);
                    if (stop) break;
                }
                out = &m.lines[(size_t)(y % OUT) * W * 3];
            } else {
                const bool shade = y >= -edge && y < h + edge; out = &blank[0];
                paper(t, out, W, Y, shade ? L - edge : 0, shade ? L + w + edge : 0);
            }
            if (small) small->add(out, Y, W, H);
            if (m.f[1]) jpeg_write_scanlines(c, &out, 1);
            if (Y == H - 1) { if (m.f[1]) jpeg_finish_compress(c); good = true; }
        }
    }
    if (!good) m.give_up();
    for (int i = 0; i < started; i++) pthread_join(id[i], NULL);
    m.err[0].jump = m.err[1].jump = &jump;
    return good;
}

// style: 0 Classic, 1 Modern. to: the print's file, or NULL for a small picture only. Returns true only when everything
// worked; removes a partial file. With quick, starts from the preview inside the photo when there is one.
inline bool make(const char* from, const char* to, int style, int quality, bool quick, Small* small) {
    static const Tables t;
    if (style < 0 || style > 1) return false;
    Work* volatile work = NULL; volatile bool ok = false; jmp_buf jump;
    try {
        work = new Work; Work& m = *work; m.t = &t; m.style = style; m.soft = !quick;
        for (int i = 0; i < 2; i++) {
            j_common_ptr c = i ? (j_common_ptr)&m.out : (j_common_ptr)&m.in;
            c->err = jpeg_std_error(&m.err[i].pub);
            m.err[i].pub.error_exit = fail; m.err[i].pub.output_message = quiet; m.err[i].jump = &jump;
        }
        m.f[0] = fopen(from, "rb"); if (m.f[0] && to) m.f[1] = fopen(to, "wb");
        if (m.f[0] && (m.f[1] || !to)) {
            Head hd = look_at(m.f[0]);
            // The preview is 3:2. In the other shapes it may carry black bars, so use the photo itself.
            const bool pre = quick && hd.preview && abs(hd.w * 2 - hd.h * 3) < hd.h / 20;
            if (!fseek(m.f[0], pre ? hd.preview : 0, SEEK_SET) && !setjmp(jump)) {
                ok = print(m, hd, pre, quality, quick ? 500 : 1900, small, jump) && !m.err[0].pub.num_warnings;
            }
        }
    } catch (...) { ok = false; }                    // out of memory
    if (!work) return false;
    jpeg_destroy_decompress(&work->in); jpeg_destroy_compress(&work->out);
    const bool opened = work->f[1] != NULL;
    if (work->f[0]) fclose(work->f[0]);
    if (work->f[1] && fclose(work->f[1]) != 0) ok = false;
    delete work;
    if (opened && !ok) remove(to);
    return ok;
}

// The camera's app screen has only 16 levels of each colour, which turns soft shading into rings. This mixes neighbouring
// levels in fine dots instead (Floyd-Steinberg, back and forth). Colours come out as exact screen levels, k * 17.
inline void dither(uint32_t* px, int w, int h) {
    std::vector<int> now((w + 2) * 3, 0), below((w + 2) * 3, 0);      // error carried over, in 1/16 levels
    for (int y = 0; y < h; y++, px += w) {
        const int s = y & 1 ? -1 : 1;
        for (int i = 0, x = s > 0 ? 0 : w - 1; i < w; i++, x += s) {
            uint32_t o = 0xFF000000u;
            for (int k = 0; k < 3; k++) {
                const int sh = 16 - 8 * k, at = (x + 1) * 3 + k, v = (int)(px[x] >> sh & 255) * 16 + now[at];
                int q = (v + 136) / 272; q = v < 0 ? 0 : q > 15 ? 15 : q;
                const int e = v - q * 272; o |= (uint32_t)(q * 17) << sh;
                now[at + 3 * s] += e * 7 / 16; below[at - 3 * s] += e * 3 / 16; below[at] += e * 5 / 16; below[at + 3 * s] += e / 16;
            }
            px[x] = o;
        }
        now.swap(below); std::fill(below.begin(), below.end(), 0);
    }
}
}  // namespace polaroid
