# OpenŠtudent

**Školní appka pro všechny školy v Hradci Králové.** Rozvrh tvojí třídy se suplováním, obědy a vytížení menzy,
volné učebny, kdo kdy končí, testy sdílené se třídou a SideQuesty po Hradci. Stejný princip jako
[OpenSISAKHK](https://github.com/oondraa/OpenSISAKHK) pro Kybernu, jen pro celé město: místo školního přihlášení
klepneš na „Začít“ a vybereš si školu a třídu.

> Ve vývoji. Neoficiální projekt, není spojený s žádnou školou.

## Jak to funguje

- **Data jsou veřejná.** Rozvrhy bereme jen z toho, co školy samy zveřejňují bez přihlášení (veřejný rozvrh
  Bakalářů, EduPage, KybernaIS). Jídelníčky z veřejných jídelníčků Strava.cz. Seznam škol z rejstříku MŠMT.
- **Bez e-mailu a bez hesla.** Účet je anonymní a žije v cookie v zařízení. Na další zařízení ho přeneseš passkeyem
  (otisk prstu, obličej, PIN telefonu). Server si pamatuje jen školu, třídu a případně tvoje skupiny.
- **Veřejné API pro jiné appky:** `GET /api/public/timetable/<škola>/<třída>?week=YYYY-MM-DD&groups=A,B` (rozvrh
  libovolné třídy, CORS `*`), `GET /api/schools`, `GET /api/ends`, `GET /api/menza/<id>.json`.
- **Pipeline** (`pipeline/`, Python) jednou za noc stáhne rozvrhy všech škol, spočítá odhad vytížení jídelen a
  nahraje data do Workeru.
- **Appka** (`src/`, Cloudflare Worker + React PWA) z nich ukáže rozvrh tvé třídy a pošle notifikaci, když škola
  rozvrh změní.

## Vývoj

```bash
npm install
cp .dev.vars.example .dev.vars
npx wrangler d1 migrations apply openstudent --local
npm run dev

cd pipeline && python -m openstudent run    # katalog → rozvrhy → menza → export pro appku
python scripts/build_site.py                 # web: stránky škol, loga, sitemap, robots, llms.txt
npx tsx scripts/icons.ts                     # ikony appky a webu (zelené Š)
```

Web (`site/`, GitHub Pages) má pro každou školu stránku `skola/<id>/` s rozvrhem libovolné třídy načítaným živě
z veřejného API (`skola/zs-snp/#9.C`). Náhledový obrázek `site/og.png` se kreslí ze `scripts/og.html` headless Chromem.

Podrobnosti o pipeline jsou v [pipeline/README.md](pipeline/README.md).
