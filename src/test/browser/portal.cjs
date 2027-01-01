const {chromium} = require('playwright-core');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const base = `http://127.0.0.1:${process.env.BROWSER_PORT}`;
const folder = 'target/screenshots';
fs.mkdirSync(folder,{recursive:true});

(async () => {
  const browser = await chromium.launch({channel:'chrome'});
  try {
    const context = await browser.newContext();
    const page = await context.newPage();
    page.setDefaultTimeout(6000);
    const errors = [];
    const timings = {};
    let pass;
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
        if (width===390) {
          await page.click('#navToggle');
          await page.keyboard.press('Escape');
          assert.equal(await page.getAttribute('#navToggle','aria-expanded'),'false');
          assert.equal(await page.evaluate(()=>document.activeElement.id),'navToggle');
        }
        if (width===1440) {
          const probe=await page.context().newPage();
          const route=role==='admin'?'/admin/reports':role==='student'?'/student/history':'/staff/food';
          const samples=[];
          for (let i=0;i<6;i++) {
            const response=await probe.goto(base+route);
            assert.equal(response.status(),200);
            assert.equal(probe.url(),base+route);
            assert.match(response.headers()['cache-control'],/no-store/);
            assert.match(response.headers()['content-security-policy'],/frame-ancestors 'none'/);
            if (i) samples.push(Math.round(await probe.evaluate(()=>performance.getEntriesByType('navigation')[0].responseEnd)));
          }
          timings[route]=samples;
          if (role==='student') {
            const denial=await probe.goto(base+'/admin/reports');
            assert.equal(denial.status(),403);
            assert.equal(await probe.innerText('h1'),'Access denied');
            await probe.screenshot({path:`${folder}/access-denied.png`});
            await probe.click('main a');
            await probe.waitForURL(base+'/student/dashboard');
          }
          await probe.close();
        }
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
            await page.goto(base+'/staff/food');
            const lunch=page.locator('.foodEntry').filter({hasText:'Lunch'});
            if (width===1440) {
              await lunch.locator('[name=prepared]').fill('10');
              await lunch.locator('[name=distributed]').fill('11');
              assert.equal(await lunch.evaluate(f=>f.checkValidity()),false);
              await lunch.locator('[name=distributed]').fill('9');
              assert.match(await lunch.innerText('output'),/1.000 kg · 10.0%/);
              await lunch.locator('textarea').fill('Smaller second servings today.');
              await lunch.locator('button').click();
              await page.waitForSelector('[role=status]');
            }
            assert.equal(await lunch.locator('[name=distributed]').inputValue(),'9.000');
            await capture('food-log');
            await page.goto(base+'/staff/demand?date='+process.env.OPEN_DATE);
            await capture('demand');
            assert.deepEqual(await page.locator('.rosterStats b').allTextContents(),
              [width===768?'0':width===320?'2':'1',width===768?'2':'1',width===320?'0':'1']);
            await page.selectOption('[name=filter]','SKIPPED');
            await page.fill('[name=q]','Meera');
            await page.click('.filters button');
            assert.equal(await page.locator('tbody tr').count(),width===768?2:1);
          } else {
            await page.goto(base+'/admin/reports');
            await page.waitForSelector('#weightPlot');
            await capture('food-report');
            await page.selectOption('[name=period]','DAILY');
            await page.selectOption('[name=meal]','Lunch');
            await page.click('.filters button');
            await page.waitForSelector('.mealReport');
            assert.equal(await page.locator('.mealReport').count(),1);
            assert.deepEqual(await page.locator('.foodTotals b').allTextContents(),['10.000 kg','9.000 kg','1.000 kg','10.0%']);
            if (width===1440) for (const format of ['pdf','xlsx']) {
              const [file]=await Promise.all([page.waitForEvent('download'),page.click(`a[href*="/reports/${format}"]`)]);
              assert.equal(await file.failure(),null);
              await file.saveAs(`target/sample-food-report.${format}`);
            }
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
        await page.goto(base+'/'+role+'/complaints');
        if (role==='student' && width===1440) {
          await page.selectOption('#ticket [name=category]',{label:'Hygiene'});
          await page.fill('#ticket [name=subject]','Dining hall washbasin');
          await page.fill('#ticket [name=description]','The soap dispenser near the entrance needs a refill.');
          await capture('new-complaint');
          await page.click('#ticket button');
          await page.waitForSelector('[role=status]');
        }
        if (role==='admin' && (width===1440 || width===320)) {
          await page.click('.respond summary');
          await page.selectOption('.respond [name=assigned]',{index:1});
          await page.selectOption('.respond [name=status]',width===1440?'IN_PROGRESS':'RESOLVED');
          await page.fill('.respond textarea',width===1440?'The kitchen team will check before dinner.':'The dispenser has been refilled.');
          await capture('complaint-response');
          await page.click('.respond button');
          await page.waitForSelector('[role=status]');
          await page.waitForSelector(width===1440?'.IN_PROGRESS':'.RESOLVED');
        }
        if (width===768) assert.match(await page.innerText('.ticket'),/before dinner/);
        await capture(role+'-complaints');
        if (width<=900) await page.click('#navToggle');
        await page.click('#inboxLink');
        await page.waitForSelector('#inbox');
        await capture(role+'-inbox');
        if (role==='student') {
          if (width===1440) {
            assert.equal(await page.innerText('#unreadBadge'),'3');
            await page.locator('.mail .mark').first().click();
            await page.waitForSelector('.seen');
            assert.equal(await page.innerText('#unreadBadge'),'2');
            await page.click('.seen .mark');
            await page.waitForSelector('.mail.fresh');
            assert.equal(await page.innerText('#unreadBadge'),'3');
          }
          await page.selectOption('[name=type]:is(select)','SELECTION_DEADLINE');
          await page.click('.jump button');
          assert.equal(await page.locator('.mail').count(),1);
          assert.match(await page.innerText('.mail'),/Choose or skip Breakfast/);
          if (width===320) {
            await page.click('form[action="/notifications/read-all"] button');
            await page.waitForSelector('[role=status]');
            await page.click('a[href*="unread=true"]');
            assert.equal(await page.locator('.mail').count(),0);
          }
        } else if (width===768) {
          assert.match(await page.innerText('.mailList'),role==='admin'?/New complaint/:/Assigned complaint/);
        }
        await page.goto(base+'/'+role+'/feedback');
        if (role==='student' && width===1440) {
          await page.selectOption('#review select',{index:1});
          for (const rating of [5,1,3]) {
            await page.click(`#review [name=rating][value="${rating}"]`);
            await page.hover('#review [name=rating][value="4"]');
            assert.equal(await page.locator('.starPicker .bi-star-fill:visible').count(),rating);
          }
          await page.fill('#review textarea','The dal was delicious. Please serve it again.');
          assert.equal(await page.locator('.starPicker .bi-star-fill:visible').count(),3);
          await capture('rate-meal');
          for (const w of [768,390,320]) {
            await page.setViewportSize({width:w,height:844});
            // Chart.js resizes its canvas asynchronously after the viewport changes.
            await page.waitForFunction(()=>document.querySelector('#ratings').clientWidth<=document.querySelector('.scoreChart').clientWidth);
            assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth),w);
            await page.screenshot({path:`${folder}/rate-meal-${w}.png`,fullPage:true});
          }
          await page.setViewportSize({width,height});
          await page.click('#review button');
          await page.waitForSelector('[role=status]');
        }
        await page.waitForSelector('#ratings');
        assert.match(await page.innerText('.reviewRow:first-of-type'),/delicious/);
        assert.equal(await page.locator('.reviewRow:first-of-type .stars i').count(),3);
        await capture(role+'-feedback');
        await page.selectOption('.filters [name=days]','7');
        await page.click('.filters button');
        assert.equal(await page.inputValue('[name=days]'),'7');
        await page.click('.pager a');
        await page.waitForSelector('.pager a:text("Previous")');
        if (role!=='admin') {
          await page.goto(base+'/'+role+'/collection');
          await page.click('#issue button');
          await page.waitForSelector('#qr:visible');
          await page.evaluate(()=>document.querySelector('#qr').decode());
          await capture(role+'-collection');
          if (role==='student') {
            if (width===1440) {
              await page.evaluate(()=>{
                navigator.mediaDevices.getUserMedia=async ()=>{ throw new DOMException('Denied','NotAllowedError'); };
              });
              await page.click('#camera');
              assert.match(await page.innerText('#cameraMessage'),/Camera unavailable/);
            }
            pass=await page.evaluate(()=>{
              const canvas=document.createElement('canvas');
              canvas.width=canvas.height=360;
              canvas.getContext('2d').drawImage(document.querySelector('#qr'),0,0);
              return canvas.toDataURL();
            });
          } else {
            await page.selectOption('#manual select',{index:1});
            await page.fill('#manual [name=reason]','Camera not available');
            await page.evaluate(()=>{window.confirm=()=>false;});
            await page.click('#manual button');
            assert.equal(await page.locator('#manual').count(),1);
            await page.click('#revoke button');
            await page.waitForSelector('[role=status]');
          }
        }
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
            await page.goto(base+'/admin/students/new');
            const walk={fullName:'Nila Roy',email:'walk'+process.env.BROWSER_RUN+'@example.test',phone:'9000000001',
              code:'MCA-WALK',department:'MCA',year:'2026',hostel:'North',room:'120',password:process.env.BROWSER_PASSWORD};
            for (const [key,value] of Object.entries(walk)) await page.fill(`[name=${key}]`,value);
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
    await page.fill('#email','staff'+process.env.BROWSER_RUN+'@example.test');
    await page.fill('#password',process.env.BROWSER_PASSWORD);
    await page.click('[type=submit]');
    await page.waitForURL(base+'/staff/dashboard');
    await page.goto(base+'/staff/collection');
    const camera = async data=>{
      navigator.mediaDevices.getUserMedia=async ()=>{
        const image=new Image();
        const bytes=Uint8Array.from(atob(data.split(',')[1]),c=>c.charCodeAt(0));
        image.src=URL.createObjectURL(new Blob([bytes],{type:'image/png'}));
        await image.decode();
        URL.revokeObjectURL(image.src);
        const canvas=document.createElement('canvas');
        canvas.width=canvas.height=360;
        const stream=canvas.captureStream(10);
        const draw=()=>canvas.getContext('2d').drawImage(image,0,0);
        draw();
        setInterval(draw,100);
        return stream;
      };
    };
    await page.click('#issue button');
    await page.waitForSelector('#qr:visible');
    await page.click('.qrSettings summary');
    await page.click('.qrSettings button');
    await page.waitForSelector('#qr:visible');
    const counter=await page.evaluate(async ()=>{
      const img=document.querySelector('#qr');
      await img.decode();
      const canvas=document.createElement('canvas');
      canvas.width=canvas.height=360;
      canvas.getContext('2d').drawImage(img,0,0);
      return canvas.toDataURL();
    });
    const resident=async prefix=>{
      const tab=await browser.newPage({viewport:{width:320,height:720}});
      await tab.goto(base+'/login');
      await tab.fill('#email',prefix+process.env.BROWSER_RUN+'@example.test');
      await tab.fill('#password',process.env.BROWSER_PASSWORD);
      await tab.click('[type=submit]');
      await tab.waitForURL(base+'/student/dashboard');
      await tab.goto(base+'/student/collection');
      return tab;
    };
    const selected=await resident('student');
    await selected.evaluate(camera,counter);
    await selected.click('#camera');
    await selected.waitForSelector('#confirmScan:visible');
    await selected.screenshot({path:`${folder}/confirm-320.png`,fullPage:true});
    await selected.click('#cancelScan');
    assert.match(await selected.innerText('#cameraMessage'),/No collection recorded/);
    await selected.close();
    await page.bringToFront();
    await page.evaluate(camera,pass);
    await page.click('#camera');
    await page.waitForSelector('[role=status]:has-text("Dinner collected"), [role=alert]',{timeout:10000}).catch(async err=>{
      console.error(await page.innerText('main'),errors);
      throw err;
    });
    assert.equal(await page.locator('[role=alert]').count(),0,await page.innerText('main'));
    assert.match(await page.innerText('[role=status]'),/Dinner collected.*Meera Patel/);
    assert.doesNotMatch(await page.innerText('#manual'),/Meera Patel/);
    await page.screenshot({path:`${folder}/verified-320.png`,fullPage:true});
    const walk=await resident('walk');
    assert.equal(await walk.locator('#camera,#issue,#scan').count(),0);
    assert.match(await walk.innerText('main'),/did not select/);
    await walk.screenshot({path:`${folder}/manual-only-320.png`,fullPage:true});
    await page.bringToFront();
    assert.match(await page.innerText('#manual'),/Nila Roy · NOT SELECTED/);
    await page.selectOption('#manual select',{index:1});
    await page.fill('#manual [name=reason]','Spare portion available');
    await page.click('#manual button');
    await page.waitForSelector('[role=status]:has-text("Nila Roy")');
    assert.match(await page.innerText('[role=status]'),/Dinner collected.*Nila Roy/);
    await walk.goto(base+'/student/history');
    assert.match(await walk.innerText('tbody'),/COLLECTED/);
    assert.match(await walk.innerText('tbody'),/MANUAL/);
    await walk.close();
    assert.deepEqual(errors,[]);
    fs.writeFileSync('target/phase-9-timings.json',JSON.stringify(timings,null,2));
  } finally {
    await browser.close();
  }
})().catch(e=>{ console.error(e); process.exitCode=1; });
