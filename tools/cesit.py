#!/usr/bin/env python3
"""Sık kullanılan cümlelerin başka söyleyişlerini pokapu.json'a yazar.

hikayeler/cesit*.txt dosyalarında "# = AD" satırı, altındaki "> ..." cümlelerinin hangi sesin
başka söyleyişi olduğunu gösterir. Uygulama (3.7+) her çalışta bunlardan birini rastgele seçer.

  python3 tools/hikaye.py hikayeler/cesit1.txt --sadece-ses   # seslendir
  python3 tools/cesit.py                                      # pokapu.json'a bağla
  python3 tools/icerik.py --surum
"""
import glob, json, os, re

KOK = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
yol = os.path.join(KOK, "pokapu.json")
d = json.load(open(yol, encoding="utf-8"))
alt, metin = {}, {x["f"]: x["t"] for x in d["texts"]}
for p in sorted(glob.glob(os.path.join(KOK, "hikayeler", "cesit*.txt"))):
    kim, hedef, n = None, None, 0
    for l in open(p, encoding="utf-8"):
        if l.startswith("id:"): kim = l[3:].strip()
        elif l.startswith("# = "): hedef = l[4:].strip()
        elif l.startswith("> "):
            n += 1
            ad = f"hk_{kim}_{n:02d}"
            alt.setdefault(hedef, []).append(ad)
            metin[ad] = re.sub(r"\s+", " ", re.sub(r"\{[^}]*\}", "", l[2:])).strip()
d["alt"] = alt
d["texts"] = [{"f": f, "t": t} for f, t in metin.items()]
open(yol, "w", encoding="utf-8").write(json.dumps(d, ensure_ascii=False, indent=1) + "\n")
print(len(alt), "cümleye", sum(map(len, alt.values())), "yeni söyleyiş")
