# DocView

Čitač dokumenata za Android: **bez reklama, bez interneta** (aplikacija nema dozvolu `INTERNET`).
Interfejs na engleskom i srpskom (latinica).

APK: [`DocView.apk`](DocView.apk) (Android 10+, optimizovan build potpisan debug ključem).

## Šta otvara

| Vrsta | Formati | Prikaz |
|---|---|---|
| PDF | `.pdf` | stranice (ugrađeni Android PdfRenderer), uvećanje, štampa |
| Word | `.docx`, `.doc` (97–2003), `.odt`, `.rtf` | "papir" sa prelomima strana, naslovi, liste, tabele, slike, boje |
| Excel | `.xlsx`, `.xls` (97–2003), `.ods`, `.csv`, `.tsv` | mreža kao u Google Sheets: listovi, formati brojeva i datuma, boje, spojene ćelije, širine kolona |
| PowerPoint | `.pptx`, `.ppt` (97–2003), `.odp` | slajdovi sa oblicima, slikama, tabelama, beleškama; prikaz preko celog ekrana |
| Tekst | `.md` (Markdown), `.txt`, `.json`, `.xml`, `.log`, kod | Markdown kao dokument; ostalo sa brojevima redova |
| Slike | `.png`, `.jpg`, `.webp`, `.gif`, `.heic`, … | uvećanje |

Svuda: pretraga u dokumentu (osim PDF-a i slika), uvećanje sa dva prsta, deljenje, "Otvori pomoću…",
podaci o fajlu, nedavni i omiljeni fajlovi, svetla/tamna tema. Fajlovi se otvaraju i iz drugih aplikacija
(Fajlovi, Gmail, Viber… preko "Otvori pomoću" ili "Podeli").

## Ograničenja

- Formule u Excelu se ne računaju ponovo: prikazuje se rezultat sačuvan u fajlu (fajlovi iz Excela/LibreOffice-a ga imaju).
- Grafikoni (charts), SmartArt, WordArt i EMF/WMF slike se ne prikazuju.
- Stari `.ppt`: čita se tekst, oblici, boje i slike; složeni stilovi teksta delimično.
- PDF: nema pretrage teksta (Androidov PdfRenderer ne daje tekst); PDF sa lozinkom se ne otvara.
- Dokument se prikazuje "tečno" (prilagođen ekranu telefona), ne kao tačna kopija rasporeda iz Worda.

## Struktura

```
app/src/main/java/com/docview/
  model/Model.kt        zajednički model (Doc, Workbook, Deck…): prikaz crta samo model
  formats/              čitači: DocxReader, XlsxReader, PptxReader, OdfReader, OleReaders (doc/xls),
                        PptReader (sopstveni čitač .ppt zapisa), MarkdownReader, TextReaders (txt/csv/rtf),
                        NumFmt (Excel formati brojeva/datuma), Formats (prepoznavanje i izbor čitača)
  ui/                   Compose ekrani: početni, dokument, tabela (Canvas), slajdovi, PDF, tekst, slika
```

Model je odvojen od prikaza, pa se uređivanje može dodati kasnije: menja se model i upisuje nazad
(pisač po formatu), bez diranja ekrana.

## Testovi

```
./gradlew testDebugUnitTest
```

- `ReadersTest`: svaki čitač nad probnim fajlovima (`app/src/test/resources/fixtures`, napravljeni sa
  `python3 tools/make_fixtures.py app/src/test/resources/fixtures`: python-docx/openpyxl/python-pptx + LibreOffice za stare formate).
- `ScreenshotTest`: Robolectric iscrtava ekrane u `app/build/shots/*.png` (pregled izgleda bez telefona).

Build: `./gradlew assembleRelease` → `app/build/outputs/apk/release/app-release.apk`.

Biblioteke: Jetpack Compose, AppCompat (jezik po aplikaciji), commonmark-java (Markdown),
Apache POI `poi` + `poi-scratchpad` (stari .doc/.xls). Sve radi lokalno na telefonu.
