"""Builds the generated parts of the promo site (site/) from the pipeline's data.

    python scripts/build_site.py

- site/logos/<id>.webp|svg  every school's logo (raster ones converted to WebP)
- site/skola/<id>/index.html  one page per school: timetable of any class (live from the public API), bell times,
  classes, canteen. These pages are what people search for ("rozvrh ZŠ SNP", "suplování Kyberna").
- the school list in site/index.html (between the SCHOOLS markers) and its ItemList JSON-LD
- site/sitemap.xml, site/robots.txt, site/llms.txt (a plain summary for AI assistants)

Run again after the pipeline changes the catalog (new school, new classes). Timetables themselves are not baked in:
the school pages load them from the Worker, so the pages stay current without a rebuild.
"""
from __future__ import annotations

import datetime as dt
import html
import json
import re
import shutil
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
SITE = ROOT / "site"
BASE = "https://oondraa.github.io/OpenStudent/"
API = "https://openstudent.opensisakhk.workers.dev"
APP = API + "/"
REPO = "https://github.com/oondraa/OpenStudent"
TODAY = dt.date.today().isoformat()

SYSTEM = {"bakalari": "Bakaláři", "edupage": "EduPage", "kybernais": "KybernaIS", "?": ""}
LEVEL_LONG = {"SŠ": "střední škola", "ZŠ": "základní škola"}
PLACE = {"jidelna-hradecka": "Jídelna Hradecká", "futurum": "OC Futurum", "aupark": "Aupark", "atrium": "OC Atrium"}

e = html.escape


def load():
    listing = json.loads((ROOT / "pipeline/out/app/schools.json").read_text(encoding="utf-8"))
    listing = listing["schools"] if isinstance(listing, dict) else listing
    catalog = {s["id"]: s for s in json.loads((ROOT / "pipeline/data/schools.json").read_text(encoding="utf-8"))}
    register = json.loads((ROOT / "pipeline/data/schools_hk_register.json").read_text(encoding="utf-8"))
    streets = {}
    for r in register:
        if r.get("mista") and r["redIzo"] not in streets and r["druh"] not in ("jídelna", "výdejna"):
            streets[r["redIzo"]] = r["mista"][0]
    out = []
    for s in listing:
        c = catalog.get(s["id"], {})
        url = c.get("url")
        url = url[0] if isinstance(url, list) else url
        out.append({**s, "street": streets.get(c.get("redIzo")), "source_url": url if c.get("public") else None,
                    "canteen_source": c.get("canteen_source"), "students": c.get("students_est")})
    # Schools with a timetable first, high schools before primary, then by name.
    out.sort(key=lambda s: (not s["supported"], s["level"] != "SŠ", s["nick"] or s["name"]))
    return out


# ---------- logos ----------

def logos(schools):
    src = ROOT / "pipeline/web/logos"
    dst = SITE / "logos"
    dst.mkdir(exist_ok=True)
    for f in dst.iterdir():
        f.unlink()
    found = {}
    for s in schools:
        f = next((p for p in src.glob(f"{s['id']}.*") if p.suffix.lower() in (".svg", ".png", ".jpg", ".jpeg", ".gif", ".webp")), None)
        if not f:
            continue
        if f.suffix.lower() == ".svg":
            shutil.copyfile(f, dst / f.name)
            found[s["id"]] = f.name
        else:
            im = Image.open(f)
            im = im.convert("RGBA") if im.mode in ("P", "LA", "RGBA") else im.convert("RGB")
            im.thumbnail((256, 256))
            im.save(dst / f"{s['id']}.webp", "WEBP", quality=88, method=6)
            found[s["id"]] = f"{s['id']}.webp"
    return found


def initials(s):
    return re.sub(r"[^A-ZÁČĎÉĚÍŇÓŘŠŤÚŮÝŽ]", "", s["nick"] or s["name"])[:4] or (s["nick"] or s["name"])[:2]


# ---------- school pages ----------

