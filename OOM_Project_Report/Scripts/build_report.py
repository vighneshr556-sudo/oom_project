from copy import deepcopy
from pathlib import Path
import sys

from docx import Document
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Inches, Pt, RGBColor
from PIL import Image

root = Path(__file__).resolve().parents[1]
ref = Path(sys.argv[1])
doc = Document(ref)
source = doc.paragraphs
body = doc.element.body
last_section = body.sectPr
front_section = deepcopy(source[46]._p)
contents_table = deepcopy(doc.tables[0]._tbl)
logos = [deepcopy(source[i]._p) for i in [2,19,35]]

for child in list(body):
    if child is not last_section:
        body.remove(child)
# Each source logo remains in the same institutional front-matter role.
for r_id, rel in list(doc.part.rels.items()):
    if rel.reltype.endswith("/image") and all(r_id != b.get(qn("r:embed")) for p in logos for b in p.xpath(".//a:blip")):
        del doc.part.rels[r_id]

title = "Dynamic Forecast of Expected Time of Arrival (ETA) for Coaching Trains"
team = [("Suhruth A R","1WN24CS289"),("Varun M","1WN24CS319"),
        ("Vasudeva Rakshak","1WN24CS322"),("Vighnesh R","1WN24CS323")]
roster = ", ".join(f"{n} ({usn})" for n,usn in team[:-1]) + f" and {team[-1][0]} ({team[-1][1]})"
period = "September 2026 – December 2026"
year = "2026–2027"

def line(text="", size=14, *, bold=False, italic=False, center=True, before=0, after=5,
         new=False, justify=False, top=0):
    p=doc.add_paragraph()
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER if center else WD_ALIGN_PARAGRAPH.JUSTIFY if justify else WD_ALIGN_PARAGRAPH.LEFT
    f=p.paragraph_format
    f.space_after=Pt(after)
    f.space_before=Pt(before)
    f.line_spacing=1.10
    f.page_break_before=new
    if top:
        f.left_indent=Inches(top)
    r=p.add_run(text)
    r.font.name="Times New Roman"
    r.font.size=Pt(size)
    r.font.color.rgb=RGBColor(0,0,0)
    r.bold=bold
    r.italic=italic
    return p

def logo(i,after):
    p=doc.add_paragraph()
    p.alignment=WD_ALIGN_PARAGRAPH.CENTER
    p.paragraph_format.space_after=Pt(after)
    for r in logos[i].xpath("./w:r"):
        p._p.append(deepcopy(r))

line("B.M.S. COLLEGE OF ENGINEERING BENGALURU",bold=True,after=1)
line("Autonomous Institute, Affiliated to VTU",after=9)
logo(0,21)
line("OOM Mini Project Report",bold=True,after=13)
line(title.upper(),bold=True,after=15)
line("Submitted in partial fulfilment for the award of the degree of",italic=True,after=6)
line("Bachelor of Engineering in\nComputer Science and Engineering",after=14)
line("Submitted by Team 14",bold=True,italic=True,after=6)
for name,usn in team:
    p=line(f"{name}\t{usn}",after=1,center=False)
    from docx.enum.text import WD_TAB_ALIGNMENT
    p.paragraph_format.left_indent=Inches(1.28)
    p.paragraph_format.tab_stops.add_tab_stop(Inches(3.93),WD_TAB_ALIGNMENT.LEFT)
line("Under the Guidance of",bold=True,italic=True,before=11,after=4)
line("Prof. Arpita",after=9)
line("Department of Computer Science and Engineering\nB.M.S. College of Engineering\nBull Temple Road, Basavanagudi, Bengaluru 560 019",size=13,after=8)
line(f"5th Semester | Academic Year {year}\n{period}",size=13,after=0)

line("B.M.S. COLLEGE OF ENGINEERING",bold=True,new=True,after=8)
line("DEPARTMENT OF COMPUTER SCIENCE AND ENGINEERING",size=14,bold=True,after=12)
logo(1,27)
line("DECLARATION",bold=True,italic=True,after=22)
line(f"We, {roster}, are Team 14 of the 5th Semester Bachelor of Engineering programme in the Department of Computer Science and Engineering, B.M.S. College of Engineering, Bengaluru.",center=False,justify=True,after=13)
line(f"We declare that the OOM mini project titled “{title}” was carried out under the guidance of Prof. Arpita during {period}, in the academic year {year}. This report describes the work submitted for our mini project.",center=False,justify=True,after=30)
line("Signatures of the candidates",bold=True,center=False,after=13)
for name,usn in team:
    line(f"{name} ({usn})\t________________________",center=False,after=16).paragraph_format.tab_stops.add_tab_stop(Inches(3.9))

