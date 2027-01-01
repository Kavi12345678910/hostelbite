// Run from the repository root with @viz-js/viz, playwright-core and Chrome installed.
const {instance}=require('@viz-js/viz');
const {chromium}=require('playwright-core');
const fs=require('node:fs');
const out='docs/final/figures';
const diagrams={
  architecture:`browser [label="Browser | Thymeleaf HTML, JS, Chart.js | Camera frames decoded locally"]
    security [label="Spring Security | Session, CSRF, role, account state"]
    mvc [label="Spring MVC | Routes and validated forms"]
    service [label="Services | Transactions and business rules"]
    repository [label="Repositories | JPA / JdbcTemplate"]
    database [label="MySQL 8 | InnoDB, keys and checks"]
    scheduler [label="MealScheduler | Every 30 seconds"]
    push [label="FirebasePush | Optional, after commit"]
    browser -> security -> mvc -> service -> repository -> database
    scheduler -> service
    service -> push [style=dashed]
    {rank=same; scheduler mvc} {rank=same; push repository}`,
  'use-cases':`rankdir=LR
    node [shape=box,fillcolor="#fff0d7"]; Student; Staff; Administrator
    subgraph cluster_portal {
      label="HostelBite"; color="#a3cfbd"
      node [shape=ellipse,fillcolor="#e2f5eb"]
      "Select or skip meals"; "Collect and review meals"; "File and track complaints";
      "Read personal notifications"; "Verify collection"; "Log kitchen weights";
      "Manage accounts and menus"; "Respond and assign"; "Export reports";
    }
    Student -> {"Select or skip meals" "Collect and review meals" "File and track complaints" "Read personal notifications"}
    Staff -> {"Read personal notifications" "Verify collection" "Log kitchen weights"}
    Administrator -> {"Read personal notifications" "Manage accounts and menus" "Respond and assign" "Export reports"}`,
  'dfd-context':`node [shape=box,fillcolor="#fff0d7"]
    Student; Staff; Administrator
    system [label="0. HostelBite",shape=ellipse,fillcolor="#d2f5df"]
    Student -> system [label="Choices, scans, ratings, complaints"]
    system -> Student [label="Menus, history, replies, alerts"]
    Staff -> system [label="Verification, weights"]
    system -> Staff [label="Demand, assignments"]
    Administrator -> system [label="Accounts, schedules, responses"]
    system -> Administrator [label="Cases, analytics, exports"]
    {rank=same; Staff Administrator}`,
  'dfd-level-1':`node [shape=box,fillcolor="#fff0d7"]; Admin; Student; Staff
    node [shape=ellipse,fillcolor="#dff4e6"]
    plan [label="1. Account and menu planning"]; selectMeal [label="2. Capture demand"]
    collect [label="3. Verify service"]; report [label="4. Log and report"]
    feedback [label="5. Handle feedback"]; notify [label="6. Notify"]
    node [shape=box,fillcolor="white"]
    d1 [label="D1 Accounts + menus"]; d2 [label="D2 Selections"]; d3 [label="D3 QR + attendance"]
    d4 [label="D4 Food logs"]; d5 [label="D5 Cases + ratings"]; d6 [label="D6 Inbox"]
    Admin -> plan [label="Schedules, users"]; plan -> d1 [label="Publication"]
    d1 -> selectMeal [label="Open meals"]; Student -> selectMeal [label="Choice"]
    selectMeal -> d2 [label="Decision"]; d2 -> collect [label="Eligibility"]
    Staff -> collect [label="Scan / approval"]; collect -> d3 [label="Receipt"]
    Staff -> report [label="Weights"]; d2 -> report [label="Demand"]; d3 -> report [label="Results"]
    report -> d4 [label="Log"]; d4 -> report [label="Totals"]; report -> Admin [label="Reports"]
    Student -> feedback [label="Review / case"]; Admin -> feedback [label="Reply"]
    feedback -> d5 [label="Case / rating"]; d5 -> notify [label="Status"]
    d1 -> notify [label="Schedule"]; d2 -> notify [label="Decisions"]
    notify -> d6 [label="Delivery"]; d6 -> Student [label="Alerts"]
    {rank=same; Admin Student Staff}`,
  'class-model':`node [shape=record]
    controller [label="{FoodController|log() : String\\lsave() : String\\lreports() : String\\ldownload() : ResponseEntity\\l}"]
    dto [label="{FoodEntry|session : Long\\ldate : LocalDate\\lrevision : Long\\lprepared : BigDecimal\\ldistributed : BigDecimal\\lremarks : String\\l}"]
    service [label="{FoodService|save(user, entry)\\lreport(date, period, meal)\\l}"]
    repo [label="{FoodRepository|lock(entry)\\lactiveStaff(user)\\lsave(staff, id, entry)\\lmeals(from, to, meal)\\l}"]
    audit [label="{DirectoryRepository|audit(actor, action, entity, target)}"]
    export [label="{ReportExport|pdf(report) : byte[]\\lexcel(report) : byte[]\\l}"]
    result [label="{Report|rows : List of Meal\\lrecorded : int\\lwaste : BigDecimal\\l}"]
    controller -> {dto service export}
    service -> {repo audit result}
    export -> result [style=dashed]`,
  'collection-flow':`node [shape=box]
    request [label="Collection request",shape=oval]
    live [label="Active account and service?",shape=diamond]
    method [label="QR or manual?",shape=diamond]
    valid [label="Selected, matching token and open QR window?",shape=diamond]
    manual [label="Staff checked ID and entered a reason?",shape=diamond]
    duplicate [label="Already collected?",shape=diamond]
    reject [label="Reject without collection",fillcolor="#ffe3d0"]
    save [label="Save attendance and audit; commit",fillcolor="#bcf2d7"]
    request -> live [label="Lock session"]; live -> method [label="Yes"]; live -> reject [label="No"]
    method -> valid [label="QR"]; method -> manual [label="Manual"]
    valid -> reject [label="No"]; manual -> reject [label="No"]
    valid -> duplicate [label="Yes"]; manual -> duplicate [label="Yes"]
    duplicate -> reject [label="Yes"]; duplicate -> save [label="No"]`
};
// Generate the physical ER model from the same keys used by MySQL.
const schema=fs.readFileSync('database/schema.sql','utf8');
let er='rankdir=LR; node [shape=record,fontsize=12]; edge [fontsize=10];\n';
for (const [,table,body] of schema.matchAll(/CREATE TABLE IF NOT EXISTS (\w+) \(([\s\S]*?)\) ENGINE/g)) {
  const pk=body.match(/(\w+) BIGINT PRIMARY KEY/)[1];
  const keys=[...body.matchAll(/FOREIGN KEY \(([^)]+)\) REFERENCES (\w+)/g)];
  const fields=keys.map(([,fk])=>'FK '+fk).join('\\l');
  er+=`${table} [label="{${table}|PK ${pk}\\l${fields}\\l}"]\n`;
  for (const [,fk,parent] of keys) {
    const unique=body.includes(fk+' BIGINT NOT NULL UNIQUE');
    er+=`${parent} -> ${table} [label=" ${unique?'0..1':'0..*'} "]\n`;
  }
}
diagrams['entity-relationship']=er;
(async()=>{
  fs.mkdirSync(out,{recursive:true});
  const viz=await instance();
  const browser=await chromium.launch({channel:'chrome'});
  try {
    const page=await browser.newPage({deviceScaleFactor:2});
    for (const [name,body] of Object.entries(diagrams)) {
      const svg=viz.renderString(`digraph {
        graph [bgcolor="white",pad=.18,nodesep=.4,ranksep=.46,fontname="Arial"]
        node [shape=record,style="rounded,filled",fontname="Arial",fontsize=14,margin=".16,.1",color="#228265",fontcolor="#123f34",fillcolor="#e5f7ee"]
        edge [color="#377560",fontcolor="#274a40",fontname="Arial",fontsize=12,arrowsize=.7]
        ${body}
      }`,{format:'svg'});
      await page.setContent(svg.slice(svg.indexOf('<svg')));
      await page.locator('svg').screenshot({path:`${out}/${name}.png`});
    }
  } finally { await browser.close(); }
})().catch(e=>{console.error(e);process.exitCode=1});
