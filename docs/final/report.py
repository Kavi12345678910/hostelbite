"""Build the editable MCA report from the documentation and a verified browser run."""
from pathlib import Path
from html import escape
from base64 import b64encode
import json
import statistics
import xml.etree.ElementTree as ET
from PIL import Image
from docx import Document
from docx.shared import Inches, Pt, RGBColor
from docx.oxml import OxmlElement
from docx.oxml.ns import qn

here = Path(__file__).resolve().parent
target = here.parents[1] / 'target'
doc = Document()
doc.core_properties.author = 'HostelBite'
doc.core_properties.title = 'Digital Hostel Food Management System'
sec = doc.sections[0]
sec.page_height, sec.page_width = Inches(11.69), Inches(8.27)
sec.left_margin, sec.right_margin = Inches(1), Inches(.85)
sec.top_margin, sec.bottom_margin = Inches(.92), Inches(.88)
sec.different_first_page_header_footer = True
green, dark, amber = '047857', '123C34', 'A1540E'


def style(run, size, color=dark, bold=False):
    run.font.name = 'Calibri'
    run.font.size = Pt(size)
    run.font.color.rgb = RGBColor.from_string(color)
    run.bold = bold


normal = doc.styles['Normal']
normal.font.name = 'Calibri'
normal.font.size = Pt(12)
normal.font.color.rgb = RGBColor.from_string('253F39')
normal.paragraph_format.line_spacing = 1.22
normal.paragraph_format.space_after = Pt(10)
style(sec.header.paragraphs[0].add_run('HOSTELBITE     /     MCA PROJECT REPORT                                      RELEASE  1.0.0'), 10, green, True)
footer = sec.footer.paragraphs[0]
footer.alignment = 2
style(footer.add_run('DIGITAL HOSTEL FOOD MANAGEMENT SYSTEM      /      '), 9, green, True)
field = OxmlElement('w:fldSimple')
field.set(qn('w:instr'), 'PAGE')
footer._p.append(field)


def title(text, size=25, color=dark):
    p = doc.add_paragraph()
    style(p.add_run(text), size, color, True)
    return p


def chapter(name, label='MCA   /   SYSTEM STUDY'):
    p = title(label, 10, amber)
    p.paragraph_format.page_break_before = True
    head = doc.add_heading(level=1)
    head.paragraph_format.space_before = Pt(0)
    style(head.add_run(name), 25, dark, True)


def sub(name):
    title(name, 15, green)


def table(rows):
    t = doc.add_table(rows=0, cols=len(rows[0]))
    for i, values in enumerate(rows):
        for cell, text in zip(t.add_row().cells, values):
            shade = OxmlElement('w:shd')
            shade.set(qn('w:fill'), green if not i else ('E7F5EE' if i % 2 else 'F5F8F6'))
            cell._tc.get_or_add_tcPr().append(shade)
            p = cell.paragraphs[0]
            p.paragraph_format.space_before = Pt(4)
            p.paragraph_format.space_after = Pt(4)
            p.paragraph_format.line_spacing = 1.05
            style(p.add_run(str(text)), 10.5, 'FFFFFF' if not i else dark, not i)
    doc.add_paragraph().paragraph_format.space_after = Pt(0)


def figure(path, caption, height=6.1):
    with Image.open(path) as im:
        width = min(6.35, height*im.width/im.height)
    frame = doc.add_paragraph()
    frame.alignment = 1
    frame.add_run().add_picture(str(path), width=Inches(width))
    p = doc.add_paragraph()
    p.alignment = 1
    style(p.add_run(caption), 10, green, True)


def diagram(name, caption, height=6.1):
    figure(here/'figures'/f'{name}.png', caption, height)


def screen(name, caption):
    path = target/'screenshots'/f'{name}-1440.png'
    output = target/f'print-{name}.jpg'
    with Image.open(path) as im:
        im.convert('RGB').crop((0, 0, im.width, min(im.height, 940))).save(output, quality=92)
    figure(output, caption, 4.2)


