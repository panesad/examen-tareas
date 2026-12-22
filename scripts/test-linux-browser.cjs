/* Optional real-browser integration used by smoke-linux.py with a fake runtime. */
const {chromium}=require('playwright-core'),fs=require('fs'),assert=require('assert');
(async()=>{
 const fixture=JSON.parse(fs.readFileSync(0,'utf8'));
 const browser=await chromium.launch({executablePath:process.env.CHROMIUM||'/usr/bin/chromium',headless:true,args:['--no-sandbox']});
 try{
  const page=await browser.newPage({viewport:{width:1400,height:1000}}),errors=[];page.on('pageerror',e=>errors.push(e.message));page.on('dialog',d=>d.accept());
  await page.goto(fixture.url+'/entry.html');await page.locator('#name').fill('browser');await page.locator('#enter').click();await page.waitForURL(fixture.url+'/');
  await page.locator('#linux-lab').waitFor({state:'visible'});const frame=page.frameLocator('#linux-frame');await frame.locator('#terminal-status').filter({hasText:'Conectado'}).waitFor();assert(await frame.locator('.xterm-screen').isVisible());
  assert(await page.locator('#run').isHidden());assert(await page.locator('#analyze').isHidden());assert(await page.locator('#console-panel').isHidden());
  const child=page.frames().find(f=>f.url().includes('linux-terminal.html'));
  await child.evaluate(()=>terminal.paste('EJERCICIO\r'));await page.waitForTimeout(600);
  await page.locator('#submit-preview').click();await page.locator('#submission-dialog').waitFor({state:'visible'});await page.locator('#send-submission').click();await page.locator('#submission-status').filter({hasText:'guardada'}).waitFor();await page.locator('#close-submission').click();
  await page.reload();await frame.locator('#terminal-status').filter({hasText:'Conectado'}).waitFor();
  await frame.locator('#reset').click();await frame.locator('#terminal-status').filter({hasText:'Conectado'}).waitFor();await frame.locator('#restore').click();await frame.locator('#terminal-status').filter({hasText:'Conectado'}).waitFor();
  assert.deepEqual(errors,[]);console.log('OK Chromium: terminal xterm visible, CSP, entrada, envío, recarga, reset y recuperación; sin errores JavaScript.');
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exit(1)});
