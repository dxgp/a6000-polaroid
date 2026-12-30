"""usage: engine.py PHOTO.jpg OLD_ENGINE WORKDIR   Builds the engine for this Mac with memory and thread checkers and tries it on many photos."""
import io, os, struct, subprocess, sys, concurrent.futures as cf
import numpy as np
from PIL import Image, ImageFilter
photo, old, T = sys.argv[1:4]; H = os.path.dirname(os.path.abspath(__file__)); os.makedirs(T, exist_ok=True)
J = subprocess.run(["brew", "--prefix", "jpeg-turbo"], capture_output=True, text=True).stdout.strip()
def build(name, *f): subprocess.run(["clang++", "-std=c++11", "-w", "-I" + J + "/include", *f, H + "/engine.cpp", J + "/lib/libjpeg.a", "-o", T + "/" + name], check=True)
with cf.ThreadPoolExecutor(3) as p: list(p.map(lambda a: build(*a), [("fast", "-O2"), ("mem", "-O1", "-g", "-fsanitize=address,undefined", "-fno-sanitize-recover"), ("thr", "-O1", "-g", "-fsanitize=thread")]))
env = dict(os.environ, JSIMD_FORCENONE="1")
def run(b, *a):
    try: r = subprocess.run([T + "/" + b if b != "old" else old, *map(str, a)], capture_output=True, text=True, env=env, timeout=50)
    except subprocess.TimeoutExpired: return 99, "HUNG"
    return r.returncode, (r.stdout + r.stderr)[-600:]
im = Image.open(photo).convert("RGB"); sony = im.resize((3000, 2000), 1)
def exif(turn): 
    e = struct.pack("<2sHIH", b"II", 42, 8, 1) + struct.pack("<HHIHH", 0x112, 3, 1, turn, 0) + struct.pack("<I", 0)
    return b"Exif\0\0" + e
def jpg(i, turn=1, q=90): b = io.BytesIO(); i.save(b, "JPEG", quality=q, exif=exif(turn)); d = b.getvalue(); return d[:2] + d[4 + struct.unpack(">H", d[4:6])[0]:] if d[2:4] == b"\xff\xe0" else d
def with_preview(main, pre, lie=0):
    """Sony's layout: an MPF block after the EXIF block, the preview after the main picture."""
    n = struct.unpack(">H", main[4:6])[0]; assert main[2:4] == b"\xff\xe1"; at = 4 + n
    body = lambda off: b"MPF\0" + struct.pack(">2sHIH", b"MM", 42, 8, 1) + struct.pack(">HHII", 0xB002, 7, 32, 26) + struct.pack(">I", 0) + struct.pack(">IIIHH", 0x030000, len(main), 0, 0, 0) + struct.pack(">IIIHH", 0x010002, len(pre), off, 0, 0)
    size = len(body(0)) + 4; off = len(main) + size - (at + 8) + lie
    b = body(off); return main[:at] + b"\xff\xe2" + struct.pack(">H", len(b) + 2) + b + main[at:] + pre
def put(n, d): open(T + "/" + n, "wb").write(d); return T + "/" + n
fail = 0
def ok(c, t, x=""):
    global fail; print("pass " if c else "FAIL ", t, "" if c else x); fail |= not c
