import { operations, deref, typeLabel, options, shape } from './spec.js';
import { bodiesOf, freeBodies, encode } from './body.js';
import { schemeOf, requirementsOf, authChoices, applyAuth, WSSE } from './auth.js';
import { h, initTheme, dropdown } from './ui.js';
import { readEvents } from './sse.js';
import { INTROSPECTION, graphqlOperations, highlightGraphql } from './graphql.js';
import { soapOperations, addUsernameToken, faultOf, formatXml, highlightXml, parseXml } from './soap.js';

const $ = id => document.getElementById(id);
const AUTH_KEY = 'apivision.auth';
const secrets = JSON.parse(sessionStorage.getItem(AUTH_KEY) ?? '{}');
const requests = [];
const closed = new Set();
let spec;
let open = [];
let current;
let drafts = 0;
let loggedIn = false;
/** Why GraphQL or SOAP operations are missing, when the application has them but they could not be read. */
const notes = [];
/** GraphQL or SOAP descriptions the application refused to hand out without credentials. */
let locked = [];

const byId = id => requests.find(r => r.id === id);
const active = () => byId(current);
const short = method => (method === 'DELETE' ? 'DEL' : method);
const row = (k, v = '', d = '', on = true, extra = {}) => ({ k, v, d, on, ...extra });
/** The mark and the folder of each kind of GraphQL operation. */
const GRAPHQL_KINDS = { query: ['QRY', 'GraphQL queries'], mutation: ['MUT', 'GraphQL mutations'], subscription: ['SUB', 'GraphQL subscriptions'] };
const streams = r => r.gql?.kind === 'subscription';
/** What a request is marked with in lists: the HTTP method, the kind of GraphQL operation, or SOAP. */
const verb = r => {
  const mark = r.gql ? GRAPHQL_KINDS[r.gql.kind][0] : r.soap ? 'SOAP' : short(r.method);
  return h('span', { class: `verb m-${r.gql || r.soap ? mark : r.method}` }, mark);
};
/** The description behind a request, whichever kind of document it came from. */
const about = r => r.op ?? r.gql ?? r.soap;
/** The application's CSRF header, when the workspace is behind its log in. */
async function csrfHeader() {
  if (!loggedIn) return {};
  const res = await fetch('options.json');
  const { header, token } = res.ok ? await res.json() : {};
  return token ? { [header]: token } : {};
}
const parseJson = text => { try { return JSON.parse(text); } catch { return undefined; } };

// ---------- model ----------

/** The response type the operation promises, so Accept matches what the application returns. */
function acceptOf(op) {
  const ok = Object.entries(op?.responses ?? {}).find(([code]) => code.startsWith('2'));
  return Object.keys(deref(spec, ok?.[1]).content ?? {})[0] ?? '*/*';
}

/** The server the document names, or the one serving this page. The address line shows it as ${base_url}. */
const baseUrl = () => new URL(spec.servers?.[0]?.url ?? '/', location.origin).href.replace(/\/$/, '');

function makeRequest(op, id = op.key) {
  const base = baseUrl();
  const note = p => p.description ?? `${typeLabel(spec, p.schema)}${p.required ? ', required' : ''}`;
  const toRow = p => row(p.name, '', note(p), Boolean(p.required), { required: p.required, choices: options(spec, p.schema) });
  const declared = op?.parameters ?? [];
  const bodies = op ? bodiesOf(spec, op) : freeBodies();
  return {
    id, op,
    name: op ? op.summary || op.path : 'New request',
    folder: op ? op.tag : 'Drafts',
    method: op?.method ?? 'GET',
    path: base + (op?.path ?? '/'),
    pathRows: declared.filter(p => p.in === 'path').map(toRow),
    params: declared.filter(p => p.in === 'query').map(toRow),
    headers: [row('Accept', acceptOf(op), 'Response format'), ...declared.filter(p => p.in === 'header').map(toRow)],
    auth: requirementsOf(spec, op)[0]?.join(' + ') ?? 'none',
    challenged: false,
    bodies,
    bodyAt: 0,
    checks: [
      { id: 'ok', label: 'Status is successful (200 to 299)', on: true },
      { id: 'fast', label: 'Response takes less than 300 ms', on: true },
      { id: 'json', label: 'Body is valid JSON or empty', on: acceptOf(op) === '*/*' || /json/.test(acceptOf(op)) },
    ],
    section: bodies.length && op ? 'Body' : 'Params',
    view: 'Pretty',
    res: null,
    sending: null,
  };
}

/** A GraphQL operation is a POST of its document and variables to one address. */
function makeGraphqlRequest(gql, path) {
  return {
    ...makeRequest(null, `graphql ${gql.kind} ${gql.name}`),
    gql,
    name: gql.name,
    folder: GRAPHQL_KINDS[gql.kind][1],
    method: 'POST',
    path: baseUrl() + path,
    headers: [row('Accept', gql.kind === 'subscription' ? 'text/event-stream' : 'application/json', 'Response format')],
    auth: 'none',
    bodies: [],
    query: { kind: 'graphql', text: gql.query },
    variables: { kind: 'json', text: gql.variables },
    checks: [
      { id: 'ok', label: 'Status is successful (200 to 299)', on: true },
      { id: 'errors', label: 'Response has no GraphQL errors', on: true },
      // A subscription stays open, so how long it takes says nothing.
      ...(gql.kind === 'subscription' ? [] : [{ id: 'fast', label: 'Response takes less than 300 ms', on: true }]),
    ],
    section: 'Query',
  };
}

/** A SOAP operation is a POST of an XML envelope to the service's address. */
function makeSoapRequest(soap) {
  // A WSDL may name the service in full or from the application's root. Either way it is called on this server.
  const address = /^https?:/i.test(soap.address) ? location.origin + new URL(soap.address).pathname : baseUrl() + soap.address;
  return {
    ...makeRequest(null, `soap ${soap.service} ${soap.name}`),
    soap,
    name: soap.name,
    folder: `SOAP ${soap.service}`,
    method: 'POST',
    path: address,
    headers: soap.headers.map(([k, v]) => row(k, v, `SOAP ${soap.version}`)),
    auth: 'none',
    bodies: [],
    envelope: { kind: 'xml', text: soap.envelope },
    checks: [
      { id: 'ok', label: 'Status is successful (200 to 299)', on: true },
      { id: 'fault', label: 'Response is not a SOAP fault', on: true },
      { id: 'fast', label: 'Response takes less than 300 ms', on: true },
    ],
    section: 'Envelope',
  };
}

/** How many errors a GraphQL answer reports. It reports them with a successful status. */
const errorsOf = r => (r.gql ? [r.res?.json ?? []].flat().flatMap(answer => answer?.errors ?? []) : []);
const errorCount = r => errorsOf(r).length;

