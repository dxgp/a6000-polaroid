#include "../native/polaroid.h"
int main() {   // every flat grey, and odd sizes: the average must survive, the levels must be exact
    double worst = 0; for (int g = 0; g < 256; g++) { std::vector<uint32_t> p(101 * 99, 0xFF000000u | g << 16 | (255 - g) << 8 | 128); polaroid::dither(&p[0], 101, 99); double r = 0, q = 0, b = 0; for (uint32_t v : p) { if ((v >> 16 & 255) % 17 || (v & 255) % 17 || v >> 24 != 255) return 1; r += v >> 16 & 255; q += v >> 8 & 255; b += v & 255; } double n = p.size(); worst = fmax(worst, fmax(fabs(r / n - g), fmax(fabs(q / n - 255 + g), fabs(b / n - 128)))); }
    uint32_t one = 0xFF123456; polaroid::dither(&one, 1, 1); std::vector<uint32_t> t(7, 0xFF808080); polaroid::dither(&t[0], 7, 1); polaroid::dither(&t[0], 1, 7);
    printf("%s  dithering keeps every average within %.2f of 255\n", worst < 1 ? "pass" : "FAIL", worst); return worst >= 1; }