pre = jpg(im.resize((1616, 1080), 1)); red = jpg(Image.new("RGB", (1616, 1080), (200, 30, 30)))
F = {("t%d" % t): put("t%d.jpg" % t, jpg(sony, t)) for t in (1, 3, 6, 8)}
F["wide"] = put("wide.jpg", jpg(sony.crop((0, 156, 3000, 1844)))); F["tall"] = put("tall.jpg", jpg(sony.crop((1000, 0, 1500, 2000)))); F["tiny"] = put("tiny.jpg", jpg(sony.resize((90, 70))))
main = jpg(sony); F["mpf"] = put("mpf.jpg", with_preview(main, pre)); F["red"] = put("red.jpg", with_preview(main, red)); F["wide_red"] = put("wide_red.jpg", with_preview(open(F["wide"], "rb").read(), red))
F["lie"] = put("lie.jpg", with_preview(main, pre, 5000)); F["far"] = put("far.jpg", with_preview(main, pre, 1 << 29))
bad = {"cut": main[:len(main) // 2], "head": main[:300], "empty": b"", "junk": os.urandom(50000), "holes": main[:60000] + os.urandom(40000) + main[100000:], "mpfcut": with_preview(main, pre)[:-len(pre) // 2]}
B = {k: put("bad_%s.jpg" % k, v) for k, v in bad.items()}
jobs = {}
with cf.ThreadPoolExecutor(4) as p:
    for k in ("t1", "t3", "t6", "t8", "wide", "tall", "mpf"):
        for s in (0, 1): jobs["same", k, s] = p.submit(lambda k=k, s=s: (run("old", F[k], T + "/o_%s%d.jpg" % (k, s), s), run("mem", F[k], T + "/n_%s%d.jpg" % (k, s), s, 0)))
    for k in ("t1", "t6"): jobs["thr", k] = p.submit(run, "thr", F[k], T + "/thr_%s.jpg" % k, 0, 0, T + "/thr_%s.ppm" % k)
    jobs["thr", "quick"] = p.submit(run, "thr", F["mpf"], "-", 1, 1, T + "/thrq.ppm")
    for k in list(F): jobs["quick", k] = p.submit(run, "mem", F[k], "-", 0, 1, T + "/q_%s.ppm" % k)
    for k in B: jobs["bad", k] = p.submit(lambda k=k: (run("mem", B[k], T + "/b_%s.jpg" % k, 0, 0), run("mem", B[k], "-", 0, 1, T + "/bq_%s.ppm" % k), run("thr", B[k], T + "/bt_%s.jpg" % k, 0, 0)))
    jobs["many"] = p.submit(lambda: [run("fast", F["t1"], T + "/many%d.jpg" % (i % 2), 0, 0)[0] for i in range(25)] + [run("fast", F["mpf"], "-", 0, 1, T + "/manyq.ppm")[0] for i in range(60)])
R = {k: v.result() for k, v in jobs.items()}
same = lambda a, b: open(T + "/" + a, "rb").read() == open(T + "/" + b, "rb").read()
for k, r in R.items():
    if k[0] == "same": ok(r[0][0] == 0 and r[1][0] == 0 and same("o_%s%d.jpg" % k[1:], "n_%s%d.jpg" % k[1:]), "full print, %s, style %d: identical to the approved engine" % k[1:], r)
    if k[0] == "thr": ok(r[0] == 0 and "WARNING" not in r[1], "thread checker clean: " + k[1], r)
load = lambda n: np.asarray(Image.open(T + "/" + n)).astype(float)
for k in F:
    c, m = R["quick", k]; ok(c == 0, "screen print: " + k, m)
q = load("q_mpf.ppm"); h, w = q.shape[:2]
full = np.asarray(Image.open(T + "/n_mpf0.jpg").resize((w, h), Image.BOX)).astype(float)
blur = lambda a: np.asarray(Image.fromarray(a.clip(0, 255).astype("uint8")).filter(ImageFilter.GaussianBlur(1))).astype(float)      # grain differs, colours must not
ok(abs(blur(q) - blur(full)).mean() < 2 and abs((q - full).mean((0, 1))).max() < 2, "screen print looks like the saved print (average difference %.1f of 255, grain aside)" % abs(blur(q) - blur(full)).mean())
ok(abs(w * 4 / 3 / h - 1148 / 1388) < .01, "screen print has the right shape (%d x %d dots)" % (w, h))
mid = load("q_red.ppm")[150:250, 150:230].mean((0, 1)); ok(mid[0] > 2 * mid[2], "uses the preview inside the photo")
mid = load("q_wide_red.ppm"); ok(abs(mid - load("q_wide.ppm")).mean() < 1, "ignores it for 16:9 photos")
ok(abs(load("q_lie.ppm") - load("q_t1.ppm")).mean() < 1 and abs(load("q_far.ppm") - load("q_t1.ppm")).mean() < 1, "wrong preview position: uses the photo itself")
for k in B:
    a, b, c = R["bad", k]; left = os.path.exists(T + "/b_%s.jpg" % k); need = k != "mpfcut"
    ok(a[0] in ((1,) if need else (0,)) and left != need and b[0] in (0, 1) and (b[0] == 1) and c[0] in (0, 1) and "WARNING" not in c[1] and "Sanitizer" not in a[1] + b[1], "damaged photo (%s): %s" % (k, "refused, nothing left behind" if need else "full print fine, screen print skipped"), (a, b, c))
ok(not any(R["many"]), "85 prints in a row, no hang")
sys.exit(fail)