p = doc.add_paragraph
title('MASTER OF COMPUTER APPLICATIONS     /     FINAL YEAR PROJECT', 11, amber)
title('HostelBite', 48, green)
title('Digital Hostel Food\nManagement System', 30)
p('Project report for the Master of Computer Applications programme')
p('')
table([['Submission details', 'Complete before submission'],
       ['Student name', '________________________________'],
       ['Register number', '________________________________'],
       ['Project guide', '________________________________'],
       ['Department', '________________________________'],
       ['College / university', '________________________________'],
       ['Academic year', '________________________________']])
p('Application version 1.0.0  ·  Java 21  /  Spring Boot  /  MySQL')

chapter('Abstract', 'FRONT MATTER')
p('A hostel kitchen needs a count before it cooks, while attendance is only known after students arrive. A register that records only collection cannot explain the difference between expected and actual demand. HostelBite stores each decision before service and records collection separately, preserving both counts when staff approve an exception.')
p('The application uses Spring MVC and Thymeleaf for three role-specific workspaces. MySQL stores menus, selections, verified attendance, feedback and measured food quantities. Students can use a personal pass or a shared counter code. Staff can also approve a manual collection during service. The reporting module compares counts with recorded food weights without converting a headcount into an assumed quantity.')
p('Evaluation combines database-backed integration tests, browser workflows, exported document checks and local response measurements. These establish functional behaviour under test conditions. A field trial would be needed to establish whether kitchens actually reduce waste.')
sub('Contents')
for line in ['01   Problem, objectives and scope', '02   Requirements and feasibility', '03   Architecture and use cases',
             '04   Data flows, entity relationships and dictionary', '05   Implementation, controls and calculations',
             '06   Interface walkthrough', '07   Testing, results and performance', '08   Deployment, limitations and conclusion',
             'Appendix   Technical references and demonstration plan']:
    p(line)

chapter('Problem and objectives', '01   /   INTRODUCTION')
sub('The planning gap')
p('Consider a kitchen with 100 residents. If 80 select breakfast, five of those do not arrive and two other residents receive approved spare portions, the counter serves 77 meals. Replacing the original count with 77 would hide both the five missed selections and the two exceptions. HostelBite keeps these events distinct.')
table([['Measure', 'Illustrative value', 'Meaning'], ['Selected', 80, 'Advance demand'], ['Missed', 5, 'Selected, not served'],
       ['Walk-ins', 2, 'Served without selection'], ['Collected', 77, '80 − 5 + 2']])
sub('Objectives')
p('Give students a clear way to select or skip published meals. Provide staff with a demand list, an identity-aware collection workflow and a record of approved exceptions. Give administrators reports that reconcile attendance with measured leftovers and a way to respond to student concerns.')
sub('Scope')
p('The unit of planning is a dated meal session. Kitchen quantities apply to that entire session. The project does not perform stock procurement, recipe costing, nutritional analysis or automatic portion forecasting. The example above is arithmetic, not a measured institutional result.')

chapter('Requirements and feasibility', '02   /   ANALYSIS')
table([['Actor', 'Required capability', 'Boundary'],
       ['Student', 'Choose meals, collect, review, file complaints', 'Own decisions, history and cases'],
       ['Staff', 'Verify meals, record weights, read assignments', 'Cannot administer users or download admin reports'],
       ['Administrator', 'Publish menus, manage accounts, respond, export', 'Cannot submit staff food entries']])
sub('Operational requirements')
p('The hostel needs a reliable service clock, a way to identify residents and a kitchen scale for food logs. Staff must decide when a spare portion is available. Camera permission is optional because manual verification is possible. The kitchen remains responsible for entering accurate weights.')
sub('Technical feasibility')
p('One Java process and a MySQL database support local evaluation. Server-rendered pages share forms, access rules and navigation. The Maven wrapper fixes the build tool version. The main functions work without Firebase. Remote camera use adds requirements for trusted HTTPS and compatible browser permissions.')
sub('Quality requirements')
p('Server checks must reject duplicate attendance and late choices. A rejected update must not partially modify another meal. Reports must distinguish unknown weights from zero and support keyboard and small-screen workflows. The application must preserve previously recorded meal decisions.')

