// The engine owns Ethernet links. The rack stores only placement and cable segments.
const aulaRackSlots = 4;
const aulaPatchPorts = 8;
const aulaRackKinds = new Set(['switch', 'poeswitch', 'l3switch']);
var aulaPhysical = aulaEmptyPhysical();
let aulaPhysicalOpen = false;

function aulaEmptyPhysical() {
 return {version: 1, rack: Array(aulaRackSlots).fill(null), runs: Array(aulaPatchPorts).fill(null)};
}

function aulaMountedSwitch(id) {
 return aulaRackKinds.has(sim.getDevice(id)?.kind);
}

function aulaPhysicalPort(endpoint) {
 if (typeof endpoint?.deviceId !== 'string' || typeof endpoint?.port !== 'string') return false;
 const device = sim.getDevice(endpoint.deviceId);
 if (!device || !Object.hasOwn(device.config.interfaces, endpoint.port)) return false;
 const port = device.config.interfaces[endpoint.port];
 return !/^(Vlan|Loopback|Tunnel|Port-channel|Null|Wireless)/i.test(port.name) && !port.name.includes('.') && port.features?.mediaType !== 'sfp';
}

function aulaSamePort(a, b) {
 return Boolean(a && b && a.deviceId === b.deviceId && a.port === b.port);
}

function aulaRackLink(run) {
 if (!run?.linkId) return null;
 return sim.lab.links.find(link => link.id === run.linkId &&
  ((aulaSamePort(link.a, run.room) && aulaSamePort(link.b, run.rack)) ||
   (aulaSamePort(link.b, run.room) && aulaSamePort(link.a, run.rack)))) || null;
}

function aulaCleanPhysical(saved) {
 const result = aulaEmptyPhysical();
 if (saved?.version !== 1) return result;
 const mounted = new Set();
 for (let slot = 0; slot < aulaRackSlots; slot++) {
  const id = saved.rack?.[slot];
  if (typeof id === 'string' && !mounted.has(id) && aulaMountedSwitch(id)) {
   result.rack[slot] = id;
   mounted.add(id);
  }
 }
 const used = [], usedLinks = new Set();
 const endpoint = port => ({deviceId: port.deviceId, port: port.port});
 for (let index = 0; index < aulaPatchPorts; index++) {
  const run = saved.runs?.[index];
  if (!run) continue;
  const room = aulaPhysicalPort(run.room) && !used.some(port => aulaSamePort(port, run.room)) ? endpoint(run.room) : null;
  let rack = aulaPhysicalPort(run.rack) && mounted.has(run.rack.deviceId)
   && room?.deviceId !== run.rack.deviceId && !used.some(port => aulaSamePort(port, run.rack)) ? endpoint(run.rack) : null;
  const fixed = run.fixed === true;
  const link = fixed && room && rack && !usedLinks.has(run.linkId) ? aulaRackLink({room, rack, linkId: run.linkId}) : null;
  // Deleting an Ethernet link in the diagram unplugs its rack patch lead.
  if (!link && (run.linkId || (room && rack && fixed))) rack = null;
  if (link) usedLinks.add(link.id);
  if (room) used.push(room);
  if (rack) used.push(rack);
  if (room || rack || fixed) result.runs[index] = {room, rack, fixed, linkId: link?.id ?? null};
 }
 return result;
}

function aulaSavePhysical(doc) {
 if (!aulaPhysical) return;
 aulaPhysical = aulaCleanPhysical(aulaPhysical);
 if (aulaPhysical.rack.some(Boolean) || aulaPhysical.runs.some(Boolean)) doc.aulaPhysical = aulaPhysical;
}

function aulaLoadPhysical(doc) {
 aulaPhysical = aulaCleanPhysical(doc.aulaPhysical);
 if (aulaPhysicalOpen) aulaRenderPhysical();
}

