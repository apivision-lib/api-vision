// Pure helpers for reading an OpenAPI 3 document.

const METHODS = ['get', 'post', 'put', 'patch', 'delete', 'head', 'options'];

export function operations(spec) {
  return Object.entries(spec.paths ?? {}).flatMap(([path, item]) =>
    METHODS.filter(m => item[m]).map(m => ({
      ...item[m],
      method: m.toUpperCase(),
      path,
      key: `${m.toUpperCase()} ${path}`,
      tag: item[m].tags?.[0] ?? 'Other',
      parameters: [...(item.parameters ?? []), ...(item[m].parameters ?? [])].map(p => deref(spec, p)),
    })));
}

export function deref(spec, node) {
  if (!node?.$ref) return node ?? {};
  return node.$ref.slice(2).split('/').reduce((o, k) => o?.[k.replace(/~1/g, '/').replace(/~0/g, '~')], spec) ?? {};
}

function resolve(spec, schema) {
  const s = deref(spec, schema);
  if (s.allOf) {
    return s.allOf.map(x => resolve(spec, x)).reduce((a, b) => ({
      ...a, ...b, properties: { ...a.properties, ...b.properties },
    }), {});
  }
  return s.oneOf?.[0] ? resolve(spec, s.oneOf[0]) : s.anyOf?.[0] ? resolve(spec, s.anyOf[0]) : s;
}

const typeOf = s => (Array.isArray(s.type) ? s.type.find(t => t !== 'null') : s.type)
  ?? (s.properties || s.additionalProperties ? 'object' : 'any');

export function typeLabel(spec, schema) {
  const s = resolve(spec, schema);
  const type = typeOf(s);
  if (type === 'array') return `${typeLabel(spec, s.items)}[]`;
  const name = schema?.$ref?.split('/').pop();
  if (s.enum) return s.enum.join(' | ');
  return name ?? (s.format ? `${type} (${s.format})` : type);
}

export const isFile = (spec, schema) => {
  const s = resolve(spec, schema);
  return s.format === 'binary' || Boolean(s.contentMediaType);
};

export const fields = (spec, schema) => {
  const s = resolve(spec, schema);
  return Object.entries(s.properties ?? {}).map(([name, value]) => ({
    name, schema: value, required: s.required?.includes(name) ?? false,
  }));
};

export const options = (spec, schema) => {
  const s = resolve(spec, schema);
  if (typeOf(s) === 'boolean') return ['true', 'false'];
  return s.enum ?? null;
};

export const defaultOf = (spec, schema) => resolve(spec, schema).default;

/** A plausible sample value used to prefill request bodies. */
export function sample(spec, schema, seen = new Set()) {
  if (schema?.$ref) {
    if (seen.has(schema.$ref)) return null;
    seen = new Set(seen).add(schema.$ref);
  }
  const s = resolve(spec, schema);
  const given = s.example ?? s.examples?.[0] ?? s.default ?? s.enum?.[0];
  if (given !== undefined) return given;
  switch (typeOf(s)) {
    case 'object': return Object.fromEntries(Object.entries(s.properties ?? {})
      .map(([k, v]) => [k, sample(spec, v, seen)]));
    case 'array': return [sample(spec, s.items, seen)];
    case 'integer': case 'number': return Math.max(s.minimum ?? 0, s.exclusiveMinimum ?? 0, 1);
    case 'boolean': return true;
    case 'string':
      if (s.format === 'date-time') return new Date().toISOString();
      if (s.format === 'email') return 'user@example.com';
      return 'string';
    default: return null;
  }
}

/** Schema as a nested list model: [{name, type, required, children}]. */
export function shape(spec, schema, seen = new Set()) {
  if (schema?.$ref) {
    if (seen.has(schema.$ref)) return [];
    seen = new Set(seen).add(schema.$ref);
  }
  const s = resolve(spec, schema);
  if (typeOf(s) === 'array') return shape(spec, s.items, seen);
  return fields(spec, s).map(f => ({
    name: f.name,
    required: f.required,
    type: typeLabel(spec, f.schema),
    children: shape(spec, f.schema, seen),
  }));
}