chapter('System architecture', '03   /   DESIGN')
diagram('architecture', 'Figure 1. Request path, scheduled work and optional delivery.')
p('The security filter validates the session and current account before MVC resolves the route. Controllers bind forms, pass the authenticated identity to services and render Thymeleaf views. Services manage transactions. Repositories use JPA for account operations and JdbcTemplate for explicit SQL, aggregation and locking.')
p('The scheduler invokes services independently of browser activity. Firebase delivery runs after transaction commit. A push failure cannot undo a saved inbox item. Server and database business times correspond to Asia/Kolkata.')

chapter('Use cases', '03   /   UML')
diagram('use-cases', 'Figure 2. Main use cases by role. Shared profile functions are omitted.', 6.7)
p('A student initiates a request for service, but staff control manual approval. Administrators control publication and complaint resolution. Navigation reflects the role; Spring Security enforces access even if a user types a restricted address directly.')

chapter('System boundary', '04   /   DATA FLOW')
diagram('dfd-context', 'Figure 3. Context diagram: information crossing the application boundary.')
sub('Inputs and outputs')
p('The administrator supplies accounts, schedules, menus and case decisions. Students supply choices, collection confirmations and feedback. Staff supply verification results and kitchen measurements. Each role receives only the operational information required for its tasks.')
sub('Data ownership')
p('A student identifier is resolved from the authenticated account for personal operations. A staff member approving a manual collection must name the resident being served. That transaction stores the verifier and reason. Reports aggregate the resulting records rather than publishing a student roster in the export.')

chapter('Process decomposition', '04   /   DATA FLOW')
diagram('dfd-level-1', 'Figure 4. Level 1 DFD: key flows and logical data stores.')
p('D1–D6 are logical stores, not six individual tables. Planning supplies published meals, selections provide a demand baseline, and verification adds outcomes. Reports combine those outcomes with the food log. Feedback and scheduled events supply notification recipients.')

chapter('Entity relationships', '04   /   DATABASE DESIGN')
diagram('entity-relationship', 'Figure 5. Physical ER model generated from database/schema.sql.')
p('Arrows run from a referenced parent to its child. The label gives the possible number of children per parent. Nullable references permit unassigned cases or an absent QR for a manual collection. A composite foreign key keeps an attendance QR tied to the correct meal.')

chapter('Data dictionary', '04   /   DATABASE DESIGN')
table([['Table', 'Purpose', 'Key rule or relationship'],
       ['users','Authentication and role','Unique email; active state'],
       ['students','Resident identity','Unique user and roll number'],
       ['staff','Employee identity','Unique user and employee ID'],
       ['meal_types','Service defaults','Unique meal name'],
       ['meal_sessions','Service on a date','Unique date and type'],
       ['food_menus','Dishes and publication','One JSON list per session'],
       ['meal_selections','Advance decisions','Unique student and session'],
       ['qr_sessions','Counter and scan records','Unique token hash'],
       ['meal_attendance','Collection or missed','Unique student and session'],
       ['complaints','Student support','Optional staff assignment'],
       ['feedback','Rating and comment','One rating per student/session'],
       ['food_wastage','Measured weights','One row per session'],
       ['notifications','Message and schedule','Unique non-null event key'],
       ['notification_recipients','Delivery and read state','Unique message/user pair'],
       ['device_tokens','Optional push registration','Unique FCM token'],
       ['audit_logs','Actor and action history','Entity type and identifier']])
p('Meal items are a JSON array because a menu is displayed as a list. Individual dish weights would require an additional detail model. The authoritative definitions, including check constraints, are supplied in database/schema.sql.')

chapter('Selection and collection', '05   /   IMPLEMENTATION')
p('MealService sorts submitted session IDs before taking locks. It validates the published state, original decision and exclusive deadline. A changed value from a stale tab is rejected. Sorting reduces inconsistent lock ordering for multi-meal submissions.')
diagram('collection-flow', 'Figure 6. Collection activity and rejection paths.')
p('For a counter code, the student confirms before submission. For a student pass, staff scan after checking identity. Both methods require a selected meal. A manual approval may serve an unselected or skipped student during service. The student/session key prevents a second attendance result.')
p('A scheduler checks every 30 seconds. Closing a session marks outstanding selected meals missed without replacing collections. Previously skipped or undecided students are not counted as missed.')

