const {chromium}=require('playwright-core');
const {pathToFileURL}=require('node:url');
(async()=>{
  const browser=await chromium.launch({channel:'chrome'});
  try {
    const page=await browser.newPage();
    await page.goto(pathToFileURL('target/print-report.html').href);
    await page.evaluate(()=>document.fonts.ready);
    await page.pdf({path:'docs/final/HostelBite.pdf',preferCSSPageSize:true,printBackground:true,
      displayHeaderFooter:true,outline:true,tagged:true,
      headerTemplate:'<div style="font:10px Arial;color:#047857;padding-left:20mm">HOSTELBITE &nbsp; / &nbsp; MCA PROJECT REPORT</div>',
      footerTemplate:'<div style="font:10px Arial;color:#047857;width:100%;text-align:right;padding-right:20mm">RELEASE 1.0.0 &nbsp; / &nbsp; <span class="pageNumber"></span></div>'});
  } finally {await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1});