def school_ld(s, logo):
    kind = "HighSchool" if s["level"] == "SŠ" else "MiddleSchool"
    org = {
        "@type": kind, "@id": f"{BASE}skola/{s['id']}/#skola", "name": s["name"], "alternateName": s["nick"],
        "address": {"@type": "PostalAddress", "streetAddress": s["street"] or "", "addressLocality": "Hradec Králové", "addressCountry": "CZ"},
    }
    if s.get("lat"):
        org["geo"] = {"@type": "GeoCoordinates", "latitude": s["lat"], "longitude": s["lon"]}
    if logo:
        org["logo"] = f"{BASE}logos/{logo}"
    page = {
        "@type": "WebPage", "@id": f"{BASE}skola/{s['id']}/", "url": f"{BASE}skola/{s['id']}/", "inLanguage": "cs",
        "name": title(s), "description": description(s), "about": {"@id": org["@id"]},
        "isPartOf": {"@id": f"{BASE}#web"}, "dateModified": TODAY,
    }
    crumbs = {"@type": "BreadcrumbList", "itemListElement": [
        {"@type": "ListItem", "position": 1, "name": "OpenŠtudent", "item": BASE},
        {"@type": "ListItem", "position": 2, "name": "Školy v Hradci Králové", "item": f"{BASE}#skoly"},
        {"@type": "ListItem", "position": 3, "name": s["nick"], "item": f"{BASE}skola/{s['id']}/"},
    ]}
    faq = {"@type": "FAQPage", "mainEntity": [{"@type": "Question", "name": q, "acceptedAnswer": {"@type": "Answer", "text": a}} for q, a in questions(s)]}
    return json.dumps({"@context": "https://schema.org", "@graph": [org, page, crumbs, faq]}, ensure_ascii=False)


def first_period(p):
    """Bakaláři number an early lesson before 7:30 as the 0th (GBN 7:10, ZŠ SNP 7:00)."""
    h, m = map(int, p[0][0].split(":"))
    return 0 if len(p) > 1 and h * 60 + m < 7 * 60 + 30 else 1


def title(s):
    if s["supported"]:
        return f"Rozvrh hodin {s['nick']} Hradec Králové – suplování, zvonění, jídelna | OpenŠtudent"
    return f"{s['nick']} Hradec Králové – rozvrh, jídelna a zvonění | OpenŠtudent"


def description(s):
    if s["supported"]:
        n = len(s["classes"])
        return (f"Aktuální rozvrh hodin {s['nick']} v Hradci Králové pro všech {n} tříd se suplováním a odpadlými hodinami. "
                f"Zvonění, jídelna a notifikace o změnách v appce OpenŠtudent. Zdarma, bez školního účtu.")
    return f"{s['name']}: co umí OpenŠtudent pro tuhle hradeckou školu, kam se chodí na oběd a kdy přibude rozvrh."


def canteen_text(s):
    c = s.get("canteen")
    if not c:
        return None
    if c["id"] == "jidelna-hradecka":
        why = " (podle smlouvy školy v registru smluv)" if s.get("canteen_source") else ""
        return f"Žáci {s['nick']} chodí na obědy do Jídelny Hradecká (Hradecká 1219){why}."
    return f"{s['nick']} má vlastní školní jídelnu nebo výdejnu, na oběd se chodí přímo ve škole."


def questions(s):
    nick = s["nick"]
    qs = []
    if s["supported"]:
        qs.append((f"Kde najdu rozvrh hodin {nick}?",
                   f"Rozvrh všech tříd {nick} je na této stránce a v appce OpenŠtudent. Bere se z veřejného rozvrhu školy ({SYSTEM.get(s['system']) or 'web školy'}) a obnovuje se každou noc i ráno před vyučováním, včetně suplování a odpadlých hodin."))
        qs.append((f"Jak se dozvím o suplování na {nick}?",
                   f"V appce OpenŠtudent si vybereš {nick} a svoji třídu a zapneš notifikace. Když škola změní rozvrh tvé třídy, přijde ti upozornění do telefonu."))
        p = s.get("periods") or []
        if p:
            qs.append((f"Kdy zvoní na {nick}?",
                       "Zvonění podle rozvrhu školy: " + ", ".join(f"{i}. hodina {a}–{b}" for i, (a, b) in enumerate(p, start=first_period(p))) + "."))
    else:
        qs.append((f"Umí OpenŠtudent rozvrh {nick}?",
                   f"Zatím ne: {nick} nezveřejňuje rozvrh bez přihlášení a OpenŠtudent se do školních systémů nepřihlašuje. Jakmile škola veřejný rozvrh zapne, přibude."))
    ct = canteen_text(s)
    if ct:
        qs.append((f"Kam chodí žáci {nick} na oběd?", ct))
    qs.append((f"Je OpenŠtudent oficiální aplikace {nick}?",
               "Ne. Je to neoficiální studentská aplikace pro všechny školy v Hradci Králové, zdarma a bez reklam. Nepotřebuje školní účet ani heslo, bere jen veřejná data."))
    return qs