chapter('Food reporting classes', '05   /   UML')
diagram('class-model', 'Figure 7. Dependencies in the food logging and export module.')
p('FoodEntry carries validated values. FoodService checks the date and mass balance, locks the current record, compares revisions and checks active staff identity. Writing the weights and audit action in a single transaction keeps the revision consistent. ReportExport consumes the same Report values as the screen.')

chapter('Quantities and interpretation', '05   /   REPORTING')
p('Let P denote prepared weight and D denote distributed weight in kilograms. The server computes L = P − D. It rejects D greater than P. BigDecimal and MySQL DECIMAL(10,3) retain precision to one gram.')
table([['Meal', 'Prepared kg', 'Distributed kg', 'Left kg', 'Rate'],
       ['Breakfast','10.000','8.000','2.000','20.0%'],['Lunch','90.000','90.000','0.000','0.0%'],
       ['Dinner','Unknown','Unknown','Unknown','—'],['Logged total','100.000','98.000','2.000','2.0%']])
sub('Why weight the percentage?')
p('The period rate is 100 × ΣL / ΣP for logged sessions. In the example, averaging 20% and 0% gives 10%, which incorrectly treats the two meals as equal in size. The correct value is 2%. No percentage is reported if the denominator is zero.')
sub('Interpretation')
p('Only closed, published meals are included. The reporting week starts on Monday. A missing entry still contributes attendance. Leftovers describe food not distributed; they do not tell us whether the food was discarded or how much students left on plates.')

chapter('Security and privacy', '05   /   CONTROL DESIGN')
table([['Risk', 'Implemented control'],
       ['Password disclosure','BCrypt cost 12, salted one-way verification; no default account password.'],
       ['Repeated login failures','Five failures trigger a 15-minute account lock.'],
       ['Unwanted form submissions','CSRF protection and session cookies with HttpOnly and SameSite=Lax.'],
       ['Stale permissions','Role matchers and live account validation; session ID changes on login.'],
       ['Unauthorized records','Owner-scoped personal queries and assigned staff views.'],
       ['QR replay','Time and meal checks, revocation, unique attendance and transaction locks.'],
       ['Sensitive errors','Generic recovery page, no stack traces or exception details in responses.']])
sub('Privacy trade-offs')
p('Ratings are linked to students for eligibility and duplicate prevention. Review lists hide author identifiers, but free text may identify the writer. Complaint replies remain in the portal. Optional browser alerts contain a generic message rather than private complaint text.')
sub('Residual risk')
p('A shared QR image does not prove location. Staff should monitor the counter. A local server restart invalidates personal passes. HTTPS, backups, retention rules and physical identity checks remain deployment responsibilities.')

for name, caption, note in [
    ('student','Student dashboard','The student sees the current menu, upcoming service and personal attendance. Select or skip before the displayed deadline.'),
    ('selection','Meal selection','The selected date determines which sessions can be edited. A skipped meal is a deliberate choice, unlike a missing decision.'),
    ('staff-collection','Staff verification','Staff can scan a personal pass or display a counter code. The manual route records a reason and preserves demand.'),
    ('complaint-response','Complaint management','An administrator responds, assigns an active staff member or closes the case. The student receives a private update.'),
    ('rate-meal','Meal feedback','A collected meal can be rated once. Selecting three fills three stars; saved reviews show only the awarded stars.'),
    ('student-inbox','Notifications','Undecided students receive deadline reminders. Selected students without attendance receive service reminders. Read state is personal.'),
    ('food-log','Kitchen measurements','Weights are entered after closure. Staff see a live calculation, but the server independently validates the quantities.'),
    ('food-report','Administrator reporting','Filter by period and meal. The Excel workbook provides numeric values; the PDF provides a printable summary and breakdown.')]:
    chapter(caption, '06   /   INTERFACE WALKTHROUGH')
    screen(name, 'Chrome desktop view · isolated test records')
    p(note)