function aulaUpdateRun(index, changes) {
 aulaPhysical = aulaCleanPhysical(aulaPhysical);
 const previous = aulaPhysical.runs[index];
 const next = {room: null, rack: null, fixed: false, ...previous, ...changes, linkId: null};
 const oldLink = aulaRackLink(previous);
 if (next.room && next.rack && next.room.deviceId === next.rack.deviceId) throw Error('El recorrido debe conectar dos equipos distintos.');
 for (const endpoint of [next.room, next.rack].filter(Boolean)) {
  if (aulaPhysical.runs.some((run, other) => other !== index &&
    (aulaSamePort(endpoint, run?.room) || aulaSamePort(endpoint, run?.rack)))) throw Error('Ese puerto ya está reservado en otra toma.');
  const alreadySelected = aulaSamePort(endpoint, previous?.room) || aulaSamePort(endpoint, previous?.rack);
  if ((!alreadySelected || (next.room && next.rack && next.fixed)) && sim.lab.links.some(link => link.id !== oldLink?.id &&
    (aulaSamePort(link.a, endpoint) || aulaSamePort(link.b, endpoint)))) throw Error('Ese puerto ya tiene un cable en la vista lógica.');
 }
 if (next.room && next.rack && next.fixed && !oldLink && sim.lab.links.length >= 300) throw Error('El laboratorio admite hasta 300 enlaces.');
 transaction(() => {
  if (oldLink) sim.disconnect(oldLink.id);
  if (next.room && next.rack && next.fixed) next.linkId = sim.connect(next.room, next.rack).id;
  aulaPhysical.runs[index] = next.room || next.rack || next.fixed ? next : null;
 });
}

function aulaChangeRack(slot, id) {
 if (id && (!aulaMountedSwitch(id) || aulaPhysical.rack.includes(id))) throw Error('Elige un switch libre.');
 const previous = aulaPhysical.rack[slot];
 if (previous && aulaPhysical.runs.some(run => run?.rack?.deviceId === previous)) {
  throw Error('Retira los latiguillos del switch antes de sacarlo del armario.');
 }
 transaction(() => { aulaPhysical.rack[slot] = id || null; });
}

function aulaElement(tag, text, className) {
 const element = document.createElement(tag);
 if (text) element.textContent = text;
 if (className) element.className = className;
 return element;
}

function aulaSelect(label, empty, values, active, change) {
 const select = aulaElement('select');
 select.setAttribute('aria-label', label);
 select.add(new Option(empty, ''));
 for (const item of values) select.add(new Option(item.label, item.value));
 select.value = active;
 select.addEventListener('change', () => aulaPhysicalAction(() => change(select.value), label));
 return select;
}

function aulaPhysicalAction(change, label) {
 let error = '';
 try { change(); } catch (issue) { error = issue.message; }
 aulaRenderPhysical();
 if (error) $('#aula-physical-status').textContent = error;
 [...$('#aula-physical').querySelectorAll('select, input')].find(el => el.getAttribute('aria-label') === label)?.focus();
}

function aulaPorts(rackSide) {
 return sim.lab.devices.filter(device => !rackSide || aulaPhysical.rack.includes(device.id))
  .flatMap(device => Object.keys(device.config.interfaces).map(port => ({deviceId: device.id, port}))
   .filter(aulaPhysicalPort).map(endpoint => ({
    label: device.config.hostname + ' · ' + endpoint.port,
    value: JSON.stringify(endpoint)
   })));
}

