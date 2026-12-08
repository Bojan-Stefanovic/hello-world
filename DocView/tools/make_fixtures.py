"""Pravi probne fajlove za testove čitača: docx/xlsx/pptx (python-docx, openpyxl, python-pptx),
pa ih LibreOffice pretvara u stare formate (doc/xls/ppt) i OpenDocument (odt/ods/odp) i RTF.

    python3 tools/make_fixtures.py app/src/test/resources/fixtures
"""
import datetime, os, subprocess, sys
from docx import Document
from docx.shared import Pt, RGBColor
from docx.enum.text import WD_ALIGN_PARAGRAPH
import openpyxl
from openpyxl.styles import Font, PatternFill, Alignment
from pptx import Presentation
from pptx.util import Inches, Pt as PPt
from pptx.dml.color import RGBColor as PRGB

out = sys.argv[1]
os.makedirs(out, exist_ok=True)

# ---------- Word ----------
d = Document()
d.add_heading("Izveštaj o radu", level=1)
p = d.add_paragraph("Ovo je ")
p.add_run("podebljan").bold = True
p.add_run(" i ")
p.add_run("kurziv").italic = True
r = p.add_run(" crveni tekst")
r.font.color.rgb = RGBColor(0xC0, 0x00, 0x00)
r.font.size = Pt(14)
d.add_heading("Spisak", level=2)
for t in ["Prva stavka", "Druga stavka"]:
    d.add_paragraph(t, style="List Bullet")
for t in ["Jedan", "Dva", "Tri"]:
    d.add_paragraph(t, style="List Number")
c = d.add_paragraph("Centrirano šđčćž ŠĐČĆŽ")
c.alignment = WD_ALIGN_PARAGRAPH.CENTER
t = d.add_table(rows=3, cols=3)
t.style = "Table Grid"
for i in range(3):
    for j in range(3):
        t.cell(i, j).text = f"R{i+1}C{j+1}"
d.add_page_break()
d.add_paragraph("Druga strana.")
d.save(f"{out}/sample.docx")

# ---------- Excel ----------
wb = openpyxl.Workbook()
ws = wb.active
ws.title = "Prodaja"
ws.append(["Proizvod", "Količina", "Cena", "Datum", "Ukupno"])
ws.append(["Jabuke", 12, 1.5, datetime.date(2024, 3, 15), "=B2*C2"])
ws.append(["Kruške", 7, 2.25, datetime.date(2024, 12, 1), "=B3*C3"])
ws.append(["Šljive", 1234567, 0.1, datetime.date(2025, 1, 31), "=B4*C4"])
for c in ws[1]:
    c.font = Font(bold=True, color="FFFFFF")
    c.fill = PatternFill("solid", fgColor="1A73E8")
    c.alignment = Alignment(horizontal="center")
for row in ws.iter_rows(min_row=2, max_row=4):
    row[2].number_format = "#,##0.00"
    row[3].number_format = "dd.mm.yyyy"
    row[4].number_format = "#,##0.00"
ws["B4"].number_format = "#,##0"
ws.merge_cells("A6:C6")
ws["A6"] = "Spojeno"
ws["A7"] = 0.256
ws["A7"].number_format = "0.0%"
ws["B7"] = True
ws.column_dimensions["A"].width = 20
ws2 = wb.create_sheet("Drugi")
ws2["B2"] = "Zdravo"
ws3 = wb.create_sheet("Skriven")
ws3["A1"] = "tajna"
ws3.sheet_state = "hidden"
wb.save(f"{out}/sample.xlsx")

# ---------- PowerPoint ----------
pr = Presentation()
s = pr.slides.add_slide(pr.slide_layouts[0])
s.shapes.title.text = "Naslov prezentacije"
s.placeholders[1].text = "Podnaslov"
s = pr.slides.add_slide(pr.slide_layouts[1])
s.shapes.title.text = "Druga strana"
body = s.placeholders[1].text_frame
body.text = "Prva tačka"
pp = body.add_paragraph(); pp.text = "Pod-tačka"; pp.level = 1
box = s.shapes.add_shape(1, Inches(6), Inches(5), Inches(2), Inches(1))
box.fill.solid(); box.fill.fore_color.rgb = PRGB(0xEA, 0x43, 0x35)
box.text_frame.text = "Crveni okvir"
s.notes_slide.notes_text_frame.text = "Beleške govornika"
s = pr.slides.add_slide(pr.slide_layouts[5])
s.shapes.title.text = "Tabela"
tbl = s.shapes.add_table(2, 2, Inches(1), Inches(2), Inches(6), Inches(1.5)).table
tbl.cell(0, 0).text = "A"; tbl.cell(0, 1).text = "B"; tbl.cell(1, 0).text = "1"; tbl.cell(1, 1).text = "2"
pr.save(f"{out}/sample.pptx")

# ---------- konverzije ----------
def conv(src, fmt):
    subprocess.run(["soffice", "--headless", "--convert-to", fmt, "--outdir", out, f"{out}/{src}"], check=True,
                   stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)

conv("sample.docx", "doc:MS Word 97")
conv("sample.docx", "odt")
conv("sample.docx", "rtf")
conv("sample.xlsx", "xls:MS Excel 97")
conv("sample.xlsx", "ods")
conv("sample.pptx", "ppt:MS PowerPoint 97")
conv("sample.pptx", "odp")
conv("sample.docx", "pdf")

with open(f"{out}/sample.md", "w") as f:
    f.write("# Naslov\n\nTekst sa **podebljanim**, *kurzivom*, `kodom` i [vezom](https://example.com).\n\n"
            "- jedan\n- dva\n  - ugnježdeno\n\n1. prvi\n2. drugi\n\n> citat\n\n```kotlin\nval x = 1\n```\n\n"
            "| A | B |\n|---|--:|\n| 1 | 2 |\n\n- [x] urađeno\n- [ ] nije\n\n---\n~~precrtano~~\n")
with open(f"{out}/sample.csv", "w") as f:
    f.write('Ime;Grad;Iznos\n"Petrović, Marko";Beograd;1200,50\nAna;"Novi\nSad";300\n')
with open(f"{out}/cp1250.txt", "wb") as f:
    f.write("Čačak, Šabac, Đakovica, Žabalj, ćevapi".encode("cp1250"))
print("ok")