def period_rows(s):
    p = s.get("periods") or []
    if not p:
        return ""
    rows = "".join(f"<tr><th scope=\"row\">{i}.</th><td>{a}–{b}</td></tr>" for i, (a, b) in enumerate(p, start=first_period(p)))
    return f'<table class="bells"><caption class="sr">Zvonění {e(s["nick"])}</caption><tbody>{rows}</tbody></table>'


def walk_rows(s):
    w = s.get("walk") or {}
    # The walk to Jídelna Hradecká only matters to schools that eat there.
    eats_there = (s.get("canteen") or {}).get("id") == "jidelna-hradecka"
    items = [(PLACE[k], v) for k, v in sorted(w.items(), key=lambda kv: kv[1]) if k in PLACE and (k != "jidelna-hradecka" or eats_there)]
    if not items:
        return ""
    return "<ul class=\"walk\">" + "".join(f"<li><b>{e(n)}</b><span>{round(m)} min pěšky</span></li>" for n, m in items) + "</ul>"


def page(s, logo, others):
    nick, sid = e(s["nick"]), s["id"]
    logo_html = (f'<span class="logo{" dark" if sid == "kyberna" else ""}"><img src="../../logos/{e(logo)}" alt="Logo {nick}" width="96" height="72" /></span>'
                 if logo else f'<span class="logo txt" aria-hidden="true">{e(initials(s))}</span>')
    system = SYSTEM.get(s["system"], "")
    facts = [LEVEL_LONG[s["level"]] + (" (2. stupeň)" if s["level"] == "ZŠ" else ""), "Hradec Králové"]
    if s.get("street"):
        facts.insert(1, s["street"])
    if system:
        facts.append(f"rozvrh z {system}" if system != "Bakaláři" else "rozvrh z Bakalářů")
    classes = s.get("classes") or []
    if s["supported"]:
        cls_buttons = "".join(f'<button type="button" class="cls" data-class="{e(c)}">{e(c)}</button>' for c in classes)
        timetable = f'''
      <section class="card" id="rozvrh" aria-labelledby="h-rozvrh">
        <h2 id="h-rozvrh">Rozvrh hodin {nick}</h2>
        <p class="muted">Vyber třídu. Rozvrh je aktuální, se suplováním a odpadlými hodinami, z veřejného rozvrhu školy.</p>
        <div class="classes" role="group" aria-label="Třídy">{cls_buttons}</div>
        <div class="week-nav" hidden><button type="button" class="wk" data-step="-1" aria-label="Předchozí týden">‹</button><span class="wk-label"></span><button type="button" class="wk" data-step="1" aria-label="Další týden">›</button></div>
        <div id="tt" class="tt" aria-live="polite"><p class="muted">Vyber třídu a rozvrh se ukáže tady.</p></div>
        <p class="app-cta"><a class="cta" href="{APP}">Mít rozvrh v telefonu s notifikacemi</a></p>
      </section>'''
    else:
        timetable = f'''
      <section class="card" id="rozvrh" aria-labelledby="h-rozvrh">
        <h2 id="h-rozvrh">Rozvrh {nick} zatím není</h2>
        <p>{nick} nezveřejňuje rozvrh bez přihlášení. OpenŠtudent se do školních systémů za nikoho nepřihlašuje, takže rozvrh zatím neumí. Jakmile škola veřejný rozvrh zapne, objeví se tady i v appce.</p>
      </section>'''
    bells = period_rows(s)
    bells_html = f'''
      <section class="card" aria-labelledby="h-zvoneni">
        <h2 id="h-zvoneni">Zvonění</h2>
        {bells}
      </section>''' if bells and s["supported"] else ""
    ct = canteen_text(s)
    lunch_html = f'''
      <section class="card" aria-labelledby="h-obed">
        <h2 id="h-obed">Oběd a okolí</h2>
        {f"<p>{e(ct)}</p>" if ct else "<p>Kam se odsud chodí na oběd, zatím nevíme. V appce na to odpovíš a ukážeme správnou jídelnu.</p>"}
        {walk_rows(s)}
      </section>'''
    faq_html = "".join(f"<details><summary>{e(q)}</summary><p>{e(a)}</p></details>" for q, a in questions(s))
    related = "".join(
        f'<li><a href="../{o["id"]}/">{e(o["nick"])}</a></li>' for o in others
    )
    source = (f'<p class="muted small">Zdroj: <a href="{e(s["source_url"])}" rel="nofollow noopener" target="_blank">veřejný rozvrh školy</a>. '
              f'OpenŠtudent je neoficiální, se školou není spojený.</p>') if s.get("source_url") else '<p class="muted small">OpenŠtudent je neoficiální, se školou není spojený.</p>'
    return f'''<!doctype html>
<html lang="cs">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1" />
<title>{e(title(s))}</title>
<meta name="description" content="{e(description(s))}" />
<link rel="canonical" href="{BASE}skola/{sid}/" />
<meta name="theme-color" content="#5c9c74" media="(prefers-color-scheme: light)" />
<meta name="theme-color" content="#1c2621" media="(prefers-color-scheme: dark)" />
<meta property="og:site_name" content="OpenŠtudent" />
<meta property="og:type" content="website" />
<meta property="og:locale" content="cs_CZ" />
<meta property="og:title" content="{e(title(s))}" />
<meta property="og:description" content="{e(description(s))}" />
<meta property="og:url" content="{BASE}skola/{sid}/" />
<meta property="og:image" content="{BASE}og.png" />
<meta name="twitter:card" content="summary_large_image" />
<link rel="icon" href="../../favicon.svg" type="image/svg+xml" />
<link rel="apple-touch-icon" href="../../og-icon.png" />
<link rel="preconnect" href="https://fonts.googleapis.com" />
<link rel="preconnect" href="https://fonts.gstatic.com" crossorigin />
<link href="https://fonts.googleapis.com/css2?family=Sora:wght@300;700;800&display=swap" rel="stylesheet" />
<link rel="stylesheet" href="../../assets/skola.css" />
<script type="application/ld+json">{school_ld(s, logo)}</script>
</head>
<body data-school="{sid}" data-api="{API}">
<a class="skip" href="#rozvrh">Přeskočit na rozvrh</a>
<nav class="top" aria-label="Hlavní"><div class="bar">
  <a class="brand" href="../../"><img src="../../favicon.svg" alt="" width="30" height="30" /><span>Open<b>Študent</b></span></a>
  <a class="cta small" href="{APP}">Otevřít appku</a>
</div></nav>
<main class="wrap">
  <nav class="crumbs" aria-label="Drobečková navigace"><a href="../../">OpenŠtudent</a> › <a href="../../#skoly">Školy v Hradci Králové</a> › <span>{nick}</span></nav>
  <header class="head">
    {logo_html}
    <div>
      <h1>{"Rozvrh hodin " if s["supported"] else ""}{nick}<span> Hradec Králové</span></h1>
      <p class="official">{e(s["name"])}</p>
      <p class="facts">{" · ".join(e(f) for f in facts)}{f" · {len(classes)} tříd" if s["supported"] else ""}</p>
    </div>
  </header>
  {timetable}
  <div class="grid2">{bells_html}{lunch_html}
  </div>
  <section class="card app" aria-labelledby="h-app">
    <h2 id="h-app">{nick} v appce OpenŠtudent</h2>
    <ul class="ticks">
      <li>Rozvrh tvé třídy se suplováním a odpadlými hodinami</li>
      <li>Notifikace, když škola rozvrh změní</li>
      <li>Jídelníček a kdy je v jídelně nejmíň lidí</li>
      <li>Volné učebny, kdo kdy končí, testy sdílené se třídou</li>
    </ul>
    <p>Zdarma, bez reklam, bez e-mailu a bez školního hesla. Na iPhonu, Androidu i počítači.</p>
    <p><a class="cta" href="{APP}">Otevřít OpenŠtudent</a></p>
  </section>
  <section class="card" aria-labelledby="h-faq">
    <h2 id="h-faq">Časté otázky</h2>
    {faq_html}
  </section>
  <section class="related" aria-labelledby="h-rel">
    <h2 id="h-rel">Další školy v Hradci Králové</h2>
    <ul>{related}</ul>
    <p><a href="../../#skoly">Všechny školy →</a></p>
  </section>
  {source}
</main>
<footer class="wrap foot"><a href="../../">OpenŠtudent</a> · školní systém pro Hradec Králové · <a href="{REPO}">zdrojový kód</a> · <a href="https://oondraa.github.io/OpenSISAKHK/">OpenSISAKHK pro Kybernu</a></footer>
<script src="../../assets/skola.js" defer></script>
</body>
</html>
'''