/** True when the request no longer matches what the document describes, so nothing can be ruled out. */
const isCustom = r => !r.op || r.method !== r.op.method;

/** Why a section does not apply to this request, or null when it does. */
function unavailable(r, section) {
  if (section === 'Params' && !isCustom(r) && !r.params.length && !pathRowsInUse(r).length) return 'This endpoint takes no parameters.';
  if (section === 'Body' && !isCustom(r) && !r.bodies.length) return 'This endpoint takes no request body.';
  if (section === 'Authorization' && r.op && !r.challenged && !requirementsOf(spec, r.op).length) return 'This endpoint is open. No authorization is needed.';
  return null;
}

const bodiesFor = r => {
  if (!r.bodies.length && isCustom(r)) r.bodies = freeBodies();
  return r.bodies;
};
const bodyFor = r => bodiesFor(r)[r.bodyAt] ?? null;
const chosenAuth = r => {
  const choices = authChoices(spec, r.op, r.challenged, Boolean(r.soap));
  return choices.find(c => c.value === r.auth) ?? choices[0];
};

const pathRowsInUse = r => r.pathRows.filter(p => r.path.includes(`{${p.k}}`));
const resolvedPath = r => pathRowsInUse(r).reduce((path, p) => (p.v ? path.replace(`{${p.k}}`, encodeURIComponent(p.v)) : path), r.path);
const address = r => {
  const query = r.params.filter(p => p.on && p.k).map(p => `${p.k}=${p.v}`).join('&');
  return resolvedPath(r) + (query ? `?${query}` : '');
};

/** Fills the address line: the server as a locked badge, the rest editable. An address elsewhere shows whole, without it. */
function showAddress(input, r) {
  const full = address(r);
  const base = baseUrl();
  const local = full === base || ['/', '?'].some(next => full.startsWith(base + next));
  const badge = $('base');
  badge.hidden = !local;
  badge.title = base;
  input.value = local ? full.slice(base.length) : full;
  input.title = new URL(full, location.origin).href;
}

function setAddress(r, typed) {
  // A pasted placeholder means the same as leaving it out; only a full URL points somewhere else.
  const rest = typed.trim().replace(/^(\$\{base_url\}|\{baseUrl\})/, '');
  const text = /^[a-z][a-z\d+.-]*:\/\//i.test(rest) ? rest : baseUrl() + (rest.startsWith('/') ? '' : '/') + rest;
  const at = text.indexOf('?');
  const path = at < 0 ? text : text.slice(0, at);
  if (path !== resolvedPath(r)) r.path = path;
  const pairs = at < 0 ? [] : text.slice(at + 1).split('&').filter(Boolean).map(pair => {
    const [k, ...v] = pair.split('=');
    const known = r.params.find(p => p.k === k);
    return { ...row(k, '', ''), ...known, v: v.join('='), on: true };
  });
  r.params = [...pairs, ...r.params.filter(p => !pairs.some(t => t.k === p.k)).map(p => ({ ...p, on: false }))];
}

// ---------- sidebar and open tabs ----------

function renderSide() {
  const q = $('filter').value.trim().toLowerCase();
  const folders = Map.groupBy(requests.filter(r => `${r.name} ${r.path} ${r.method} ${r.gql?.kind ?? ''} ${r.soap ? 'soap' : ''}`.toLowerCase().includes(q)), r => r.folder);
  $('total').textContent = requests.length;
  $('folders').replaceChildren(...[...folders.keys()].sort((a, b) => /^(GraphQL|SOAP) /.test(b) - /^(GraphQL|SOAP) /.test(a) || a.localeCompare(b)).flatMap(folder => {
    const isOpen = q !== '' || !closed.has(folder);
    return [
      h('button', { type: 'button', class: 'row folder', 'aria-expanded': String(isOpen), onclick: () => {
        if (!closed.delete(folder)) closed.add(folder);
        renderSide();
      } }, h('span', { 'aria-hidden': 'true' }, isOpen ? '▾' : '▸'), h('span', { class: 'label' }, folder), h('span', { class: 'count' }, folders.get(folder).length)),
      ...(isOpen ? folders.get(folder).map(r => h('button', {
        type: 'button', class: `row ${r.op?.deprecated || r.gql?.deprecated ? 'deprecated' : ''}`, 'aria-pressed': String(r.id === current),
        title: r.gql || r.soap ? `${r.gql?.kind ?? 'SOAP'} ${r.name}` : `${r.method} ${r.op?.path ?? r.path}`, onclick: () => go(r.id),
      }, verb(r), h('span', { class: 'name' }, r.name))) : []),
    ];
  }));
  $('folders').append(...notes.map(note => h('p', { class: 'mute' }, note)));
  if (locked.length) $('folders').append(unlockForm());
  if (!folders.size) $('folders').append(h('p', { class: 'mute' }, 'No endpoint matches that. Try part of a name or path.'));
}

function renderTabs() {
  $('tabs').replaceChildren(...open.map(id => {
    const r = byId(id);
    return h('div', { class: `chip ${id === current ? 'on' : ''}` },
      h('button', { type: 'button', class: 'pick', 'aria-pressed': String(id === current), onclick: () => go(id) }, verb(r), r.name),
      h('button', { type: 'button', class: 'quiet close', 'aria-label': `Close ${r.name}`, onclick: () => closeTab(id) }, '✕'));
  }), h('button', { type: 'button', class: 'quiet add', 'aria-label': 'New request', onclick: () => {
    const r = makeRequest(null, `draft ${++drafts}`);
    requests.push(r);
    go(r.id);
  } }, '+'));
}

function go(id) {
  current = id;
  if (!open.includes(id)) open.push(id);
  history.replaceState(null, '', `#${encodeURIComponent(id)}`);
  render();
}

function closeTab(id) {
  if (open.length === 1) return;
  const at = open.indexOf(id);
  open = open.filter(x => x !== id);
  go(current === id ? open[Math.max(0, at - 1)] : current);
}

// ---------- request ----------