line("B.M.S. COLLEGE OF ENGINEERING",size=16,bold=True,new=True,after=10)
line("DEPARTMENT OF COMPUTER SCIENCE AND\nENGINEERING",size=16,bold=True,after=16)
logo(2,27)
line("CERTIFICATE",size=16,bold=True,italic=True,after=24)
line(f"This is to certify that the OOM mini project titled “{title}” was carried out by {roster}, Team 14, in the Department of Computer Science and Engineering, B.M.S. College of Engineering, Bengaluru, during the 5th Semester of the Bachelor of Engineering programme, {period}, academic year {year}.",center=False,justify=True,after=42)
line("___________________________",center=False,after=4)
line("Signature of the Faculty in Charge",center=False,after=3)
line("Prof. Arpita",center=False,after=2)
line("Department of Computer Science and Engineering",center=False,after=0)

line("Table of Contents",size=16,bold=True,new=True,after=15)
body.insert(len(body)-1, contents_table)
toc=doc.tables[0]
headings=["Problem Statement","Software Requirement Specification","Class Diagram","State Diagram",
          "Interaction Diagrams","UI Design with Screenshots"]
for i,name in enumerate(headings,1):
    toc.cell(i,1).paragraphs[0].runs[0].text=f"Ch {i}: {name}"
    for run in toc.cell(i,1).paragraphs[0].runs[1:]:
        run.text=""
    toc.cell(i,2).paragraphs[0].runs[0].text="–"
    for run in toc.cell(i,2).paragraphs[0].runs[1:]:
        run.text=""
body.insert(len(body)-1,front_section)

def heading(value, level, new=False):
    if level==1:
        p=doc.add_paragraph(value,style="Heading 1")
        p.alignment=WD_ALIGN_PARAGRAPH.CENTER
        p.runs[0].font.color.rgb=RGBColor(0,0,0)
    else:
        p=line(value,bold=True,center=False,size=12,before=5,after=5)
    p.paragraph_format.space_after=Pt(14 if level==1 else 6)
    p.paragraph_format.page_break_before=new
    p.paragraph_format.keep_with_next=True
    p.paragraph_format.keep_together=True
    return p

def figure(path,caption):
    p=line(after=6)
    p.paragraph_format.keep_with_next=True
    file=root/path
    with Image.open(file) as im:
        max_height=6.0 if "Class" in path else 5.6 if path.startswith("Diagrams/") else 5.05
        width=min(6.45,max_height*im.width/im.height)
    p.add_run().add_picture(str(file),width=Inches(width))
    cap=line(caption,size=11,italic=True,after=10)
    cap.paragraph_format.keep_with_next=True

def table(values):
    t=doc.add_table(rows=0,cols=len(values[0]))
    borders=OxmlElement("w:tblBorders")
    for side in ("top","left","bottom","right","insideH","insideV"):
        rule=OxmlElement(f"w:{side}")
        rule.set(qn("w:val"),"single")
        rule.set(qn("w:sz"),"4")
        rule.set(qn("w:color"),"D9D9D9")
        borders.append(rule)
    t._tbl.tblPr.append(borders)
    for i,row in enumerate(values):
        cells=t.add_row().cells
        for cell,value in zip(cells,row):
            p=cell.paragraphs[0]
            p.paragraph_format.space_after=Pt(5)
            p.paragraph_format.space_before=Pt(5)
            r=p.add_run(value)
            r.font.size=Pt(11)
            r.bold=i==0
    line(size=4,after=4)

new_page=False
table_data=None
for raw in (root/"Scripts/report_content.md").read_text(encoding="utf-8").splitlines():
    text=raw.strip()
    if not text:
        continue
    if text=="@page":
        new_page=True
    elif text.startswith("@table "):
        table_data=[[part.strip() for part in text[7:].split("|")]]
    elif text=="@end":
        table(table_data)
        table_data=None
    elif table_data is not None:
        table_data.append([part.strip() for part in text.split("|")])
    elif text.startswith("@figure "):
        figure(*[part.strip() for part in text[8:].split("|",1)])
    elif text.startswith("#"):
        marker,value=text.split(" ",1)
        heading(value,len(marker),new=new_page or (len(marker)==1 and not value.startswith("Chapter 1:")))
        new_page=False
    elif text.startswith("- ") or (text[0].isdigit() and text[1:3]==". "):
        mark = "•" if text.startswith("-") else text[:2]
        value = text[2:].strip()
        p=line(mark+"  "+value,size=12,center=False,justify=True,after=5)
        p.paragraph_format.left_indent=Inches(0.20)
        p.paragraph_format.first_line_indent=Inches(-0.17)
    else:
        p=line(text,size=12,center=False,justify=True,new=new_page,after=8)
        p.paragraph_format.line_spacing=1.15
        new_page=False

props=doc.core_properties
props.title=title
props.subject="OOM Mini Project Report"
props.author="Team 14"
props.last_modified_by="Team 14"
props.keywords="railway ETA, OOM, Java Swing, simulation"
props.comments=""
doc.save(root/"OOM_Mini_Project_Report_Train_ETA.docx")
