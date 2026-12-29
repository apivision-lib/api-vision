// Small helpers shared by the workspace and the log-in page.

/** Builds DOM nodes. Strings become text nodes, so spec content is never parsed as HTML. */
export function h(tag, props = {}, ...children) {
  const node = document.createElement(tag);
  for (const [key, value] of Object.entries(props)) {
    if (value === undefined || value === null || value === false) continue;
    if (key.startsWith('on')) node.addEventListener(key.slice(2), value);
    else if (key === 'class') node.className = value;
    else if (key === 'value') node.value = value;
    else if (key === 'checked') node.checked = value;
    else node.setAttribute(key, value === true ? '' : value);
  }
  node.append(...children.flat(Infinity).filter(c => c !== null && c !== undefined && c !== false));
  return node;
}

export function initTheme(button) {
  const apply = theme => {
    document.documentElement.dataset.theme = theme;
    const label = `Switch to ${theme === 'dark' ? 'light' : 'dark'} theme`;
    button.setAttribute('aria-label', label);
    button.title = label;
  };
  apply(localStorage.getItem('apivision.theme') ?? (matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'));
  button.onclick = () => {
    const next = document.documentElement.dataset.theme === 'dark' ? 'light' : 'dark';
    localStorage.setItem('apivision.theme', next);
    apply(next);
  };
}

/**
 * A select drawn by the page instead of the operating system.
 * Choices are {value, label, class}. The list sits in the top layer, so scrolling panels never clip it.
 */
export function dropdown({ id, label, value, choices, onpick, ...props }) {
  const chosen = choices.find(c => c.value === value) ?? choices[0];
  const open = () => {
    const menu = h('div', { class: 'menu', popover: 'auto', role: 'listbox', 'aria-label': label },
      choices.map(c => h('button', {
        type: 'button', role: 'option', 'aria-selected': String(c === chosen),
        onclick: () => { menu.hidePopover(); onpick(c.value); document.getElementById(id)?.focus(); },
      }, h('span', { class: 'tick', 'aria-hidden': 'true' }, c === chosen ? '✓' : ''), h('span', { class: c.class }, c.label))));
    menu.addEventListener('toggle', e => {
      if (e.newState !== 'closed') return;
      menu.remove();
      button.setAttribute('aria-expanded', 'false');
    });
    menu.addEventListener('keydown', e => {
      const items = [...menu.children];
      const at = items.indexOf(document.activeElement);
      const next = { ArrowDown: at + 1, ArrowUp: at - 1, Home: 0, End: items.length - 1 }[e.key];
      if (e.key === 'Tab') menu.hidePopover();
      if (next === undefined) return;
      e.preventDefault();
      items[(next + items.length) % items.length].focus();
    });
    document.body.append(menu);
    menu.showPopover();
    const box = button.getBoundingClientRect();
    menu.style.minWidth = `${box.width}px`;
    menu.style.left = `${Math.max(8, Math.min(box.left, innerWidth - menu.offsetWidth - 8))}px`;
    const below = box.bottom + 6;
    menu.style.top = `${below + menu.offsetHeight > innerHeight - 8 ? Math.max(8, box.top - menu.offsetHeight - 6) : below}px`;
    button.setAttribute('aria-expanded', 'true');
    menu.children[choices.indexOf(chosen)].focus();
  };
  const button = h('button', {
    type: 'button', id, ...props, class: `dropdown ${props.class ?? ''}`,
    'aria-label': `${label}: ${chosen.label}`, 'aria-haspopup': 'listbox', 'aria-expanded': 'false',
    onclick: open,
    onkeydown: e => { if (e.key === 'ArrowDown' || e.key === 'ArrowUp') { e.preventDefault(); open(); } },
  }, h('span', { class: chosen.class }, chosen.label), h('span', { class: 'chevron', 'aria-hidden': 'true' }));
  return button;
}