function renderRequest() {
  const r = active();
  const addressInput = h('input', {
    id: 'address', class: 'mono', 'aria-label': 'Path', spellcheck: 'false',
    onchange: e => { setAddress(r, e.target.value); renderPane(); },
    onkeydown: e => { if (e.key === 'Enter') { setAddress(r, e.target.value); renderPane(); send(r); } },
  });
  $('request').replaceChildren(
    h('div', { class: 'heading' }, h('h1', {}, r.name), h('span', { class: 'mute' }, `in ${r.folder}`), (r.op?.deprecated || r.gql?.deprecated) && h('span', { class: 'flag' }, 'Deprecated')),
    about(r)?.description ? h('p', { class: 'description' }, about(r).description.replace(/\*\*|`/g, '')) : '',
    h('div', { class: 'address-line' },
      h('div', { class: 'address' },
        // A documented endpoint has one method. Only a hand-written request picks its own.
        about(r) ? h('span', { class: `method fixed verb m-${r.method}` }, r.method) : dropdown({
          id: 'method', label: 'Method', class: 'method', value: r.method,
          choices: ['GET', 'POST', 'PUT', 'PATCH', 'DELETE', 'HEAD', 'OPTIONS'].map(m => ({ value: m, label: m, class: `verb m-${m}` })),
          onpick: method => { r.method = method; render(); },
        }),
        h('span', { id: 'base', class: 'base' }, h('span', { class: 'badge mono' }, '${base_url}')),
        addressInput),
      h('button', { type: 'button', class: 'send', onclick: () => send(r) }, r.sending ? (streams(r) ? 'Stop' : 'Cancel') : [sendIcon(), streams(r) ? 'Subscribe' : 'Send'])),
    h('div', { id: 'requestTabs', class: 'tabs' }),
    h('div', { id: 'pane', class: 'pane' }));
  renderPane();
}

const SECTIONS = ['Params', 'Headers', 'Authorization', 'Body', 'Checks', 'Docs', 'cURL'];
const GRAPHQL_SECTIONS = ['Query', 'Headers', 'Authorization', 'Checks', 'Docs', 'cURL'];
const SOAP_SECTIONS = ['Envelope', 'Headers', 'Authorization', 'Checks', 'Docs', 'cURL'];
const sectionsFor = r => (r.gql ? GRAPHQL_SECTIONS : r.soap ? SOAP_SECTIONS : SECTIONS);

function renderRequestTabs() {
  const r = active();
  const count = rows => rows.filter(p => p.on && p.k).length;
  const labels = {
    Params: `Params ${count(r.params) + pathRowsInUse(r).length || ''}`,
    Body: bodyFor(r)?.rows.length ? `Body ${count(bodyFor(r).rows) || ''}` : 'Body',
    Headers: `Headers ${count(r.headers) || ''}`,
    Checks: `Checks ${r.checks.filter(c => c.on).length}`,
  };
  $('requestTabs').replaceChildren(...sectionsFor(r).map(name => h('button', {
    type: 'button', class: 'tab', 'aria-pressed': String(r.section === name), disabled: Boolean(unavailable(r, name)),
    title: unavailable(r, name), onclick: () => { r.section = name; renderPane(); },
  }, labels[name] ?? name)));
}

const sync = () => { showAddress($('address'), active()); renderRequestTabs(); };

function tableRow(p, { fixed = false, onfirst } = {}) {
  const list = p.choices ? `choices-${p.k}` : null;
  const touch = () => {
    if (onfirst) { p.on = true; check.checked = true; onfirst(); onfirst = null; }
    else if (p.v && !p.on) { p.on = true; check.checked = true; key.classList.remove('off'); value.classList.remove('off'); }
    sync();
  };
  const check = h('input', { type: 'checkbox', checked: p.on, disabled: fixed, 'aria-label': `Send ${p.k || 'new row'}`,
    onchange: e => { p.on = e.target.checked; key.classList.toggle('off', !p.on); value.classList.toggle('off', !p.on); sync(); } });
  const key = h('input', { class: `cell ${p.on || onfirst ? '' : 'off'}`, 'aria-label': 'Name', value: p.k, readonly: fixed, placeholder: onfirst ? 'Add a name' : null,
    oninput: e => { p.k = e.target.value; touch(); } });
  const value = p.file
    ? h('input', { type: 'file', class: 'cell', 'aria-label': `File for ${p.k}`, multiple: p.many, 'data-key': p.k,
        onchange: e => { p.v = [...e.target.files]; p.on = p.v.length > 0; check.checked = p.on; sync(); } })
    : h('input', { class: `cell ${p.on || onfirst ? '' : 'off'}`, 'aria-label': `Value of ${p.k || 'new row'}`, value: p.v, list, 'data-key': p.k,
        oninput: e => { p.v = e.target.value; e.target.removeAttribute('aria-invalid'); touch(); } });
  // A chosen file cannot be written back into a new input, so say what is selected.
  if (p.file && p.v.length) value.title = `Selected: ${p.v.map(f => f.name).join(', ')}`;
  return h('tr', {},
    h('td', {}, h('div', { class: 'center' }, check)),
    h('td', {}, key),
    h('td', {}, value, p.file && p.v.length > 0 && h('div', { class: 'picked' }, p.v.map(f => f.name).join(', ')),
      list && h('datalist', { id: list }, p.choices.map(c => h('option', { value: c })))),
    h('td', {}, h('input', { class: 'cell note', 'aria-label': `Note for ${p.k || 'new row'}`, value: p.d, title: p.d, oninput: e => { p.d = e.target.value; } })));
}

function table(rows, pathRows = []) {
  const body = h('tbody', {}, pathRows.map(p => tableRow(p, { fixed: true })), rows.map(p => tableRow(p)));
  const addBlank = () => {
    const blank = row('', '', '', false);
    body.append(tableRow(blank, { onfirst: () => { rows.push(blank); addBlank(); } }));
  };
  addBlank();
  return h('table', { class: 'kv' },
    h('thead', {}, h('tr', {}, [['Send', 8], ['Name', 25], ['Value', 29], ['Note', 38]].map(([t, w]) => h('th', { scope: 'col', style: `width:${w}%` }, t)))),
    body);
}

function authPane(r) {
  const chosen = chosenAuth(r);
  const sentAs = scheme => (scheme.type !== 'apiKey' ? 'Sent as an Authorization header.'
    : scheme.in === 'cookie' ? 'Sent by the browser from its own cookies.' : `Sent as the ${scheme.name} ${scheme.in}.`);
  return h('div', { class: 'form-row' },
    h('div', { class: 'choice' }, h('span', {}, 'Type'), dropdown({
      id: 'authType', label: 'Authorization type', value: chosen.value, choices: authChoices(spec, r.op, r.challenged, Boolean(r.soap)),
      onpick: value => { r.auth = value; renderPane(); },
    })),
    chosen.names.map(name => {
      if (WSSE[name]) return wssePane();
      const scheme = schemeOf(spec, name);
      return h('label', { class: 'grow-field' }, scheme.scheme === 'basic' ? `${name}: user:password` : `${name}: token or key`,
        h('input', { type: 'password', autocomplete: 'off', class: 'mono', value: secrets[name] ?? '', placeholder: 'Paste a value',
          oninput: e => { secrets[name] = e.target.value; sessionStorage.setItem(AUTH_KEY, JSON.stringify(secrets)); } }),
        h('small', {}, `${sentAs(scheme)} Kept in this browser tab only.`));
    }),
    r.challenged && !requirementsOf(spec, r.op).length && h('p', { class: 'bad' },
      'The server asked for authorization, although the API description does not mention any.'));
}

function wssePane() {
  const keep = (name, value) => { secrets[name] = value; sessionStorage.setItem(AUTH_KEY, JSON.stringify(secrets)); };
  const field = (label, name, type) => h('label', { class: 'grow-field' }, label,
    h('input', { type, autocomplete: 'off', class: 'mono', value: secrets[name] ?? '', oninput: e => keep(name, e.target.value) }));
  return [field('Username', 'wsse-user', 'text'), field('Password', 'wsse-password', 'password'),
    h('label', { class: 'check' }, h('input', { type: 'checkbox', checked: Boolean(secrets['wsse-timestamp']),
      onchange: e => keep('wsse-timestamp', e.target.checked) }), 'Add a timestamp'),
    h('small', {}, 'Added to the envelope’s header when sent. Kept in this browser tab only.')];
}

/** The envelope as it will be sent, with the WS-Security header when one is chosen. */
function envelopeOf(r) {
  const [name] = chosenAuth(r).names;
  if (!WSSE[name] || !secrets['wsse-user']) return r.envelope.text;
  return addUsernameToken(r.envelope.text, {
    username: secrets['wsse-user'], password: secrets['wsse-password'] ?? '',
    digest: name === 'wsse-digest', timestamp: secrets['wsse-timestamp'],
  });
}

function bodyPane(r) {
  const body = bodyFor(r);
  const choose = bodiesFor(r).length > 1
    ? dropdown({
        id: 'bodyType', label: 'Content type', value: String(r.bodyAt),
        choices: r.bodies.map((b, i) => ({ value: String(i), label: b.type })),
        onpick: i => { r.bodyAt = Number(i); renderPane(); },
      })
    : h('span', { class: 'mono mute' }, body.type);
  const note = h('span', {});
  const head = h('div', { class: 'body-head' }, choose, note);
  if (body.kind === 'form' || body.kind === 'multipart') {
    note.className = 'mute';
    note.textContent = body.kind === 'form' ? 'Sent as URL-encoded fields.' : 'Sent as form data.';
    const addFile = body.kind === 'multipart' && isCustom(r) && h('button', { type: 'button', class: 'quiet small', onclick: () => {
      body.rows.push(row('file', [], 'file', false, { file: true }));
      renderPane();
    } }, 'Add a file field');
    head.append(h('span', { class: 'spacer' }), addFile || '');
    return h('div', { class: 'editor' }, head, table(body.rows));
  }
  if (body.kind === 'file') {
    note.className = 'mute';
    note.textContent = body.file ? `Selected: ${body.file.name}` : 'The file is sent as the whole body.';
    return h('div', { class: 'editor' }, head, h('input', { type: 'file', 'aria-label': 'Request body file',
      onchange: e => { body.file = e.target.files[0] ?? null; renderPane(); } }));
  }
  const validate = () => {
    const empty = !body.text.trim();
    const valid = empty || body.kind !== 'json' || parseJson(body.text) !== undefined;
    note.textContent = !valid ? 'Not valid JSON. Look for a missing quote, comma or bracket.' : empty ? 'No body will be sent' : body.kind === 'json' ? 'Valid JSON' : '';
    note.className = valid ? 'mute' : 'bad';
  };
  validate();
  return h('div', { class: 'editor' }, head, codeEditor(body, validate));
}

/** The query and its variables side by side, so both are in view while writing. */
function queryPane(r) {
  const note = h('span', {});
  const validate = () => {
    const text = r.variables.text.trim();
    const valid = !text || parseJson(text) !== undefined;
    note.textContent = !valid ? 'Not valid JSON. Look for a missing quote, comma or bracket.' : text ? 'Valid JSON' : 'No variables will be sent';
    note.className = valid ? 'mute' : 'bad';
  };
  validate();
  const column = (title, extra, editor) =>
    h('div', { class: 'editor' }, h('div', { class: 'body-head' }, h('b', {}, title), extra), editor);
  return h('div', { class: 'split' },
    column('Query', null, codeEditor(r.query, () => {}, 'GraphQL query')),
    column('Variables', note, codeEditor(r.variables, validate, 'GraphQL variables')));
}

function envelopePane(r) {
  const note = h('span', {});
  const validate = () => {
    const valid = Boolean(parseXml(r.envelope.text));
    note.textContent = valid ? 'Well-formed XML' : 'Not well-formed XML. Look for a tag that is not closed.';
    note.className = valid ? 'mute' : 'bad';
  };
  validate();
  return h('div', { class: 'editor' }, h('div', { class: 'body-head' }, note), codeEditor(r.envelope, validate, 'SOAP envelope'));
}

/** A textarea with line numbers and JSON colors: its own text is transparent, over a colored copy that scrolls with it. */
function codeEditor(body, onchange, label = 'Request body') {
  const copy = h('div', { class: 'copy' });
  const paint = () => {
    const color = body.text.length >= 100_000 ? null : { json: highlight, graphql: highlightGraphql, xml: highlightXml }[body.kind];
    copy.replaceChildren(...body.text.split('\n').map((line, i) => h('div', { class: 'line' },
      h('span', { class: 'number' }, i + 1), h('span', { class: 'source' }, color ? color(line) : line))));
  };
  const follow = input => { copy.style.transform = `translate(${-input.scrollLeft}px,${-input.scrollTop}px)`; };
  paint();
  return h('div', { class: 'code-editor mono' },
    h('div', { class: 'under', 'aria-hidden': 'true' }, copy),
    h('textarea', { class: 'mono', 'aria-label': label, spellcheck: 'false', wrap: 'off', value: body.text,
      placeholder: label === 'Request body' ? 'Type or paste the body to send' : '',
      oninput: e => { body.text = e.target.value; paint(); follow(e.target); onchange(); },
      onscroll: e => follow(e.target) }));
}

/** Headers the request gains from the Authorization and Body tabs, shown read-only. */
function automaticHeaders(r) {
  const own = new Set(r.headers.map(p => p.k.toLowerCase()));
  return Object.entries(buildRequest(r).headers)
    .filter(([name]) => !own.has(name.toLowerCase()))
    .map(([name, value]) => h('tr', {}, h('td', {}), h('td', {}, h('div', { class: 'mono text mute' }, name)),
      h('td', {}, h('div', { class: 'mono text mute' }, name === 'Content-Type' ? value : '••••••')),
      h('td', {}, h('div', { class: 'text mute' }, 'Added automatically'))));
}

function renderPane() {
  const r = active();
  if (unavailable(r, r.section)) r.section = sectionsFor(r).find(name => !unavailable(r, name));
  renderRequestTabs();
  showAddress($('address'), r);
  const panes = {
    Params: () => table(r.params, pathRowsInUse(r)),
    Headers: () => {
      const view = table(r.headers);
      view.querySelector('tbody').prepend(...automaticHeaders(r));
      return view;
    },
    Authorization: () => authPane(r),
    Body: () => bodyPane(r),
    Query: () => queryPane(r),
    Envelope: () => envelopePane(r),
    Checks: () => h('div', {}, r.checks.map(c => h('label', { class: 'check' },
      h('input', { type: 'checkbox', checked: c.on, onchange: e => { c.on = e.target.checked; renderRequestTabs(); } }), c.label)),
      h('span', { class: 'mute' }, 'Checks run each time a response arrives.')),
    Docs: () => docsView(r),
    cURL: () => h('div', {}, curlView(r)),
  };
  $('pane').replaceChildren(panes[r.section]());
  // Reading matter needs height, so the request box takes some from the response while it is open.
  $('pane').classList.toggle('reference', r.section === 'Docs' || r.section === 'cURL');
  $('pane').classList.toggle('writing', ['Query', 'Envelope', 'Body'].includes(r.section));
}

// ---------- sending ----------

function buildRequest(r) {
  const url = new URL(resolvedPath(r), location.origin);
  for (const p of r.params) if (p.on && p.k) url.searchParams.append(p.k, p.v);
  const headers = {};
  for (const p of r.headers) if (p.on && p.k) headers[p.k] = p.v;
  applyAuth(spec, chosenAuth(r).names, secrets, url, headers);
  const sendsBody = r.method !== 'GET' && r.method !== 'HEAD' && !r.gql && !r.soap && !unavailable(r, 'Body');
  const soapBody = () => { const data = envelopeOf(r); return { data, preview: [['-d', data]] }; };
  const { data, type, preview } = r.gql ? graphqlBody(r) : r.soap ? soapBody() : sendsBody ? encode(bodyFor(r)) : {};
  if (type) headers['Content-Type'] ??= type;
  return { url: url.href, method: r.method, headers, body: data, preview: preview ?? [] };
}

function graphqlBody(r) {
  const data = JSON.stringify({ query: r.query.text, variables: parseJson(r.variables.text) });
  return { data, type: 'application/json', preview: [['-d', data]] };
}

const quote = s => `'${String(s).replace(/'/g, `'\\''`)}'`;
function curl(req) {
  const lines = [`curl -X ${req.method} ${quote(req.url)}`];
  for (const [k, v] of Object.entries(req.headers)) lines.push(`-H ${quote(`${k}: ${v}`)}`);
  for (const [flag, value] of req.preview) lines.push(`${flag} ${quote(value)}`);
  return lines.join(' \\\n  ');
}

/** Real phase timings from the browser; falls back to one total bar. */
function timing(url, total) {
  const t = performance.getEntriesByName(url, 'resource').at(-1);
  if (!t?.responseStart) return [['Total', total]];
  const tls = t.secureConnectionStart > 0 ? t.connectEnd - t.secureConnectionStart : 0;
  return [['DNS', t.domainLookupEnd - t.domainLookupStart], ['Connect', t.connectEnd - t.connectStart - tls], ['TLS', tls],
    ['Wait', t.responseStart - t.requestStart], ['Download', t.responseEnd - t.responseStart]].map(([n, ms]) => [n, Math.max(0, Math.round(ms))]);
}

async function send(r) {
  if (r.sending) { r.sending.abort(); return; }
  let missing = pathRowsInUse(r).filter(p => !p.v);
  let where = 'Params';
  if (!missing.length && !r.gql && !r.soap && !unavailable(r, 'Body')) {
    missing = (bodyFor(r)?.rows ?? []).filter(p => p.required && (p.file ? !p.v.length : !p.v));
    where = 'Body';
  }
  if (missing.length) {
    r.section = where;
    r.res = { error: `Not sent. Fill in: ${missing.map(p => p.k).join(', ')}.` };
    renderPane();
    renderResponse();
    for (const p of missing) $('pane').querySelector(`[data-key="${CSS.escape(p.k)}"]`)?.setAttribute('aria-invalid', 'true');
    $('pane').querySelector('[aria-invalid="true"]')?.focus();
    return;
  }
  if (r.gql && r.variables.text.trim() && parseJson(r.variables.text) === undefined) {
    r.section = 'Query';
    r.res = { error: 'Not sent. The variables are not valid JSON.' };
    renderPane();
    renderResponse();
    return;
  }
  r.sending = new AbortController();
  if (streams(r)) r.res = null;
  renderRequest();
  renderResponse();
  try {
    const req = buildRequest(r);
    if (!['GET', 'HEAD', 'OPTIONS'].includes(req.method) && new URL(req.url).origin === location.origin) {
      Object.assign(req.headers, await csrfHeader());
    }
    performance.clearResourceTimings();
    const started = performance.now();
    const res = await fetch(req.url, { method: req.method, headers: req.headers, body: req.body, signal: r.sending.signal });
    if (res.status === 401) r.challenged = true;
    if (streams(r) && res.headers.get('content-type')?.startsWith('text/event-stream')) {
      await receive(r, res, started);
      r.sending = null;
      if (r.id !== current) return;
      renderRequest();
      renderResponse();
      return;
    }
    const text = await res.text();
    const total = Math.round(performance.now() - started);
    await new Promise(done => setTimeout(done, 0)); // let the timing entry be recorded
    const json = parseJson(text);
    r.res = {
      status: res.status, statusText: res.statusText, ok: res.ok, total, text, json,
      size: new Blob([text]).size, fault: r.soap ? faultOf(text) : null, headers: [...res.headers], segments: timing(req.url, total),
    };
  } catch (error) {
    r.res = { error: error.name === 'AbortError' ? 'Cancelled.' : `The request did not reach the server: ${error.message}.` };
  }
  r.sending = null;
  if (r.id !== current) return;
  renderRequest();
  renderResponse();
}

/** How many of a subscription's latest events are kept on screen. */
const KEPT_EVENTS = 500;

/** Shows a subscription's events as they arrive, until the server completes it or it is stopped. */
async function receive(r, res, started) {
  const events = [];
  let count = 0;
  let waiting = null;
  const update = state => {
    const text = JSON.stringify(events, null, 2);
    r.res = {
      status: res.status, statusText: state, ok: res.ok, total: Math.round(performance.now() - started), text, json: events,
      size: new Blob([text]).size, fault: null, headers: [...res.headers], segments: [], count,
    };
  };
  const show = () => {
    waiting = null;
    update('Listening');
    if (r.id === current) renderResponse();
  };
  show();
  let state = 'Completed';
  try {
    await readEvents(res, (name, data) => {
      if (name !== 'next') return;
      events.push(parseJson(data) ?? data);
      if (events.length > KEPT_EVENTS) events.shift();
      count += 1;
      waiting ??= setTimeout(show, 100);
    });
  } catch (error) {
    state = error.name === 'AbortError' ? 'Stopped' : 'Connection lost';
  }
  clearTimeout(waiting);
  update(state);
}

// ---------- response ----------

function highlight(line) {
  const pattern = /("(?:[^"\\]|\\.)*")(\s*:)?|(-?\d+(?:\.\d+)?)|(true|false|null)|([^"\dtfn-]+|.)/g;
  return [...line.matchAll(pattern)].map(([all, string, colon, number, word]) => {
    if (string) return [h('span', { class: colon ? 't-k' : 't-s' }, string), colon && h('span', { class: 't-p' }, colon)];
    return h('span', { class: number ? 't-n' : word ? 't-b' : 't-p' }, all);
  });
}

