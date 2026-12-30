"""Fails if the library has NEON, registers d16 to d31, or hardware division: the a6000 has none of them."""
import re, sys
bad, fn, seen = [], "", 0
for l in open(sys.argv[1]):
    m = re.match(r"[0-9a-f]+ <(.*)>:", l)
    if m: fn = m.group(1); continue
    seen += 1
    if "\tfffc 4778" in l or "\tffff 4778" in l: continue            # two halves of the jump table, not an instruction
    # the C++ runtime's helpers for processors that do have these registers; only reached with frames saved by them
    if re.match(r"_*gnu_Unwind_(Save|Restore)_(VFP_D_16_to_31|WMM)", fn): continue
    if re.search(r"\bq\d{1,2}\b|\bd(1[6-9]|2\d|3[01])\b|\b[su]div\b", l): bad.append((fn, l.strip()))
print("%d unsupported instructions in %d" % (len(bad), seen))
for b in bad[:8]: print(*b)
sys.exit(bool(bad) or seen < 1000)
