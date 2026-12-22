#!/usr/bin/env python3
"""Fetch a pinned simulator separately; do not bundle upstream code in app/source ZIPs."""
from pathlib import Path
import base64, hashlib, json, os, re, sys, urllib.request
COMMIT='a1d742dde546168984c795c61a4a16406efdd216'
SHA='301be4494ec91cd03b3993e8d5c4aada63ee1ee1501866001d2d1780b8da0292'
URL=f'https://raw.githubusercontent.com/agent6/NetworkSim/{COMMIT}/index.html'
ROOT=Path(__file__).resolve().parent.parent

def adapt(text):
    def replace(old,new):
        nonlocal text
        if text.count(old)!=1:raise ValueError('La versión del motor no coincide con la integración: '+old[:60])
        text=text.replace(old,new)
    # Disable cross-session local workspace, automatic catalogue routes and solutions.
    begin=text.index('  function persistWorkspace() {')
    end=text.index('  function restoreWorkspace()',begin)
    text=text[:begin]+'  function persistWorkspace() { return true; }\n'+text[end:]
    replace('  restoreWorkspace();','  // Workspaces are supplied by the authenticated exam session.')
    replace('  setupCatalogPermalinks(dialog, openCatalogLab, closeDialog);','  // No built-in catalogues or reference solutions in exams.')
    replace('  var projectFavicon = document.createElement("link");','  var projectFavicon = document.createElement("link");')
    text=text.replace('  document.head.append(projectFavicon);','  // No upstream application favicon in the exam view.')
    replace('>NetworkSim</span>','>Laboratorio de redes</span>')
    text=text.replace('<title>NetworkSim — Network laboratory</title>','<title>Laboratorio de redes · Aula</title>')
    logo='<div class="flex h-9 w-9 shrink-0 items-center justify-center"><span class="brand-logo" style="--brand-image: url(\'${networksim_logo_default}\')" aria-hidden="true"></span></div>'
    replace(logo,'')
    # Keep the original license/font comments intact; change only visible application chrome.
    css=(ROOT/'scripts/network/theme.css').read_text()
    replace('</style>\n</head>','</style><style>'+css+'</style>\n</head>')
    # Connect is an in-memory operation. Invoke it directly so the frame can
    # retain its ban on browser form submission.
    replace('<button class="btn-primary" form="connection-form" id="connect-submit">',
            '<button type="button" class="btn-primary" id="connect-submit">')
    replace('    $("#connection-form").addEventListener("submit", (event4) => {\n      event4.preventDefault();',
            '    $("#connect-submit").addEventListener("click", () => {')
    # The embedded HTTP client cannot read an iframe DOM inside an opaque sandbox.
    # Use one fixed, hash-authorized link bridge instead; simulated pages cannot run their own scripts.
    http_script=(ROOT/'scripts/network/http-links.js').read_text().strip()
    http_hash=base64.b64encode(hashlib.sha256(http_script.encode()).digest()).decode()
    replace('id="browser-page" title="Simulated website" sandbox="allow-same-origin"','id="browser-page" title="Simulated website" sandbox="allow-scripts"')
    begin=text.index('    frame2.addEventListener(\n      "load",')
    end=text.index('    $("#browser-form").addEventListener',begin)
    text=text[:begin]+'''    const aulaBrowserMessage = event => {
      if (!frame2.isConnected) { window.removeEventListener("message", aulaBrowserMessage); return; }
      if (event.source !== frame2.contentWindow || event.origin !== "null" || event.data?.kind !== "aula-simulated-http" || typeof event.data.url !== "string" || event.data.url.length > 2048) return;
      try { visit3(new URL(event.data.url, currentURL).href); } catch {}
    };
    window.addEventListener("message", aulaBrowserMessage);
'''+text[end:]
    begin=text.index('  function safePage(')
    end=text.index('  function capabilitiesDialog()',begin)
    page=text[begin:end]
    page=page.replace("content=\"default-src 'none'; style-src", "content=\"default-src 'none'; script-src 'sha256-"+http_hash+"'; style-src")
    page=page.replace('${dom.body.innerHTML}</body>', '${dom.body.innerHTML}<script>${aulaHttpLinkScript}<\\/script></body>')
    text=text[:begin]+page+text[end:]
    # These forms collect local simulator values. Dispatch only their existing
    # JavaScript handlers, without granting the frame browser form submission.
    local_forms = """
  const aulaLocalFormSelector = '#dialog-form, #browser-form, form[data-snmp-receiver]';
  function aulaSubmitLocalForm(form) {
    if (form.reportValidity()) {
      form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    }
  }
  document.addEventListener('click', event => {
    const button = event.target.closest?.('button');
    const form = button?.form;
    if (event.defaultPrevented || button?.type !== 'submit' || button.disabled
        || !form?.matches(aulaLocalFormSelector)) return;
    event.preventDefault();
    aulaSubmitLocalForm(form);
  }, true);
  document.addEventListener('keydown', event => {
    const field = event.target;
    if (event.defaultPrevented || event.isComposing || event.key !== 'Enter'
        || !field.matches?.('input:is(:not([type]), [type="text"], [type="url"], [type="number"], [type="password"])')
        || !field.form?.matches(aulaLocalFormSelector)) return;
    const submit = Array.from(field.form.elements).find(control => control.type === 'submit');
    if (!submit || submit.disabled) return;
    event.preventDefault();
    aulaSubmitLocalForm(field.form);
  }, true);
"""
    replace('    doc.view = { ...viewport };\n    return doc;',
            '    doc.view = { ...viewport };\n    aulaSavePhysical(doc);\n    return doc;')
    replace('    sim.load(doc);\n    restoreView(doc);\n    selected3.clear();',
            '    sim.load(doc);\n    aulaLoadPhysical(doc);\n    restoreView(doc);\n    selected3.clear();')
    physical=(ROOT/'scripts/network/physical.js').read_text()
    bridge='const aulaHttpLinkScript='+json.dumps(http_script)+';\n'+local_forms+physical+'\n'+(ROOT/'scripts/network/bridge.js').read_text()
    replace('  requestAnimationFrame(frame);\n})();',bridge+'\n  requestAnimationFrame(frame);\n})();')
    return text

def main():
    import argparse
    p=argparse.ArgumentParser();p.add_argument('--original',type=Path,help='Use an already downloaded original index.html with verified SHA-256.');args=p.parse_args()
    folder=ROOT/'config/network-engine';folder.mkdir(parents=True,exist_ok=True)
    if args.original:data=args.original.read_bytes()
    else:
        print('Descargando la versión fijada del simulador…')
        with urllib.request.urlopen(URL,timeout=60) as r:data=r.read(16*1024*1024+1)
    if len(data)>16*1024*1024 or hashlib.sha256(data).hexdigest()!=SHA:raise ValueError('El archivo no coincide con la versión verificada. No se ha sustituido el motor.')
    output=adapt(data.decode('utf-8'))
    target=folder/'index.html';temp=folder/'.index.tmp'
    temp.write_text(output,encoding='utf-8');temp.chmod(0o600);os.replace(temp,target)
    (folder/'version.json').write_text(json.dumps({'upstream':'agent6/NetworkSim','commit':COMMIT,'sourceSha256':SHA,'integration':'montaje-fisico-1'},indent=2)+'\n')
    print('Preparado el laboratorio de redes. No hace falta recompilar ni reiniciar la app.')
if __name__=='__main__':
    try:main()
    except Exception as e:print('No se pudo preparar el motor: '+str(e),file=sys.stderr);sys.exit(1)
