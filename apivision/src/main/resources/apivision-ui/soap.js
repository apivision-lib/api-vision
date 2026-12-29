// Reads a WSDL and writes a starting envelope for each operation. Covers document/literal services with inline schemas.
import { h } from './ui.js';

const WSDL = 'http://schemas.xmlsoap.org/wsdl/';
const XSD = 'http://www.w3.org/2001/XMLSchema';
const BINDINGS = {
  'http://schemas.xmlsoap.org/wsdl/soap/': { version: '1.1', envelope: 'http://schemas.xmlsoap.org/soap/envelope/' },
  'http://schemas.xmlsoap.org/wsdl/soap12/': { version: '1.2', envelope: 'http://www.w3.org/2003/05/soap-envelope' },
};

const local = name => name?.split(':').pop();
const children = (node, ns, name) => [...(node?.children ?? [])].filter(c => c.namespaceURI === ns && (!name || c.localName === name));
const child = (node, ns, name) => children(node, ns, name)[0];
const attribute = (node, name) => node?.getAttribute(name) ?? '';
const escape = text => text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/"/g, '&quot;');

export function parseXml(text) {
  const document = new DOMParser().parseFromString(text, 'application/xml');
  return document.getElementsByTagName('parsererror').length ? null : document;
}

/** Named schema types and top-level elements, with the namespace rules of the schema that declares them. */
function readSchemas(wsdl) {
  const types = new Map();
  const elements = new Map();
  for (const schema of wsdl.getElementsByTagNameNS(XSD, 'schema')) {
    const namespace = attribute(schema, 'targetNamespace');
    const qualified = attribute(schema, 'elementFormDefault') === 'qualified';
    for (const node of schema.children) {
      const name = attribute(node, 'name');
      if (node.localName === 'element') elements.set(name, { node, namespace, qualified });
      else if (name) types.set(name, node);
    }
  }
  return { types, elements };
}

const SAMPLES = { int: '1', integer: '1', long: '1', short: '1', decimal: '1', double: '1', float: '1', boolean: 'true' };

function sampleText(schemas, typeName, elementName) {
  const simple = schemas.types.get(typeName);
  const restriction = child(simple, XSD, 'restriction');
  if (restriction) {
    return attribute(child(restriction, XSD, 'enumeration'), 'value') || sampleText(schemas, local(attribute(restriction, 'base')), elementName);
  }
  if (typeName === 'date') return new Date().toISOString().slice(0, 10);
  if (typeName === 'dateTime') return new Date().toISOString();
  return SAMPLES[typeName] ?? (/email/i.test(elementName) ? 'user@example.com' : 'string');
}

/** The element declarations inside a complex type, through sequences, choices and extensions. */
function members(schemas, type, seen) {
  if (!type) return [];
  return [...type.children].flatMap(node => {
    if (node.localName === 'element') return [node];
    if (node.localName === 'extension') {
      const base = local(attribute(node, 'base'));
      return [...members(schemas, schemas.types.get(base), seen), ...members(schemas, node, seen)];
    }
    return ['sequence', 'choice', 'all', 'complexContent'].includes(node.localName) ? members(schemas, node, seen) : [];
  });
}

/** An element as {name, type, required, many, children}, followed until a type repeats. */
function model(schemas, node, seen = new Set()) {
  const reference = local(attribute(node, 'ref'));
  const declared = reference ? schemas.elements.get(reference)?.node : node;
  const name = attribute(declared, 'name');
  const typeName = local(attribute(declared, 'type'));
  const complex = child(declared, XSD, 'complexType')
    ?? (schemas.types.get(typeName)?.localName === 'complexType' ? schemas.types.get(typeName) : null);
  const repeated = typeName && seen.has(typeName);
  const inner = typeName ? new Set(seen).add(typeName) : seen;
  return {
    name,
    type: typeName || (complex ? 'object' : 'string'),
    required: attribute(node, 'minOccurs') !== '0',
    many: !['', '1'].includes(attribute(node, 'maxOccurs')),
    complex: Boolean(complex),
    text: complex ? '' : sampleText(schemas, typeName, name),
    children: complex && !repeated ? members(schemas, complex, inner).map(m => model(schemas, m, inner)) : [],
  };
}

function write(element, prefix, indent) {
  const tag = `${prefix}${element.name}`;
  if (!element.complex) return `${indent}<${tag}>${escape(element.text)}</${tag}>`;
  if (!element.children.length) return `${indent}<${tag}/>`;
  return `${indent}<${tag}>\n${element.children.map(c => write(c, prefix, `${indent}  `)).join('\n')}\n${indent}</${tag}>`;
}

