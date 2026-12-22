const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { JSDOM } = require('jsdom');
const root = path.join(__dirname, '../src/main/resources/static');
const html = fs.readFileSync(path.join(root, 'index.html'), 'utf8');
const read = file => fs.readFileSync(path.join(root, file), 'utf8');
const storageKey = 'exam-workspace:/aula/principal:theme';

async function open(policy, stored) {
 const {window: win} = new JSDOM(html, {url: 'https://aula.test/aula/principal/', runScripts: 'outside-only'});
 win.Aula = {base: '/aula/principal', url: value => '/aula/principal' + value};
 win.fetch = async url => {
  assert.equal(url, '/aula/principal/api/appearance');
  return {ok: true, json: async () => ({theme: policy})};
 };
 if (stored) win.sessionStorage.setItem(storageKey, stored);
 win.eval("const $=id=>document.getElementById(id); let mode='development',busy=false;\n"
  + ['session-client.js', 'execution.js', 'appearance.js'].map(read).join('\n'));
 await new Promise(resolve => setImmediate(resolve));
 return win;
}

(async()=>{
 let win = await open('both');
 try {
  const page = win.document;
  const gear = page.getElementById('execution-options'), select = page.getElementById('student-appearance');
  assert.equal(gear.hidden, false);
  assert.equal(page.getElementById('code-wrap-option').hidden, true);
  assert.equal(page.getElementById('student-appearance-option').hidden, false);
  assert.equal(page.documentElement.dataset.studentTheme, 'light');
  select.value = 'dark';
  select.dispatchEvent(new win.Event('change'));
  assert.equal(page.documentElement.dataset.studentTheme, 'dark');
  win.eval("mode='python'; renderExecutionOptions()");
  assert.equal(select.value, 'dark');
  assert.equal(win.sessionStorage.getItem(storageKey), 'dark');
 } finally { win.close(); }
 win=await open('both','dark');
 try {
  assert.equal(win.document.documentElement.dataset.studentTheme,'dark');
  win.clearWorkspacePreferences();
  assert.equal(win.sessionStorage.getItem(storageKey),null);
 } finally { win.close(); }
 win=await open('light','dark');
 try {
  assert.equal(win.document.documentElement.dataset.studentTheme,'light');
  assert.equal(win.document.getElementById('student-appearance-option').hidden,true);
  assert.equal(win.document.getElementById('execution-options').hidden,true);
 } finally { win.close(); }
 console.log('OK: política del aula, selector, cambio de tarea, recarga y limpieza de sesión.');
})().catch(error=>{console.error(error);process.exitCode=1;});
