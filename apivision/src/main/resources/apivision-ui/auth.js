// Which authorization an operation asks for, according to the OpenAPI document.

/** Offered for hand-written requests, and when a server asks for credentials the document never mentions. */
const EXTRA = {
  'Bearer token': { type: 'http', scheme: 'bearer' },
  'Basic': { type: 'http', scheme: 'basic' },
};

/** SOAP's own log in, written into the envelope instead of an HTTP header. */
export const WSSE = { 'wsse-text': 'WS-Security username, plain password', 'wsse-digest': 'WS-Security username, password digest' };

export const schemeOf = (spec, name) => spec.components?.securitySchemes?.[name] ?? EXTRA[name];

/** Alternative sets of scheme names. Empty when the operation is open. */
export const requirementsOf = (spec, op) => (op?.security ?? spec.security ?? [])
  .map(requirement => Object.keys(requirement))
  .filter(names => names.length);

export function authChoices(spec, op, challenged, soap) {
  let sets = requirementsOf(spec, op);
  if (!op || (challenged && !sets.length)) {
    sets = [...Object.keys(spec.components?.securitySchemes ?? {}), ...Object.keys(EXTRA)].map(name => [name]);
  }
  const kind = scheme => (scheme?.type === 'apiKey' ? 'API key' : scheme?.scheme === 'basic' ? 'Basic'
    : scheme?.type === 'oauth2' || scheme?.type === 'openIdConnect' ? 'OAuth token' : 'Bearer token');
  const label = name => (EXTRA[name] && !spec.components?.securitySchemes?.[name] ? name : `${kind(schemeOf(spec, name))} (${name})`);
  return [{ value: 'none', label: 'No authorization', names: [] },
    ...sets.map(names => ({ value: names.join(' + '), label: names.map(label).join(' + '), names })),
    ...(soap ? Object.entries(WSSE).map(([value, text]) => ({ value, label: text, names: [value] })) : [])];
}

/** Adds the chosen credentials to the URL and headers. */
export function applyAuth(spec, names, secrets, url, headers) {
  for (const name of names) {
    const scheme = schemeOf(spec, name);
    const secret = secrets[name];
    if (!scheme || !secret) continue;
    if (scheme.type === 'apiKey') {
      if (scheme.in === 'header') headers[scheme.name] = secret;
      else if (scheme.in === 'query') url.searchParams.append(scheme.name, secret);
      // Cookie keys are sent by the browser from its own cookie store.
    } else if (scheme.scheme === 'basic') headers.Authorization = `Basic ${btoa(secret)}`;
    else if (scheme.type === 'http' && scheme.scheme !== 'bearer') headers.Authorization = `${scheme.scheme} ${secret}`;
    else headers.Authorization = `Bearer ${secret}`;
  }
}
