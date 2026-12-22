const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { JSDOM } = require('jsdom');

const root = path.join(__dirname, '../src/main/resources/static');
const { window } = new JSDOM('<textarea id="html"></textarea>', {
    runScripts: 'outside-only',
    pretendToBeVisual: true
});
for (const file of ['vendor/highlight.min.js', 'syntax-colors.js']) {
    window.eval(fs.readFileSync(path.join(root, file), 'utf8'));
}
const editor = window.document.getElementById('html');
const paint = window.document.querySelector('.syntax-paint');
const frame = () => new Promise(resolve => window.requestAnimationFrame(resolve));
const highlighted = () => [...paint.querySelectorAll('.hljs-tag.bracket-match')];
const source = '<DIV class="panel > uno">\n<div id="inner">x</div><br><item />\n'
    + '<!-- <div></div> --><textarea><span></span></textarea>'
    + '<script>const html = "<aside></aside>";</script>\n</DIV>';

async function select(from, to = from, event = 'click') {
    editor.setSelectionRange(from, to);
    editor.dispatchEvent(new window.Event(event));
    await frame();
}

async function run() {
    editor.value = source;
    editor.dispatchEvent(new window.Event('input'));
    editor.focus();
    await frame();
    const initialMarkup = paint.innerHTML;
    const inner = source.indexOf('<div id');
    const innerClosing = source.indexOf('</div>');
    await select(source.indexOf('> uno'), undefined, 'click');
    assert.deepEqual(highlighted().map(t => t.textContent), ['<DIV class="panel > uno">', '</DIV>']);
    await select(inner + 2);
    assert.deepEqual(highlighted().map(t => t.textContent), ['<div id="inner">', '</div>']);
    await select(innerClosing, innerClosing + '</div>'.length, 'select');
    assert.deepEqual(highlighted().map(t => t.textContent), ['<div id="inner">', '</div>']);
    await select(innerClosing + 2, innerClosing + 5, 'select');
    assert.equal(highlighted().length, 2);
    for (const offset of [0, inner, innerClosing, innerClosing + '</div>'.length,
        source.indexOf('<br>') + 2, source.indexOf('<item') + 2,
        source.indexOf('<!-- <div>') + 7, source.indexOf('<span>') + 2,
        source.indexOf('<aside>') + 2, source.length]) {
        await select(offset);
        assert.equal(highlighted().length, 0, 'Unexpected pair at ' + offset);
    }
    await select(inner, innerClosing + 6, 'select');
    assert.equal(highlighted().length, 0);
    await select(source.lastIndexOf('</DIV>') + 3);
    assert.equal(highlighted().length, 2);
    editor.blur();
    await frame();
    assert.equal(paint.innerHTML, initialMarkup);
    assert.equal(editor.value, source);
    console.log('OK: parejas HTML, anidación, atributos, límites de cursor y selección, estilo inactivo y texto intactos.');
}
run().catch(error => { console.error(error); process.exitCode = 1; }).finally(() => window.close());