function envelope(soap, root, namespace, qualified) {
  const prefix = qualified ? 'req:' : '';
  const inside = root.children.map(c => write(c, prefix, '      ')).join('\n');
  const body = inside ? `    <req:${root.name}>\n${inside}\n    </req:${root.name}>` : `    <req:${root.name}/>`;
  return `<soapenv:Envelope xmlns:soapenv="${soap.envelope}" xmlns:req="${escape(namespace)}">
  <soapenv:Header/>
  <soapenv:Body>
${body}
  </soapenv:Body>
</soapenv:Envelope>`;
}

/** Every operation of every SOAP port, each with a ready envelope and the headers its binding asks for. */
export function soapOperations(text) {
  const wsdl = parseXml(text);
  if (!wsdl || wsdl.documentElement.namespaceURI !== WSDL) throw new Error('it is not a WSDL 1.1 document');
  const root = wsdl.documentElement;
  const schemas = readSchemas(wsdl);
  const byName = tag => new Map(children(root, WSDL, tag).map(n => [attribute(n, 'name'), n]));
  const messages = byName('message');
  const portTypes = byName('portType');
  const bindings = byName('binding');
  const found = new Map();

  for (const service of children(root, WSDL, 'service')) {
    for (const port of children(service, WSDL, 'port')) {
      const binding = bindings.get(local(attribute(port, 'binding')));
      const address = [...port.children].find(c => c.localName === 'address' && BINDINGS[c.namespaceURI]);
      if (!binding || !address) continue;
      const soap = BINDINGS[address.namespaceURI];
      const portType = portTypes.get(local(attribute(binding, 'type')));
      for (const operation of children(portType, WSDL, 'operation')) {
        const name = attribute(operation, 'name');
        // One entry per operation: a service that offers both versions is listed with its first.
        if (found.has(`${attribute(service, 'name')} ${name}`)) continue;
        const message = messages.get(local(attribute(child(operation, WSDL, 'input'), 'message')));
        const element = schemas.elements.get(local(attribute(child(message, WSDL, 'part'), 'element')));
        if (!element) continue;
        const bound = children(binding, WSDL, 'operation').find(o => attribute(o, 'name') === name);
        const action = attribute(child(bound, address.namespaceURI, 'operation'), 'soapAction');
        const request = model(schemas, element.node);
        found.set(`${attribute(service, 'name')} ${name}`, {
          name,
          service: attribute(service, 'name'),
          version: soap.version,
          address: attribute(address, 'location'),
          description: child(operation, WSDL, 'documentation')?.textContent.trim(),
          element: request.name,
          fields: request.children,
          headers: soap.version === '1.1'
            ? [['Content-Type', 'text/xml; charset=utf-8'], ['SOAPAction', `"${action}"`]]
            : [['Content-Type', `application/soap+xml; charset=utf-8${action ? `; action="${action}"` : ''}`]],
          envelope: envelope(soap, request, element.namespace, element.qualified),
        });
      }
    }
  }
  return [...found.values()];
}

const WSS = 'http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-';
const TOKEN_PROFILE = `${WSS}username-token-profile-1.0#`;

/** SHA-1, which the password digest is defined with. Written here because crypto.subtle is missing on plain HTTP. */
export function sha1(bytes) {
  const words = new Uint32Array((((bytes.length + 8) >> 6) + 1) * 16);
  bytes.forEach((b, i) => { words[i >> 2] |= b << (24 - (i % 4) * 8); });
  words[bytes.length >> 2] |= 0x80 << (24 - (bytes.length % 4) * 8);
  words[words.length - 1] = bytes.length * 8;
  const h = [0x67452301, 0xefcdab89, 0x98badcfe, 0x10325476, 0xc3d2e1f0];
  const rotate = (x, n) => (x << n) | (x >>> (32 - n));
  const w = new Uint32Array(80);
  for (let block = 0; block < words.length; block += 16) {
    let [a, b, c, d, e] = h;
    for (let t = 0; t < 80; t++) {
      w[t] = t < 16 ? words[block + t] : rotate(w[t - 3] ^ w[t - 8] ^ w[t - 14] ^ w[t - 16], 1);
      const [f, k] = t < 20 ? [(b & c) | (~b & d), 0x5a827999] : t < 40 ? [b ^ c ^ d, 0x6ed9eba1]
        : t < 60 ? [(b & c) | (b & d) | (c & d), 0x8f1bbcdc] : [b ^ c ^ d, 0xca62c1d6];
      [a, b, c, d, e] = [(rotate(a, 5) + f + e + k + w[t]) | 0, a, rotate(b, 30), c, d];
    }
    [a, b, c, d, e].forEach((v, i) => { h[i] = (h[i] + v) | 0; });
  }
  return new Uint8Array(h.flatMap(v => [v >>> 24, (v >>> 16) & 255, (v >>> 8) & 255, v & 255]));
}