files = sorted((target/'surefire-reports').glob('TEST-com.hostel.foodmanagement.*.xml'))
suites = [ET.parse(f).getroot() for f in files]
assert suites and all(not any(int(s.get(k)) for k in ['errors','failures','skipped']) for s in suites)
assert any(s.get('name').endswith('.BrowserTest') for s in suites)
tests = sum(int(s.get('tests')) for s in suites)
chapter('Verification results', '07   /   TESTING')
table([['Suite','Tests','Outcome']]+[[s.get('name').split('.')[-1],s.get('tests'),'Passed'] for s in suites])
p(f'{tests} tests passed with zero failures, errors or skips. The browser workflow counts as one test, even though it performs multiple interactions at 1440, 768, 390 and 320 pixels. Test users and meals belong to a separate MySQL schema.')
p('The browser exercises role navigation, dates, form validation, ratings, access denial, downloads and both QR paths. A simulated camera stream feeds QR images to the browser. It does not validate physical autofocus or lighting. Firebase HTTP responses are simulated.')
sub('Regression cases')
p('Focused tests cover an expired login form after restart, a stale kitchen correction, a manual walk-in, a previous-evening reminder and a weighted monthly waste rate. The export test reopens a multi-page PDF and an Excel workbook to check their contents.')

timings = json.loads((target/'phase-9-timings.json').read_text())
assert len(timings)==3 and all(len(v)==5 for v in timings.values())
chapter('Local response measurements', '07   /   EVALUATION')
p('Chrome Navigation Timing measured milliseconds from navigation start to the end of the main document response. Each authenticated page was opened once to warm it, followed by five sequential samples. The application and MySQL ran on the same Windows machine.')
table([['Route','Samples (ms)','Median (ms)']]+[[route,', '.join(map(str,v)),statistics.median(v)] for route,v in timings.items()])
p('These values include request processing and document transfer, but not complete rendering, chart drawing or user interaction. The sample size and fixture volume are small. This is a local responsiveness check, not a concurrent capacity or production latency claim.')
sub('Next evaluation')
p('Run a pilot at comparable meal times. Track log coverage, waste per prepared kilogram, missed selections and additional manual collections. Record menu changes and resident counts. Compare similar periods before attributing a difference to the application.')
lines = ['# Release 1.0.0 verification', '', 'Maven verify with Chrome enabled, Java 21 and isolated MySQL 8.0.46.', '',
         '| Suite | Tests | Failures | Errors | Skips |','|---|---:|---:|---:|---:|']
for s in suites:
    lines.append('| '+s.get('name').split('.')[-1]+' | '+' | '.join(s.get(k) for k in ['tests','failures','errors','skipped'])+' |')
lines.extend(['',f'**{tests} passed.** Browser widths: 1440, 768, 390, 320 px.',
              '', '## Main HTML response end, ms', '', 'Five sequential Chrome samples per signed-in route after one warm-up; localhost, test data, not a load test.', ''])
for route,v in timings.items():
    lines.append(f'* `{route}`: {v}; median {statistics.median(v)} ms.')
lines.extend(['','Protected responses checked for no-store and frame restrictions. A signed-in student received the branded 403 page and returned to the student dashboard. Browser camera input and Firebase HTTP were simulated. Physical devices, hosted TLS, backup restoration and live push need site testing.'])
(here/'results.md').write_text('\n'.join(lines)+'\n', encoding='utf-8')