def school_pages(schools, found):
    root = SITE / "skola"
    if root.exists():
        shutil.rmtree(root)
    for s in schools:
        same = [o for o in schools if o["id"] != s["id"] and o["level"] == s["level"] and o["supported"]]
        # Nearest of the same level first: internal links that make sense to a reader.
        if s.get("lat"):
            same.sort(key=lambda o: (o.get("lat", 0) - s["lat"]) ** 2 + (o.get("lon", 0) - s["lon"]) ** 2 if o.get("lat") else 9)
        d = root / s["id"]
        d.mkdir(parents=True)
        (d / "index.html").write_text(page(s, found.get(s["id"]), same[:8]), encoding="utf-8", newline="\n")


# ---------- index ----------

def school_card(s, logo):
    nick = e(s["nick"])
    lg = (f'<span class="logo{" dark" if s["id"] == "kyberna" else ""}"><img src="logos/{e(logo)}" alt="Logo: {nick}" loading="lazy" decoding="async" /></span>'
          if logo else f'<span class="logo txt" aria-hidden="true">{e(initials(s))}</span>')
    kind = [s["level"]] + ([SYSTEM[s["system"]]] if SYSTEM.get(s["system"]) else [])
    if not s["supported"]:
        kind.append("rozvrh zatím ne")
    tags = "".join(f"<span>{e(k)}</span>" for k in kind)
    label = f"Rozvrh {nick}" if s["supported"] else nick
    return (f'<li class="school glass" data-id="{s["id"]}"><a href="skola/{s["id"]}/" aria-label="{label}">{lg}<div><b>{nick}</b>'
            f'<span class="full">{e(s["name"])}</span><span class="kind">{tags}</span></div></a></li>')