function results(r) {
  const res = r.res;
  if (!res || res.error) return [];
  const test = {
    ok: [res.ok, `Got ${res.status}`],
    fast: [res.total < 300, `Took ${res.total} ms`],
    errors: [!errorCount(r), errorCount(r) ? errorsOf(r)[0].message : 'None'],
    fault: [!res.fault, res.fault ?? 'No fault'],
    json: [!res.text || res.json !== undefined, !res.text ? 'No body' : res.json !== undefined ? 'Parsed' : 'Not JSON'],
  };
  return r.checks.filter(c => c.on).map(c => ({ label: c.label, pass: test[c.id][0], got: test[c.id][1] }));
}

const tree = nodes => h('ul', { class: 'tree' }, nodes.map(n => h('li', {},
  `${n.name}${n.required ? '*' : ''} `, h('span', { class: 't-p' }, n.type), n.children.length ? tree(n.children) : null)));

const grid = (columns, rows) => h('table', { class: 'kv' },
  h('thead', {}, h('tr', {}, columns.map(([title, width]) => h('th', { scope: 'col', style: width ? `width:${width}%` : null }, title)))),
  h('tbody', {}, rows.map(cells => h('tr', {}, cells.map(cell => h('td', {}, h('div', { class: 'mono text' }, cell)))))));

