import { h, initTheme } from './ui.js';

const $ = id => document.getElementById(id);
initTheme($('theme'));

// Decorative example: [method, path, start %, width %, [dns, connect, tls, wait, download]]
const TRACES = [
  ['POST', '/api/session', 0, 16, [8, 20, 31, 92, 9]], ['GET', '/api/account', 16.5, 7, [0, 0, 0, 64, 8]],
  ['GET', '/api/users', 17, 10, [0, 0, 0, 88, 12]], ['GET', '/api/products', 17.5, 20, [0, 0, 0, 171, 26]],
  ['GET', '/api/orders', 18, 6, [0, 0, 0, 54, 7]], ['GET', '/api/users/1', 38, 9, [0, 0, 0, 76, 10]],
  ['GET', '/api/products/2', 38.5, 12, [0, 0, 0, 104, 11]], ['POST', '/api/orders', 47, 21, [6, 17, 28, 148, 14]],
  ['PATCH', '/api/users/1/role', 50.5, 11, [0, 0, 0, 97, 8]], ['POST', '/api/products', 61, 15, [0, 0, 0, 132, 16]],
  ['GET', '/api/payments', 70, 14, [0, 0, 0, 84, 8]], ['GET', '/api/notifications', 84, 14, [0, 0, 0, 118, 22]],
];
$('waterfall').append(...TRACES.map(([method, path, left, width, phases]) => h('div', { class: 'trace' },
  h('div', { class: 'what' }, h('b', { class: `m-${method}` }, method), h('span', {}, path)),
  h('div', { class: 'lane' }, h('div', { class: 'bar', style: `left:${left}%;width:${width}%;animation-delay:${left * 13}ms` },
    phases.map((ms, i) => ms > 0 && h('span', { style: `flex:${ms} 0 0;background:var(--w${i + 1})` })))))));

$('show').onclick = () => {
  const shown = $('password').type === 'password';
  $('password').type = shown ? 'text' : 'password';
  $('show').textContent = shown ? 'Hide' : 'Show';
  $('show').setAttribute('aria-pressed', String(shown));
};

const options = () => fetch('options.json').then(res => (res.ok ? res.json() : null));

// No security in the application: there is nothing to log in to.
options().then(found => {
  if (!found) return location.replace('index.html');
  if (!found.name) return;
  $('heading').textContent = `Log in to ${found.name}`;
  document.title = `${found.name} - API Vision`;
});

$('form').onsubmit = async event => {
  event.preventDefault();
  const username = $('username').value.trim();
  const password = $('password').value;
  $('usernameError').hidden = Boolean(username);
  $('passwordError').hidden = Boolean(password);
  $('username').setAttribute('aria-invalid', String(!username));
  $('password').setAttribute('aria-invalid', String(!password));
  $('formError').hidden = true;
  if (!username || !password) return;
  try {
    const csrf = await options();
    const form = new URLSearchParams({ username, password });
    if ($('keep').checked) form.set('keep', 'true');
    const res = await fetch('login', { method: 'POST', headers: csrf?.token ? { [csrf.header]: csrf.token } : {}, body: form });
    if (res.ok) return location.replace('index.html');
    $('formError').textContent = res.status === 401 ? 'The username or password is not right.' : `Log in failed with status ${res.status}.`;
  } catch {
    $('formError').textContent = 'The server did not answer. Check that the application is running.';
  }
  $('formError').hidden = false;
};