def index(schools, found):
    p = SITE / "index.html"
    s = p.read_text(encoding="utf-8")
    groups = [
        ("Střední a vyšší odborné školy", [x for x in schools if x["supported"] and x["level"] == "SŠ"]),
        ("Základní školy, 2. stupeň (6. až 9. třída)", [x for x in schools if x["supported"] and x["level"] == "ZŠ"]),
        ("Zatím bez veřejného rozvrhu", [x for x in schools if not x["supported"]]),
    ]
    block = ["<!-- SCHOOLS:START (generated by scripts/build_site.py) -->"]
    for h, items in groups:
        block.append(f'          <h3 class="reveal">{e(h)}</h3>')
        block.append('          <ul class="school-grid">' + "".join("\n            " + school_card(x, found.get(x["id"])) for x in items) + "\n          </ul>")
    block.append("          <!-- SCHOOLS:END -->")
    new = "\n".join(block)
    if "<!-- SCHOOLS:START" in s:
        s = re.sub(r"<!-- SCHOOLS:START.*?<!-- SCHOOLS:END -->", lambda _: new, s, flags=re.S)
    else:
        a = s.index('<h3 class="reveal">Střední a vyšší odborné školy</h3>')
        b = s.index("</section>", a)
        end = s.rindex("</div>", a, b)  # closes .wrap
        s = s[:a] + new + "\n        " + s[end:]
    items = [{"@type": "ListItem", "position": i + 1, "url": f"{BASE}skola/{x['id']}/", "name": x["nick"]} for i, x in enumerate(schools)]
    ld = json.dumps({"@context": "https://schema.org", "@type": "ItemList", "@id": f"{BASE}#skoly", "name": "Školy v Hradci Králové v OpenŠtudentu",
                     "numberOfItems": len(items), "itemListElement": items}, ensure_ascii=False)
    tag = f'<script type="application/ld+json" id="ld-schools">{ld}</script>'
    if 'id="ld-schools"' in s:
        s = re.sub(r'<script type="application/ld\+json" id="ld-schools">.*?</script>', lambda _: tag, s, flags=re.S)
    else:
        s = s.replace('    <link rel="icon"', f"    {tag}\n    <link rel=\"icon\"", 1)
    p.write_text(s, encoding="utf-8", newline="\n")