function aulaRenderPhysical() {
 aulaPhysical = aulaCleanPhysical(aulaPhysical);
 const devices = sim.lab.devices.filter(device => aulaMountedSwitch(device.id));
 const rack = $('#aula-physical-rack');
 const slots = aulaPhysical.rack.map((id, index) => {
  const row = aulaElement('li');
  const label = 'Posición U' + (index + 2);
  row.append(aulaElement('span', 'U' + (index + 2)),
   aulaSelect(label, 'Posición vacía', devices.filter(device => device.id === id || !aulaPhysical.rack.includes(device.id))
    .map(device => ({label: device.config.hostname, value: device.id})), id || '', value => aulaChangeRack(index, value)));
  return row;
 });
 rack.replaceChildren(...slots);
 const leftPorts = aulaPorts(false), rightPorts = aulaPorts(true);
 const tbody = $('#aula-physical-runs');
 tbody.replaceChildren(...aulaPhysical.runs.map((run, index) => {
  const number = String(index + 1).padStart(2, '0');
  const row = aulaElement('tr');
  const label = aulaElement('th', 'T' + number + ' ↔ PP' + number);
  label.scope = 'row';
  row.append(label);
  const room = aulaElement('td');
  room.append(aulaSelect('Equipo de la toma T' + number, 'Sin latiguillo', leftPorts, run?.room ? JSON.stringify(run.room) : '',
   value => aulaUpdateRun(index, {room: value ? JSON.parse(value) : null})));
  const fixed = aulaElement('td'), checkbox = aulaElement('input');
  checkbox.type = 'checkbox';
  checkbox.checked = run?.fixed === true;
  const fixedLabel = 'Cable fijo T' + number + ' a PP' + number;
  checkbox.setAttribute('aria-label', fixedLabel);
  checkbox.addEventListener('change', () => aulaPhysicalAction(() => aulaUpdateRun(index, {fixed: checkbox.checked}), fixedLabel));
  fixed.append(checkbox);
  const patch = aulaElement('td');
  patch.append(aulaSelect('Puerto de switch para PP' + number, 'Sin latiguillo', rightPorts, run?.rack ? JSON.stringify(run.rack) : '',
   value => aulaUpdateRun(index, {rack: value ? JSON.parse(value) : null})));
  const link = aulaRackLink(run);
  const state = link ? connectionState(link).up ? 'Operativo' : 'Cableado · enlace caído' : run ? 'Incompleto' : 'Libre';
  row.append(room, fixed, patch, aulaElement('td', state, link && connectionState(link).up ? 'aula-physical-up' : ''));
  return row;
 }));
 const direct = $('#aula-physical-direct');
 const managed = new Set(aulaPhysical.runs.map(run => run?.linkId));
 const links = sim.lab.links.filter(link => !managed.has(link.id));
 direct.hidden = !links.length;
 $('#aula-physical-links').replaceChildren(...links.map(link => {
  const row = aulaElement('li');
  const name = endpoint => sim.getDevice(endpoint.deviceId)?.config.hostname + ' · ' + endpoint.port;
  const remove = aulaElement('button', 'Retirar cable', 'btn');
  remove.type = 'button';
  remove.onclick = () => aulaPhysicalAction(() => transaction(() => sim.disconnect(link.id)));
  row.append(aulaElement('span', name(link.a) + ' ↔ ' + name(link.b)), remove);
  return row;
 }));
 $('#aula-physical-status').textContent = '';
}

const aulaPhysicalPanel = aulaElement('section');
aulaPhysicalPanel.id = 'aula-physical';
aulaPhysicalPanel.hidden = true;
aulaPhysicalPanel.innerHTML = `
 <h2>Montaje físico</h2>
 <p>Añade los equipos desde la paleta. Monta un switch en el armario y completa los tres tramos de una toma para crear el enlace en el diagrama.</p>
 <div class="aula-rack"><h3>Armario del aula</h3><div class="aula-patch-unit"><span>U1</span> Panel de parcheo PP01–PP08</div>
 <ol id="aula-physical-rack"></ol></div>
 <p id="aula-physical-status" role="status"></p>
 <div class="aula-physical-scroll"><table><caption>Tomas del aula y panel de parcheo</caption><thead><tr>
 <th scope="col">Toma y panel</th><th scope="col">Latiguillo del equipo</th><th scope="col">Cable fijo</th>
 <th scope="col">Latiguillo al switch</th><th scope="col">Estado</th>
 </tr></thead><tbody id="aula-physical-runs"></tbody></table></div>
 <div id="aula-physical-direct" hidden><h3>Cables directos</h3><ul id="aula-physical-links"></ul></div>`;
const aulaPhysicalToggle = aulaElement('button', 'Montaje físico', 'btn');
aulaPhysicalToggle.type = 'button';
aulaPhysicalToggle.setAttribute('aria-controls', 'aula-physical');
aulaPhysicalToggle.setAttribute('aria-expanded', 'false');
aulaPhysicalToggle.onclick = () => {
 aulaPhysicalOpen = !aulaPhysicalOpen;
 aulaPhysicalToggle.textContent = aulaPhysicalOpen ? 'Vista lógica' : 'Montaje físico';
 aulaPhysicalToggle.setAttribute('aria-expanded', String(aulaPhysicalOpen));
 aulaPhysicalPanel.hidden = !aulaPhysicalOpen;
 $('#diagram-workspace').hidden = aulaPhysicalOpen;
 if (aulaPhysicalOpen) aulaRenderPhysical();
 else dirty = true;
};
$('#diagram-workspace').before(aulaPhysicalPanel);
$('.editor-toolbar > div:first-child').prepend(aulaPhysicalToggle);
let aulaPhysicalRenderQueued = false;
sim.subscribe(() => {
 if (!aulaPhysicalOpen || aulaPhysicalRenderQueued) return;
 aulaPhysicalRenderQueued = true;
 queueMicrotask(() => {
  aulaPhysicalRenderQueued = false;
  if (aulaPhysicalOpen && !aulaPhysicalPanel.contains(document.activeElement)) aulaRenderPhysical();
 });
});