function schemaBlock(title, schema) {
  return [h('div', {}, h('b', {}, `${title} `), h('span', { class: 'mono mute' }, schema ? typeLabel(spec, schema) : 'no body')),
    schema ? tree(shape(spec, schema)) : h('p', {})];
}

function graphqlDocs({ gql }) {
  return h('div', { class: 'docs' },
    h('h2', {}, gql.name),
    h('p', { class: 'mono' }, h('b', { class: `m-${GRAPHQL_KINDS[gql.kind][0]}` }, `${gql.kind} `), `${gql.name}: ${gql.type}`),
    gql.description && h('p', {}, gql.description),
    gql.args.length > 0 && [h('h3', {}, 'Arguments'), grid([['Name', 25], ['Type', 30], ['Required', 12], ['Description']],
      gql.args.map(a => [a.name, a.type, a.required ? 'yes' : 'no', a.description ?? '']))]);
}

function soapDocs({ soap }) {
  const flat = (fields, depth = 0) => fields.flatMap(f => [
    [`${'\u00a0\u00a0'.repeat(depth)}${f.name}`, `${f.type}${f.many ? '[]' : ''}`, f.required ? 'yes' : 'no'],
    ...flat(f.children, depth + 1)]);
  return h('div', { class: 'docs' },
    h('h2', {}, soap.name),
    h('p', { class: 'mono' }, h('b', { class: 'm-SOAP' }, `SOAP ${soap.version} `), soap.element),
    soap.description && h('p', {}, soap.description),
    h('p', { class: 'mute' }, `Service ${soap.service}`),
    soap.fields.length > 0 && [h('h3', {}, 'Request elements'), grid([['Name', 45], ['Type', 40], ['Required']], flat(soap.fields))]);
}

