const {chromium} = require('playwright-core');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const base = `http://127.0.0.1:${process.env.BROWSER_PORT}`;
const folder = 'target/screenshots';
fs.mkdirSync(folder,{recursive:true});

(async () => {
  const browser = await chromium.launch({channel:'chrome'});
  try {
    const page = await browser.newPage();
    page.setDefaultTimeout(6000);
    const errors = [];
    page.on('dialog', dialog => dialog.accept());
    page.on('pageerror',e => errors.push(e.message));
    page.on('response', r => { if (r.status() >= 400) errors.push(`${r.status()} ${r.url()}`); });
    for (const [width,height] of [[1440,960],[768,1024],[390,844],[320,720]]) {
      await page.setViewportSize({width,height});
      const capture = async name => {
        await page.evaluate(() => document.fonts.ready);
        console.log('Checking', name,width);
        assert.equal(await page.evaluate(() => document.documentElement.scrollWidth),width,`${name} overflow ${width}`);
        await page.screenshot({path:`${folder}/${name}-${width}.png`,fullPage:true});
      };
      await page.goto(base+'/login');
      await capture('login');
      await page.click('#help');
      await page.click('dialog button');
      await page.click('#reveal');
      assert.equal(await page.getAttribute('#password','type'),'text');
      await page.click('#reveal');
      for (const role of ['student','staff','admin']) {
        await page.fill('#email',role+process.env.BROWSER_RUN+'@example.test');
        await page.fill('#password',process.env.BROWSER_PASSWORD);
        await page.check('[name=remember-me]');
        await page.click('[type=submit]');
        await page.waitForURL(base+'/'+role+'/dashboard');
        await page.waitForSelector('h1');
        if (role === 'student') {
          assert.match(await page.innerText('#meals'),/Paneer masala/);
          assert.match(await page.innerText('#meals'),/COLLECTED/);
          await page.click('.hero a');
        } else if (role === 'staff') {
          assert.match(await page.innerText('.operations'),/Dinner/);
          assert.deepEqual(await page.locator('.operations b').allTextContents(),['2','1']);
        } else {
          assert.deepEqual(await page.locator('.kpis b').allTextContents(),['1','1','3','2','1']);
          assert.deepEqual(await page.evaluate(()=>Chart.getChart('trend').data.datasets.map(d=>d.data.at(-1))),[3,2,10]);
        }
        await capture(role);
        if (role === 'admin') {
          await page.click('a[href*="days=30"]');
          await page.waitForSelector('.on[href*="days=30"]');
        }
        if (role==='student') {
          await page.goto(base+'/student/selection');
          assert.equal(await page.inputValue('#selection [name=date]'),process.env.OPEN_DATE);
          await page.click(`[aria-label="${width===768?'Skip':'Select'} Breakfast"]`);
          if (width===1440) await page.click('[aria-label="Skip Lunch"]');
          if (width===320) await page.click('[aria-label="Select Dinner"]');
          await page.click('.saveBar button');
          await page.waitForSelector('[role=status]');
          await capture('selection');
          await page.click('a[aria-label="Previous week"]');
          assert.equal(await page.locator('.decision').count(),0);
          await page.goto(base+'/student/history');
          await capture('history');
          await page.click('a[aria-label="Previous month"]');
          await page.waitForSelector('.monthGrid');
          await page.click('.monthGrid a');
          await page.waitForSelector('a:text("Show entire month")');
        } else {
          if (role==='staff') {
            await page.goto(base+'/staff/demand?date='+process.env.OPEN_DATE);
            await capture('demand');
            assert.deepEqual(await page.locator('.rosterStats b').allTextContents(),
              [width===768?'0':width===320?'2':'1',width===768?'2':'1',width===320?'0':'1']);
            await page.selectOption('[name=filter]','SKIPPED');
            await page.fill('[name=q]','Meera');
            await page.click('.filters button');
            assert.equal(await page.locator('tbody tr').count(),width===768?2:1);
          }
          await page.goto(base+'/'+role+'/attendance');
          await capture(role+'-attendance');
          assert.deepEqual(await page.locator('.rosterStats b').allTextContents(),['2','1','0']);
          await page.selectOption('[name=filter]','PENDING');
          await page.click('.filters button');
          assert.equal(await page.locator('tbody tr').count(),1);
        }
        await page.goto(base+'/'+role+'/dashboard');
        if (width <= 900) await page.click('#navToggle');
        await page.click('nav a[href="#meals"]');
        await page.click('.heading a');
        await page.waitForSelector('h1');
        if (width <= 900) await page.click('#navToggle');
        await page.goto(base+'/profile');
        await capture('profile-'+role);
        if (role === 'admin') {
          for (const section of ['students','staff']) {
            await page.goto(base+'/admin/'+section);
            await capture(section+'-list');
            await page.fill('[name=q]',section==='staff'?'Arun':'Meera');
            await page.click('.filters button');
            await page.click('td a');
            await capture(section+'-detail');
            await page.goto(base+'/admin/'+section+'/new');
            await capture(section+'-new');
          }
          await page.goto(base+'/admin/timings');
          await capture('timings');
          await page.click('.timing button');
          await page.waitForSelector('[role=status]');
          await page.goto(base+'/admin/menu?date='+process.env.BROWSER_DATE);
          await capture('planner');
          await page.getByText('+ Add menu',{exact:true}).first().click();
          assert.equal(await page.inputValue('[name=revision]'),'');
          await page.goBack();
          await page.getByText('Edit meal',{exact:true}).first().click();
          await page.fill('#items','Lemon rice\nCucumber raita');
          await capture('editor');
          await page.click('[value=DRAFT]');
          await page.waitForSelector('[role=status]');
          if (width===320) {
            await page.click('form[action="/admin/menu/publish"] button');
            await page.waitForSelector('.PUBLISHED');
            await page.goto(base+'/admin/staff/new');
            const fields={fullName:'Ravi Kumar',email:'new'+process.env.BROWSER_RUN+'@example.test',phone:'9000000000',code:process.env.BROWSER_RUN,designation:'Cook',password:process.env.BROWSER_PASSWORD};
            for (const [key,value] of Object.entries(fields)) await page.fill(`[name=${key}]`,value);
            await page.click('.panel button.primary');
            await page.waitForSelector('[role=status]');
          }
        } else {
          await page.goto(base+'/'+role+'/menu');
          await capture(role+'-menu');
          await page.getByRole('button',{name:'Lunch',exact:true}).click();
          assert.equal(await page.locator('.slot:visible').count(),1);
          await page.click('.segments a[href*="view=week"]');
          await capture(role+'-week');
        }
        if (width <= 900) await page.click('#navToggle');
        await page.click('.signout');
        await page.waitForURL(base+'/login?logout');
        assert.ok(!(await page.context().cookies()).some(c => c.name === 'remember-me'));
      }
    }
    assert.deepEqual(errors,[]);
  } finally {
    await browser.close();
  }
})().catch(e=>{ console.error(e); process.exitCode=1; });
