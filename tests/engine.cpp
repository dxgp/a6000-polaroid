// photo out|- style quick(0/1) [small.ppm]
#include "../native/polaroid.h"
#include <chrono>
int main(int n, char** v) {
    auto t = std::chrono::steady_clock::now(); polaroid::Small s; s.maxW = 640; s.maxH = 440; s.par = 4 / 3.; bool to = strcmp(v[2], "-");
    bool ok = polaroid::make(v[1], to ? v[2] : NULL, atoi(v[3]), 95, atoi(v[4]), n > 5 ? &s : NULL);
    double ms = std::chrono::duration<double>(std::chrono::steady_clock::now() - t).count() * 1000;
    if (ok && n > 5) { FILE* f = fopen(v[5], "wb"); fprintf(f, "P6 %d %d 255\n", s.w, s.h); for (uint32_t p : s.px) { fputc(p >> 16, f); fputc(p >> 8, f); fputc(p, f); } fclose(f); }
    printf("%s %.0f ms\n", ok ? "ok" : "failed", ms); return !ok;
}
