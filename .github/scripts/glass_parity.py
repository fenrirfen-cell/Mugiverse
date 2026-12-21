#!/usr/bin/env python3
"""Fails if Cinema's MugiGlass and the Library's MugiReadGlass tokens differ.

Both files keep their material between GLASS-TOKENS-BEGIN / GLASS-TOKENS-END; this compares the
token names and every colour stop, in order. Run from the repo root.
"""
import re, sys

A = "composeApp/src/commonMain/kotlin/com/nuvio/app/mugi/MugiVerseDesign.kt"
B = "tsundoku/app/src/main/java/eu/kanade/presentation/components/MugiReadClearWater.kt"

def tokens(path):
    s = open(path, encoding="utf-8").read()
    m = re.search(r"GLASS-TOKENS-BEGIN(.*?)GLASS-TOKENS-END", s, re.S)
    if not m:
        sys.exit(f"glass parity: no token block in {path}")
    out = {}
    for name, body in re.findall(r"val (\w+)[^=]*=\s*(.*?)(?=\n\s*(?:/\*\*|val |//))", m.group(1) + "\n    // end", re.S):
        out[name] = re.findall(r"([0-9.]+f) to Color\((0x[0-9A-Fa-f]{8})\)|Color\((0x[0-9A-Fa-f]{8})\)", body)
    return out

a, b = tokens(A), tokens(B)
# Owner Dec 18: Cinema (amethyst) and the Library (navy) now have their own colours, so only the token names
# and the number of colour stops must still match (the same glass recipe, each side's own tint).
a = {k: len(v) for k, v in a.items()}
b = {k: len(v) for k, v in b.items()}
if a != b:
    for k in sorted(set(a) | set(b)):
        if a.get(k) != b.get(k):
            print(f"glass parity mismatch: {k}\n  Cinema : {a.get(k)}\n  Library: {b.get(k)}")
    sys.exit(1)
print(f"glass parity ok ({len(a)} tokens)")