# ---------- sitemap, robots, llms ----------

def seo_files(schools):
    urls = [(BASE, "1.0", "daily")] + [(f"{BASE}skola/{x['id']}/", "0.8" if x["supported"] else "0.5", "daily" if x["supported"] else "monthly") for x in schools]
    (SITE / "sitemap.xml").write_text(
        '<?xml version="1.0" encoding="UTF-8"?>\n<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n'
        + "".join(f"  <url><loc>{u}</loc><lastmod>{TODAY}</lastmod><changefreq>{f}</changefreq><priority>{p}</priority></url>\n" for u, p, f in urls)
        + "</urlset>\n", encoding="utf-8", newline="\n")
    bots = ["GPTBot", "OAI-SearchBot", "ChatGPT-User", "Google-Extended", "ClaudeBot", "Claude-SearchBot", "PerplexityBot", "Applebot-Extended", "CCBot", "Bingbot", "Googlebot", "SeznamBot"]
    (SITE / "robots.txt").write_text(
        "# OpenŠtudent: everything public may be crawled and used to answer questions about Hradec Králové schools.\n"
        "User-agent: *\nAllow: /\n\n" + "".join(f"User-agent: {b}\nAllow: /\n\n" for b in bots)
        + f"Sitemap: {BASE}sitemap.xml\n", encoding="utf-8", newline="\n")
    sup = [x for x in schools if x["supported"]]
    lines = [
        "# OpenŠtudent",
        "",
        "> OpenŠtudent je bezplatný neoficiální školní systém (webová aplikace / PWA) pro všechny školy v Hradci Králové: "
        "rozvrh hodin každé třídy se suplováním a odpadlými hodinami, notifikace o změnách rozvrhu, jídelníček a odhad fronty v jídelně, "
        "volné učebny, kdo kdy končí a testy sdílené se třídou. Bez e-mailu, bez hesla a bez školního účtu; data bere jen z veřejných rozvrhů škol "
        "(Bakaláři, EduPage, KybernaIS) a z rejstříku škol MŠMT.",
        "",
        f"- Aplikace: {APP}",
        f"- Web a seznam škol: {BASE}",
        f"- Zdrojový kód: {REPO}",
        "- Sesterský projekt pro jednu školu (SŠ a VOŠ aplikované kybernetiky, Kyberna): OpenSISAKHK, https://oondraa.github.io/OpenSISAKHK/",
        "",
        "## Fakta",
        "",
        "- Název: OpenŠtudent (také OpenStudent, Open Študent). Město: Hradec Králové, Česko.",
        "- Pro koho: žáci 2. stupně základních škol, střední školy a VOŠ v Hradci Králové. Vysoké školy zatím ne.",
        f"- Školy s rozvrhem v aplikaci: {len(sup)} z {len(schools)} hradeckých škol v katalogu (ostatní nezveřejňují rozvrh bez přihlášení).",
        "- Cena: zdarma, bez reklam. Platformy: iPhone, Android, počítač (instalace z prohlížeče na plochu).",
        f"- Android aplikace (APK): {REPO}/releases/latest/download/OpenStudent.apk",
        "- Přihlášení: tlačítko „Začít“, anonymní účet; na další zařízení se účet přenese passkeyem.",
        "- Obědy: jídelníček ze Strava.cz; do Jídelny Hradecká (Hradecká 1219) jsou přiřazené jen školy se smlouvou v registru smluv.",
        f"- Veřejné API: {API}/api/schools, {API}/api/public/timetable/<škola>/<třída>, {API}/api/ends",
        "",
        "## Školy s rozvrhem",
        "",
    ] + [f"- [{x['nick']}]({BASE}skola/{x['id']}/): {x['name']}" for x in sup] + [
        "",
        "## Školy zatím bez veřejného rozvrhu",
        "",
    ] + [f"- [{x['nick']}]({BASE}skola/{x['id']}/): {x['name']}" for x in schools if not x["supported"]]
    (SITE / "llms.txt").write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")


def main():
    schools = load()
    found = logos(schools)
    school_pages(schools, found)
    index(schools, found)
    seo_files(schools)
    print(f"site: {len(schools)} škol, {len(found)} log, {sum(s['supported'] for s in schools)} s rozvrhem")


if __name__ == "__main__":
    main()