chapter('Deployment and conclusion', '08   /   OPERATIONS')
sub('Local installation')
p('The release runs as a Spring Boot executable JAR on Java 21. A fresh MySQL installation requires the schema and seed scripts, an application account with restricted permissions and a one-time administrator bootstrap. The configured machine serves the login page at http://127.0.0.1:8081/login. Full instructions are supplied in deployment.md.')
sub('Operating limits')
p('The local deployment uses one application instance. Personal QR passes are held in memory. Mobile camera access from a separate device requires trusted HTTPS. Browser push is optional and needs Firebase credentials. Kitchen staff must measure quantities; the system cannot infer distributed kilograms from scans.')
sub('Conclusion')
p('The implementation links planning, attendance and kitchen measurements through a dated session while retaining their distinct meanings. This makes a difference between demand and collection explainable, and missing weights visible. The project demonstrates record integrity and reporting, not a guaranteed reduction in costs or waste.')
sub('Future work')
p('A separate dish-level model could store serving sizes and units. A pilot could then compare predicted quantities with measured usage. Further deployment work includes shared session storage for scaling, institutional retention rules and tested recovery procedures.')

chapter('References and demonstration', 'APPENDIX')
for item in ['Spring Boot 3.5 reference — https://docs.spring.io/spring-boot/3.5/',
             'Spring Security servlet applications — https://docs.spring.io/spring-security/reference/servlet/',
             'MySQL 8.0 reference manual — https://dev.mysql.com/doc/refman/8.0/en/',
             'Thymeleaf documentation — https://www.thymeleaf.org/documentation.html',
             'Chart.js documentation — https://www.chartjs.org/docs/latest/',
             'ZXing barcode library — https://github.com/zxing/zxing',
             'Apache PDFBox — https://pdfbox.apache.org/',
             'Apache POI spreadsheet guide — https://poi.apache.org/components/spreadsheet/',
             'Firebase Cloud Messaging — https://firebase.google.com/docs/cloud-messaging',
             'Playwright for Node.js — https://playwright.dev/docs/intro']:
    p(item)
sub('Suggested demonstration')
p('Start with a published menu, show a student choice, verify a separate active meal and inspect the attendance record. Finish with a closed meal, enter measured weights in an isolated demonstration environment and download a filtered report. Use viva.md for the timed walkthrough and questions.')
doc.save(here/'HostelBite.docx')

# Print the same content without requiring Microsoft Office on the build host.
html = ['''<!doctype html><html lang="en"><meta charset="utf-8">
<title>HostelBite | Digital Hostel Food Management System</title>
<style>
@page{size:A4;margin:21mm 20mm 22mm}
body{font:12pt/1.45 Calibri,Arial;color:#253f39;margin:0}
section{break-before:page}
section:first-of-type{break-before:auto;padding-top:18mm}
p{margin:0 0 10pt}
table{border-collapse:collapse;width:100%;font-size:10.5pt;margin:14pt 0}
td{padding:5pt 7pt;border:1pt solid white;background:#f4f8f5}
tr:nth-child(even) td{background:#e7f5ee}
tr:first-child td{background:#047857;color:white;font-weight:bold}
img{display:block;margin:12pt auto;max-width:100%}
</style><body><section>''']
for block in doc.iter_inner_content():
    if hasattr(block, 'rows'):
        html.append('<table>'+''.join('<tr>'+''.join('<td>'+escape(c.text)+'</td>' for c in row.cells)
                                     +'</tr>' for row in block.rows)+'</table>')
        continue
    if block.paragraph_format.page_break_before:
        html.append('</section><section>')
    for run in block.runs:
        for image in run._r.xpath('.//a:blip'):
            part = doc.part.related_parts[image.get(qn('r:embed'))]
            data = b64encode(part.blob).decode('ascii')
            width = int(run._r.xpath('.//wp:extent')[0].get('cx'))/914400
            html.append(f'<img style="width:{width}in" src="data:{part.content_type};base64,{data}">')
        if run.text:
            size = run.font.size.pt if run.font.size else 12
            css = f'font-size:{size}pt;color:#{run.font.color.rgb or "253F39"};'
            if run.bold:
                css += 'font-weight:bold;line-height:1.2;'
            if block.alignment == 1:
                css += 'text-align:center;'
            tag = 'h1' if block.style.name == 'Heading 1' else 'p'
            html.append(f'<{tag} style="{css}">{escape(run.text).replace(chr(10),"<br>")}</{tag}>')
(target/'print-report.html').write_text(''.join(html)+'</section></body></html>',encoding='utf-8')