function docsView(r) {
  if (r.gql) return graphqlDocs(r);
  if (r.soap) return soapDocs(r);
  const op = r.op;
  if (!op) return h('p', { class: 'mute' }, 'A new request has no documentation.');
  const auth = requirementsOf(spec, op).map(names => names.join(' and ')).join(', or ');
  const bodies = Object.entries(deref(spec, op.requestBody).content ?? {});
  return h('div', { class: 'docs' },
    h('h2', {}, op.summary || op.path),
    h('p', { class: 'mono' }, h('b', { class: `m-${op.method}` }, `${op.method} `), op.path),
    op.description && h('p', {}, op.description.replace(/\*\*|`/g, '')),
    h('p', { class: 'mute' }, auth ? `Authorization: ${auth}` : 'No authorization needed.'),
    op.parameters.length > 0 && [h('h3', {}, 'Parameters'), grid([['Name', 22], ['In', 10], ['Type', 24], ['Required', 11], ['Description']],
      op.parameters.map(p => [p.name, p.in, typeLabel(spec, p.schema), p.required ? 'yes' : 'no', p.description ?? '']))],
    bodies.length > 0 && [h('h3', {}, 'Request body'), bodies.map(([type, media]) => schemaBlock(type, media.schema))],
    h('h3', {}, 'Responses'),
    Object.entries(op.responses ?? {}).map(([code, raw]) => {
      const response = deref(spec, raw);
      return schemaBlock(`${code} ${response.description ?? ''}`, Object.values(response.content ?? {})[0]?.schema);
    }));
}

function curlView(r) {
  const req = buildRequest(r);
  return [
    h('div', { class: 'command-box' }, h('pre', { class: 'command mono' }, curl(req)), copyButton('Copy cURL command', () => curl(req))),
    grid([['Part', 22], ['Value']], [
      ['Method', req.method], ['URL', req.url],
      ...Object.entries(req.headers).map(([k, v]) => [`Header ${k}`, v]),
      ...req.preview.map(([flag, value]) => [flag === '-F' ? 'Form field' : flag === '-d' ? 'Body' : 'File', value]),
    ]),
  ];
}

function content(r) {
  const res = r.res;
  if (r.sending && !res?.segments) return '';
  if (r.sending && !streams(r)) return '';
  if (!res) return h('p', { class: 'mute' }, 'Press Send, or Enter in the address field. The status, timing and body will appear here.');
  if (res.error) return h('p', { role: 'alert' }, res.error);
  if (r.view === 'Raw') return h('div', { class: 'mono', style: 'overflow-wrap:anywhere' }, res.text || 'The response has no body.');
  if (r.view === 'Headers') {
    return h('table', { class: 'kv' },
      h('thead', {}, h('tr', {}, h('th', { style: 'width:32%' }, 'Name'), h('th', {}, 'Value'))),
      h('tbody', {}, res.headers.map(([k, v]) => h('tr', {}, h('td', {}, h('div', { class: 'mono text' }, k)), h('td', {}, h('div', { class: 'mono text' }, v))))));
  }
  if (r.view === 'Checks') {
    const list = results(r);
    return list.length ? list.map(c => h('div', { class: 'result' },
      h('b', { class: c.pass ? 'ok' : 'bad' }, c.pass ? 'Pass' : 'Fail'), h('span', { class: 'spacer' }, c.label), h('span', { class: 'mute' }, c.got)))
      : h('p', { class: 'mute' }, 'No checks are on. Turn some on in the request’s Checks tab.');
  }
  if (!res.text) return h('p', { class: 'mute' }, 'The response has no body.');
  const xml = res.json === undefined && /^\s*</.test(res.text) && res.headers.some(([k, v]) => k === 'content-type' && v.includes('xml'));
  const lines = (res.json !== undefined ? JSON.stringify(res.json, null, 2) : xml ? formatXml(res.text) : res.text).split('\n');
  return h('div', { class: 'mono' }, lines.slice(0, 3000).map((line, i) => h('div', { class: 'line' },
    h('span', { class: 'number', 'aria-hidden': 'true' }, i + 1), h('span', { class: 'source' }, xml ? highlightXml(line) : highlight(line)))),
    lines.length > 3000 && h('p', { class: 'mute' }, 'Only the first 3000 lines are shown. Raw has the whole body.'));
}

/*
 * Send icon: "send" from Batch icons by Adam Whitcroft, https://www.svgrepo.com/svg/514238/send
 * Copyright (c) Adam Whitcroft. MIT License:
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
 * documentation files (the "Software"), to deal in the Software without restriction, including without limitation the
 * rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit
 * persons to whom the Software is furnished to do so, subject to the following conditions: The above copyright notice
 * and this permission notice shall be included in all copies or substantial portions of the Software.
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE
 * WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR
 * COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR
 * OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */
function sendIcon() {
  const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  const path = document.createElementNS(svg.namespaceURI, 'path');
  for (const [k, v] of Object.entries({ width: 16, height: 16, viewBox: '0 0 32 32', fill: 'currentColor', 'aria-hidden': 'true' })) svg.setAttribute(k, v);
  path.setAttribute('d', 'M0 16l12 4 4 12 16-32zM14.016 18.016l12-12-10.016 17.984z');
  svg.append(path);
  return svg;
}

const ICONS = {
  copy: 'M6 6V3.5A1.5 1.5 0 0 1 7.5 2h5A1.5 1.5 0 0 1 14 3.5v5a1.5 1.5 0 0 1-1.5 1.5H10M3.5 6h5A1.5 1.5 0 0 1 10 7.5v5A1.5 1.5 0 0 1 8.5 14h-5A1.5 1.5 0 0 1 2 12.5v-5A1.5 1.5 0 0 1 3.5 6z',
  done: 'M3 8.5l3.2 3.2L13 5',
};

function icon(name) {
  const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  const path = document.createElementNS(svg.namespaceURI, 'path');
  for (const [k, v] of Object.entries({ width: 16, height: 16, viewBox: '0 0 16 16', fill: 'none', stroke: 'currentColor',
    'stroke-width': 1.5, 'stroke-linecap': 'round', 'stroke-linejoin': 'round', 'aria-hidden': 'true' })) svg.setAttribute(k, v);
  path.setAttribute('d', ICONS[name]);
  svg.append(path);
  return svg;
}

function copyButton(label, text) {
  const button = h('button', { type: 'button', class: 'quiet icon', 'aria-label': label, title: label, onclick: async () => {
    await navigator.clipboard.writeText(text());
    button.replaceChildren(icon('done'));
    button.title = 'Copied';
    setTimeout(() => { button.replaceChildren(icon('copy')); button.title = label; }, 1600);
  } }, icon('copy'));
  return button;
}

/** How a response time reads: the class that colors it, and what to call it. */
const speed = ms => (ms < 300 ? ['ok', 'Good'] : ms < 1000 ? ['slow', 'OK'] : ['bad', 'Slow']);

function renderTiming(r) {
  const res = r.res;
  const done = res && !res.error && (!r.sending || res.count !== undefined);
  $('timing').replaceChildren(...[r.sending && !done
    ? [h('div', { class: 'code' }, 'Sending'), h('div', { class: 'track' }, h('div', { class: 'run' }))]
    : !done ? h('div', { class: 'code' }, 'No response yet')
      : [h('div', {}, h('div', { class: `code ${res.ok && !errorCount(r) && !res.fault ? 'ok' : 'bad'}` }, `${res.status} ${res.statusText}`.trim(),
            errorCount(r) > 0 && `, ${errorCount(r)} ${errorCount(r) === 1 ? 'error' : 'errors'}`, res.fault && ', SOAP fault'),
          h('div', { class: 'mute' }, res.count === undefined ? h('b', { class: speed(res.total)[0], title: `${speed(res.total)[1]} response time` }, `${res.total} ms`)
              : h('b', {}, `open ${(res.total / 1000).toFixed(1)} s`),
            res.count !== undefined && `, ${res.count} ${res.count === 1 ? 'event' : 'events'}`,
            `, ${res.size < 1024 ? `${res.size} B` : `${(res.size / 1024).toFixed(1)} KB`}`)),
        h('div', { class: `timing ${speed(res.total)[0]}`, role: 'img', 'aria-label': `Timing in milliseconds: ${res.segments.map(s => s.join(' ')).join(', ')}` },
          res.segments.map(([name, ms], i) => h('div', { class: 'segment', style: `flex-grow:${ms}` },
            h('div', { class: 'bar', style: `animation-delay:${i * 90}ms;opacity:${ms ? 1 : 0.35}` }),
            h('span', {}, `${name} `, h('b', {}, ms)))))]].flat());
}

function renderResponseBox() {
  const r = active();
  const res = r.res;
  const done = res && !res.error && (!r.sending || res.count !== undefined);
  const passed = results(r).filter(c => c.pass).length;
  const copy = !done ? null
    : r.view === 'Pretty' || r.view === 'Raw' ? copyButton('Copy response body', () => res.text)
      : r.view === 'Headers' ? copyButton('Copy response headers', () => res.headers.map(([k, v]) => `${k}: ${v}`).join('\n'))
        : null;
  $('response').replaceChildren(
    h('div', { class: 'tabs' },
      ['Pretty', 'Raw', 'Headers', 'Checks'].map(name => h('button', {
        type: 'button', class: 'tab', 'aria-pressed': String(r.view === name), onclick: () => { r.view = name; renderResponseBox(); },
      }, name === 'Checks' && done ? `Checks ${passed} of ${results(r).length}` : name)),
      h('span', { class: 'spacer' }),
      copy ?? ''),
    h('div', { class: 'content', tabindex: '0', 'aria-label': 'Response content' }, content(r)));
}

function renderResponse() {
  renderTiming(active());
  renderResponseBox();
}

/** Lets the response box be dragged, or resized with the arrow keys. The height is remembered. */
function initResizer() {
  const handle = $('resizer');
  const box = $('response');
  const set = height => {
    const max = Math.max(200, $('main').clientHeight - 250);
    const value = Math.round(Math.min(max, Math.max(110, height)));
    document.documentElement.style.setProperty('--response-height', `${value}px`);
    handle.setAttribute('aria-valuenow', value);
    localStorage.setItem('apivision.responseHeight', value);
  };
  const saved = Number(localStorage.getItem('apivision.responseHeight'));
  if (saved) document.documentElement.style.setProperty('--response-height', `${saved}px`);
  handle.addEventListener('pointerdown', start => {
    const from = box.offsetHeight;
    const move = e => set(from + start.clientY - e.clientY);
    const stop = () => {
      handle.classList.remove('dragging');
      handle.removeEventListener('pointermove', move);
    };
    start.preventDefault();
    handle.setPointerCapture(start.pointerId);
    handle.classList.add('dragging');
    handle.addEventListener('pointermove', move);
    handle.addEventListener('lostpointercapture', stop, { once: true });
  });
  handle.addEventListener('keydown', e => {
    const step = { ArrowUp: 24, ArrowDown: -24 }[e.key];
    if (!step) return;
    e.preventDefault();
    set(box.offsetHeight + step);
  });
}

function render() {
  renderSide();
  renderTabs();
  renderRequest();
  renderResponse();
}

// ---------- start ----------

/** The credentials that can be typed for a description, sent the same way as for a request. */
const SCHEMA_AUTH = ['Bearer token', 'Basic'];

class Locked extends Error {}

/** Fetches a description, without credentials first and then with any already typed in this tab. */
async function describe(url, init = {}) {
  for (const name of ['none', ...SCHEMA_AUTH.filter(n => secrets[n])]) {
    const target = new URL(url);
    const headers = { ...init.headers };
    if (name !== 'none') applyAuth(spec, [name], secrets, target, headers);
    const res = await fetch(target, { ...init, headers });
    // A redirect leads to a log in page, not to the description.
    if (res.status !== 401 && res.status !== 403 && !res.redirected) return { res, auth: name };
  }
  throw new Locked();
}

/** Marks the operations of a protected description to be sent with the credentials that opened it. */
const signedWith = (list, auth) => (auth === 'none' ? list : list.map(r => ({ ...r, auth })));

/** Lists the application's operations from GraphQL. A failure leaves the rest usable and says why. */
async function loadGraphql(path) {
  try {
    const { res, auth } = await describe(baseUrl() + path, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'application/json', ...await csrfHeader() },
      body: JSON.stringify({ query: INTROSPECTION }),
    });
    const { data, errors } = res.ok ? await res.json() : {};
    if (!data?.__schema) throw new Error(errors?.[0]?.message ?? `${path} answered ${res.status}`);
    requests.push(...signedWith(graphqlOperations(data.__schema).map(gql => makeGraphqlRequest(gql, path)), auth));
  } catch (error) {
    if (error instanceof Locked) locked.push({ label: 'the GraphQL schema', load: () => loadGraphql(path) });
    else notes.push(`The GraphQL schema could not be read: ${error.message}`);
  }
}

/** Lists the operations of one of the application's WSDLs. */
async function loadSoap(path) {
  try {
    const { res, auth } = await describe(baseUrl() + path);
    if (!res.ok) throw new Error(`it answered ${res.status}`);
    requests.push(...signedWith(soapOperations(await res.text()).map(makeSoapRequest), auth));
  } catch (error) {
    if (error instanceof Locked) locked.push({ label: `the WSDL at ${path}`, load: () => loadSoap(path) });
    else notes.push(`The WSDL at ${path} could not be read: ${error.message}`);
  }
}

let unlockWith = SCHEMA_AUTH[0];

/** Asks for the credentials that protected descriptions need, and tries them again. */
function unlockForm() {
  const basic = unlockWith === 'Basic';
  const submit = async event => {
    event.preventDefault();
    const waiting = locked;
    locked = [];
    for (const entry of waiting) await entry.load();
    sessionStorage.setItem(AUTH_KEY, JSON.stringify(secrets));
    unlockFailed = locked.length > 0;
    renderSide();
  };
  return h('form', { class: 'unlock', onsubmit: submit },
    h('p', {}, `Authorization is needed for ${locked.map(l => l.label).join(' and ')}.`),
    dropdown({ id: 'unlockType', label: 'Authorization type', value: unlockWith,
      choices: SCHEMA_AUTH.map(value => ({ value, label: value })), onpick: value => { unlockWith = value; renderSide(); } }),
    h('input', { type: 'password', class: 'mono', autocomplete: 'off', required: true, value: secrets[unlockWith] ?? '',
      'aria-label': basic ? 'user:password' : 'Token', placeholder: basic ? 'user:password' : 'Paste a token',
      oninput: e => { secrets[unlockWith] = e.target.value; } }),
    h('button', { type: 'submit', class: 'quiet pill-button' }, 'Load'),
    unlockFailed && h('p', { class: 'bad', role: 'alert' }, 'The server did not accept that.'));
}
let unlockFailed = false;

async function getJson(url) {
  const res = await fetch(url);
  if (res.status === 401) {
    location.replace('login.html');
    return new Promise(() => {});
  }
  if (!res.ok) throw new Error(`${url} answered ${res.status}`);
  return res.json();
}

initTheme($('theme'));
initResizer();
$('filter').oninput = renderSide;
$('logout').onclick = async () => {
  await fetch('logout', { method: 'POST', headers: await csrfHeader() });
  sessionStorage.removeItem(AUTH_KEY);
  location.replace('login.html');
};

try {
  const config = await getJson('config.json');
  loggedIn = config.login;
  $('logout').hidden = !loggedIn;
  spec = await getJson(config.specUrl);
  requests.push(...operations(spec).map(op => makeRequest(op)));
  if (config.graphqlPath) await loadGraphql(config.graphqlPath);
  for (const path of config.wsdlPaths ?? []) await loadSoap(path);
  const name = config.name || spec.info.title;
  $('appName').textContent = name;
  $('appName').hidden = name === 'API Vision';
  $('appVersion').textContent = `v${String(spec.info.version).replace(/^v/i, '')}`;
  document.title = `${name} - API Vision`;
  const asked = decodeURIComponent(location.hash.slice(1));
  const first = byId(asked) ?? requests.find(r => r.method === 'GET' && !r.pathRows.length && !r.gql && !r.soap) ?? requests[0] ?? makeRequest(null, 'draft 0');
  if (!byId(first.id)) requests.push(first);
  go(first.id);
  window.addEventListener('hashchange', () => {
    const id = decodeURIComponent(location.hash.slice(1));
    if (byId(id) && id !== current) go(id);
  });
  document.addEventListener('keydown', e => { if (e.key === 'Enter' && (e.metaKey || e.ctrlKey)) send(active()); });
} catch (error) {
  $('request').replaceChildren(h('h1', {}, 'The API description did not load'), h('p', {}, error.message),
    h('p', { class: 'mute' }, 'Check the apivision.spec-url setting, then reload.'));
}
