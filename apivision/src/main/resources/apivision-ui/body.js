// Request bodies of any content type, built from what the OpenAPI document declares.
import { deref, fields, isFile, options, sample, shape, typeLabel } from './spec.js';

/** How a content type is edited and sent: json, text, form, multipart or file. */
export function kindOf(spec, type, schema) {
  if (/json/.test(type)) return 'json';
  if (type.startsWith('multipart/')) return 'multipart';
  if (type === 'application/x-www-form-urlencoded') return 'form';
  if (type.startsWith('text/') || /xml|yaml|graphql|javascript/.test(type)) return 'text';
  if (type === '*/*') return schema && isFile(spec, schema) ? 'file' : 'json';
  return 'file';
}

const escapeXml = value => String(value).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
function xml(name, value, depth = 0) {
  const pad = '  '.repeat(depth);
  if (Array.isArray(value)) return value.map(item => xml(name, item, depth)).join('\n');
  if (value && typeof value === 'object') {
    return `${pad}<${name}>\n${Object.entries(value).map(([k, v]) => xml(k, v, depth + 1)).join('\n')}\n${pad}</${name}>`;
  }
  return `${pad}<${name}>${escapeXml(value ?? '')}</${name}>`;
}

function formField(spec, { name, schema, required }) {
  const resolved = deref(spec, schema);
  const file = isFile(spec, schema) || Boolean(resolved.items && isFile(spec, resolved.items));
  const object = !file && shape(spec, schema).length > 0;
  const given = resolved.example ?? resolved.default;
  const value = file ? [] : object ? JSON.stringify(sample(spec, schema)) : given === undefined ? '' : String(given);
  return {
    k: name, v: value, on: required || (!file && value !== ''), required, file, json: object,
    many: file && resolved.type === 'array', choices: options(spec, schema),
    d: resolved.description ?? `${file ? 'file' : typeLabel(spec, schema)}${required ? ', required' : ''}`,
  };
}

function variant(spec, type, schema = {}) {
  const kind = kindOf(spec, type, schema);
  const body = { type, kind, text: '', rows: [], file: null };
  if (kind === 'json') body.text = JSON.stringify(sample(spec, schema), null, 2) ?? '';
  if (kind === 'text') {
    const value = sample(spec, schema);
    if (/xml/.test(type) && value && typeof value === 'object') body.text = xml(schema.$ref?.split('/').pop() ?? 'root', value);
    else body.text = deref(spec, schema).example ?? deref(spec, schema).default ?? '';
  }
  if (kind === 'form' || kind === 'multipart') body.rows = fields(spec, schema).map(f => formField(spec, f));
  return body;
}

/** The bodies an operation accepts. Empty when it takes none. */
export function bodiesOf(spec, op) {
  const content = deref(spec, op?.requestBody).content ?? {};
  return Object.entries(content).map(([type, media]) => variant(spec, type, media.schema));
}

/** What a hand-written request can send. */
export const freeBodies = () => [
  ['application/json', 'json'], ['text/plain', 'text'], ['application/xml', 'text'],
  ['application/x-www-form-urlencoded', 'form'], ['multipart/form-data', 'multipart'], ['application/octet-stream', 'file'],
].map(([type, kind]) => ({ type, kind, text: '', rows: [], file: null }));

/**
 * Valid JSON without the whitespace between its tokens. Strings and numbers stay exactly as typed, which parsing and
 * re-writing would not promise for large numbers. Anything that is not valid JSON is returned unchanged.
 */
function oneLine(text) {
  try {
    JSON.parse(text);
  } catch {
    return text;
  }
  return text.replace(/("(?:[^"\\]|\\.)*")|\s+/g, (match, string) => string ?? '');
}

/**
 * Turns the chosen body into what fetch sends. `type` is the Content-Type to set, or null when the
 * browser must write it. `preview` holds the matching cURL arguments.
 */
export function encode(body) {
  if (!body) return {};
  const used = body.rows.filter(r => r.on && r.k);
  if (body.kind === 'form') {
    const data = new URLSearchParams(used.map(r => [r.k, r.v]));
    return used.length ? { data, type: null, preview: [['-d', data.toString()]] } : {};
  }
  if (body.kind === 'multipart') {
    const data = new FormData();
    const preview = [];
    for (const r of used) {
      if (r.file) {
        for (const file of r.v) {
          data.append(r.k, file);
          preview.push(['-F', `${r.k}=@${file.name}`]);
        }
      } else {
        data.append(r.k, r.json ? new Blob([r.v], { type: 'application/json' }) : r.v);
        preview.push(['-F', `${r.k}=${r.v}${r.json ? ';type=application/json' : ''}`]);
      }
    }
    return preview.length ? { data, type: null, preview } : {};
  }
  if (body.kind === 'file') {
    if (!body.file) return {};
    const type = /\*/.test(body.type) ? body.file.type || 'application/octet-stream' : body.type;
    return { data: body.file, type, preview: [['--data-binary', `@${body.file.name}`]] };
  }
  if (!body.text.trim()) return {};
  const type = body.type === '*/*' ? 'application/json' : body.type;
  const data = body.kind === 'json' ? oneLine(body.text) : body.text;
  return { data, type, preview: [['-d', data]] };
}