const base64 = bytes => btoa(String.fromCharCode(...bytes));

/** Writes a WS-Security UsernameToken into the envelope's header, leaving one that is already there alone. */
export function addUsernameToken(envelope, { username, password, digest, timestamp }) {
  const root = envelope.match(/<((?:[\w.-]+:)?)Envelope\b/);
  if (!root || /<(?:[\w.-]+:)?Security\b/.test(envelope)) return envelope;
  const prefix = root[1];
  const now = new Date();
  const created = now.toISOString();
  const nonce = crypto.getRandomValues(new Uint8Array(16));
  const bytes = text => new TextEncoder().encode(text);
  const secret = digest ? base64(sha1(new Uint8Array([...nonce, ...bytes(created), ...bytes(password)]))) : escape(password);
  const security = `<wsse:Security xmlns:wsse="${WSS}wssecurity-secext-1.0.xsd" xmlns:wsu="${WSS}wssecurity-utility-1.0.xsd"${prefix ? ` ${prefix}mustUnderstand="1"` : ''}>${
    timestamp ? `
      <wsu:Timestamp>
        <wsu:Created>${created}</wsu:Created>
        <wsu:Expires>${new Date(now.getTime() + 300_000).toISOString()}</wsu:Expires>
      </wsu:Timestamp>` : ''}
      <wsse:UsernameToken>
        <wsse:Username>${escape(username)}</wsse:Username>
        <wsse:Password Type="${TOKEN_PROFILE}${digest ? 'PasswordDigest' : 'PasswordText'}">${secret}</wsse:Password>
        <wsse:Nonce EncodingType="${WSS}soap-message-security-1.0#Base64Binary">${base64(nonce)}</wsse:Nonce>
        <wsu:Created>${created}</wsu:Created>
      </wsse:UsernameToken>
    </wsse:Security>`;
  const header = new RegExp(`<${prefix}Header\\b([^>]*?)(/?)>`);
  if (header.test(envelope)) {
    return envelope.replace(header, (all, attributes, closed) =>
      `<${prefix}Header${attributes}>\n    ${security}${closed ? `\n  </${prefix}Header>` : ''}`);
  }
  return envelope.replace(new RegExp(`<${prefix}Body\\b`), body => `<${prefix}Header>\n    ${security}\n  </${prefix}Header>\n  ${body}`);
}

/** The text of a SOAP fault in a parsed answer, or null when it is not a fault. */
export function faultOf(text) {
  const fault = [...(parseXml(text)?.getElementsByTagName('*') ?? [])]
    .find(node => node.localName === 'Fault' && Object.values(BINDINGS).some(b => b.envelope === node.namespaceURI));
  if (!fault) return null;
  const reason = [...fault.getElementsByTagName('*')].find(n => ['faultstring', 'Text'].includes(n.localName));
  return reason?.textContent.trim() || 'SOAP fault';
}

/** Re-indents XML that holds only elements and text. Anything that does not parse is returned as it came. */
export function formatXml(text) {
  if (!parseXml(text)) return text;
  let depth = 0;
  return text.replace(/>\s+</g, '><').split(/(?<=>)(?=<)/).map(part => {
    if (/^<\//.test(part)) depth = Math.max(0, depth - 1);
    const line = '  '.repeat(depth) + part;
    // An opening tag with nothing closing it on the same line starts a level.
    if (/^<[^!?/][^>]*>$/.test(part) && !part.endsWith('/>')) depth += 1;
    return line;
  }).join('\n');
}

const TOKENS = /(<!--.*?-->)|(<\/?[\w:.-]+|\/?>|\?>|<\?[\w-]+)|([\w:.-]+)(=)("[^"]*"?|'[^']*'?)|([^<>/="'\s]+|.)/g;

/** Colors one line of XML. */
export function highlightXml(line) {
  return [...line.matchAll(TOKENS)].map(([all, comment, tag, name, equals, value, rest]) => {
    if (name) return [h('span', { class: 't-n' }, name), h('span', { class: 't-p' }, equals), h('span', { class: 't-s' }, value)];
    return h('span', { class: comment ? 't-p' : tag ? 't-k' : rest?.trim() ? '' : 't-p' }, all);
  });
}
