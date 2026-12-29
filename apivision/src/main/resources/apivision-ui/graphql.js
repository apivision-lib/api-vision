// Reads a GraphQL schema by introspection and writes a starting query for each operation.
import { h } from './ui.js';

const REF = 'kind name ofType { kind name ofType { kind name ofType { kind name ofType { kind name } } } }';
const VALUE = `name description type { ${REF} } defaultValue`;

export const INTROSPECTION = `query Introspection {
  __schema {
    queryType { name }
    mutationType { name }
    subscriptionType { name }
    types {
      kind name
      fields(includeDeprecated: true) { name description isDeprecated args { ${VALUE} } type { ${REF} } }
      inputFields { ${VALUE} }
      enumValues { name }
    }
  }
}`;

const named = type => (type.ofType ? named(type.ofType) : type);
const required = value => value.type.kind === 'NON_NULL' && value.defaultValue === null;

export const typeLabel = type => (type.kind === 'NON_NULL' ? `${typeLabel(type.ofType)}!`
  : type.kind === 'LIST' ? `[${typeLabel(type.ofType)}]` : type.name);

/** A plausible value for a variable, so a new mutation can be sent after small edits. */
function sample(types, type, name, seen = new Set()) {
  if (type.kind === 'NON_NULL') return sample(types, type.ofType, name, seen);
  if (type.kind === 'LIST') return [sample(types, type.ofType, name, seen)];
  const full = types.get(type.name);
  if (type.kind === 'ENUM') return full.enumValues[0]?.name ?? null;
  if (type.kind === 'INPUT_OBJECT') {
    if (seen.has(type.name)) return null;
    const inner = new Set(seen).add(type.name);
    return Object.fromEntries(full.inputFields.map(f => [f.name, sample(types, f.type, f.name, inner)]));
  }
  if (type.name === 'String' && /email/i.test(name)) return 'user@example.com';
  return { Int: 1, Float: 1, Boolean: true, ID: '1' }[type.name] ?? 'string';
}

/** The fields to ask for: every plain one, and nested objects two levels down, never around a cycle. */
function selection(types, type, depth, seen, indent) {
  const target = types.get(named(type).name);
  if (!target || target.kind === 'SCALAR' || target.kind === 'ENUM') return '';
  const inner = new Set(seen).add(target.name);
  const lines = (target.fields ?? [])
    .filter(f => !f.isDeprecated && !f.args.some(required))
    .map(f => {
      const child = types.get(named(f.type).name);
      if (child.kind === 'SCALAR' || child.kind === 'ENUM') return `${indent}${f.name}`;
      if (depth <= 0 || inner.has(child.name)) return null;
      const below = selection(types, f.type, depth - 1, inner, `${indent}  `);
      return below && `${indent}${f.name}${below}`;
    })
    .filter(Boolean);
  if (!lines.length) lines.push(`${indent}__typename`);
  return ` {\n${lines.join('\n')}\n${indent.slice(2)}}`;
}

/** Every query, mutation and subscription, each with a ready document and variables. */
export function graphqlOperations(schema) {
  const types = new Map(schema.types.map(t => [t.name, t]));
  return [['query', schema.queryType], ['mutation', schema.mutationType], ['subscription', schema.subscriptionType]].flatMap(([kind, root]) =>
    (types.get(root?.name)?.fields ?? []).map(field => {
      const title = field.name[0].toUpperCase() + field.name.slice(1);
      const declared = field.args.map(a => `$${a.name}: ${typeLabel(a.type)}`).join(', ');
      const passed = field.args.map(a => `${a.name}: $${a.name}`).join(', ');
      const call = `${field.name}${passed && `(${passed})`}${selection(types, field.type, 2, new Set(), '    ')}`;
      const variables = Object.fromEntries(field.args.filter(required).map(a => [a.name, sample(types, a.type, a.name)]));
      return {
        kind,
        name: field.name,
        description: field.description,
        deprecated: field.isDeprecated,
        args: field.args.map(a => ({ name: a.name, type: typeLabel(a.type), required: required(a), description: a.description })),
        type: typeLabel(field.type),
        query: `${kind} ${title}${declared && `(${declared})`} {\n  ${call}\n}`,
        variables: Object.keys(variables).length ? JSON.stringify(variables, null, 2) : '',
      };
    }));
}

const TOKENS = /(#.*)|("(?:[^"\\]|\\.)*"?)|(\$\w+)|(-?\d+(?:\.\d+)?)|\b(query|mutation|subscription|fragment|on|true|false|null)\b|([A-Za-z_]\w*)(\s*:)?|([^#"$\w-]+|.)/g;

/** Colors one line of a GraphQL document. */
export function highlightGraphql(line) {
  return [...line.matchAll(TOKENS)].map(([all, comment, string, variable, number, keyword, name, colon]) => {
    if (name) return [h('span', { class: colon ? 't-k' : '' }, name), colon && h('span', { class: 't-p' }, colon)];
    const kind = comment ? 't-p' : string ? 't-s' : variable || number ? 't-n' : keyword ? 't-b' : 't-p';
    return h('span', { class: kind }, all);
  });
}
