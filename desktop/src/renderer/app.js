// Arranque de la interfaz: barra de pestañas, barra de búsqueda, menú contextual,
// atajos de teclado y restaurar las pestañas de la última vez.

import { el, icons, store, toast, videoUrl, channelUrl } from './util.js';
import { TabManager } from './tabs.js';

const np = window.np;
const $ = (id) => document.getElementById(id);

/* -------------------------------------------------------------------------------------------
 * Ajustes
 * ----------------------------------------------------------------------------------------- */
const settings = (() => {
  let values = { autoplayNext: true, sponsorblock: true, dislikes: true, updates: true,
    theme: 'dark', maxHeight: 0 };
  try {
    values = { ...values, ...JSON.parse(localStorage.getItem('npr.settings') || '{}') };
  } catch {
    // valores por defecto
  }
  return { values, save: (v) => {
    localStorage.setItem('npr.settings', JSON.stringify(v));
    applyTheme();
  } };
})();

const systemLight = window.matchMedia('(prefers-color-scheme: light)');
function applyTheme() {
  const { theme } = settings.values;
  const light = theme === 'light' || (theme === 'system' && systemLight.matches);
  document.documentElement.dataset.theme = light ? 'light' : 'dark';
  np.theme(light).catch(() => {});
}
systemLight.addEventListener('change', applyTheme);
applyTheme();

/* -------------------------------------------------------------------------------------------
 * Íconos de la barra
 * ----------------------------------------------------------------------------------------- */
$('newtab').innerHTML = icons.plus;
$('back').innerHTML = icons.back;
$('forward').innerHTML = icons.forward;
$('reload').innerHTML = icons.reload;
$('searchbtn').innerHTML = icons.search;
$('library').innerHTML = icons.library;
$('settings').innerHTML = icons.gear;
$('logo').querySelector('.logo-mark').innerHTML = icons.play;
if (np.platform !== 'win32') {
  document.body.classList.add('not-windows');
}

/* -------------------------------------------------------------------------------------------
 * Pestañas
 * ----------------------------------------------------------------------------------------- */
let saveTimer = null;
const tabs = new TabManager({
  strip: $('tabs'),
  pages: $('pages'),
  showMenu: (x, y, items) => showMenu(x, y, items),
  settings,
  onActiveChanged: (tab) => {
    $('back').disabled = !tab.canBack;
    $('forward').disabled = !tab.canForward;
    const r = tab.route;
    const input = $('search');
    if (document.activeElement !== input) {
      input.value = r.type === 'search' ? r.q : '';
    }
  },
  onTabMenu: (tab, e) => showMenu(e.clientX, e.clientY, [
    ['Nueva pestaña a la derecha', () => tabs.open({ type: 'home' }, { newTab: true,
      from: tab })],
    ['Recargar', () => tab.reload()],
    ['Duplicar', () => tabs.duplicate(tab)],
    null,
    ['Cerrar', () => tabs.close(tab)],
    ['Cerrar las demás', () => tabs.closeOthers(tab)],
    ['Cerrar las de la derecha', () => tabs.closeRight(tab)],
    null,
    ['Reabrir pestaña cerrada', () => tabs.reopenClosed(), !tabs.closed.length],
  ]),
  onChange: () => {
    clearTimeout(saveTimer);
    saveTimer = setTimeout(saveSession, 800);
  },
});

function saveSession() {
  store.setSession(tabs.serialize());
}

window.addEventListener('beforeunload', saveSession);

/* Restaurar las pestañas de la última vez (sin que empiece a sonar nada). */
function restore() {
  const s = store.session();
  if (s && Array.isArray(s.tabs) && s.tabs.length) {
    s.tabs.forEach((t, i) => tabs.restoreTab(t, { activate: i === s.active, lazy: true }));
    if (!tabs.active) {
      tabs.activate(tabs.tabs[0]);
    }
  } else {
    tabs.add({ type: 'home' });
  }
}

/* -------------------------------------------------------------------------------------------
 * Abrir rutas desde enlaces de la página (delegado: tarjetas, canales, chips)
 * ----------------------------------------------------------------------------------------- */
function routeOf(target) {
  const node = target.closest('[data-route]');
  if (!node || !node.dataset.route) {
    return null;
  }
  try {
    return { route: JSON.parse(node.dataset.route), node };
  } catch {
    return null;
  }
}

function openFromEvent(route, e, node) {
  const background = e.button === 1 || e.ctrlKey || e.metaKey;
  const newTab = background || e.shiftKey;
  const replace = Boolean(node && node.dataset.replace);
  tabs.open(route, { newTab, background: background && !e.shiftKey, replace,
    from: newTab ? tabs.active : null });
}

document.addEventListener('click', (e) => {
  const link = e.target.closest('a[data-url]');
  if (link && !e.target.closest('[data-route]')) {
    e.preventDefault();
    handleUrl(link.dataset.url, e);
    return;
  }
  const hit = routeOf(e.target);
  if (hit) {
    e.preventDefault();
    e.stopPropagation();
    openFromEvent(hit.route, e, hit.node);
    return;
  }
  if (e.target.closest('a[href="#"]')) {
    e.preventDefault();
  }
});

// clic con la rueda: abrir en otra pestaña (sin desplazamiento automático)
document.addEventListener('mousedown', (e) => {
  if (e.button === 1 && routeOf(e.target)) {
    e.preventDefault();
  }
});
document.addEventListener('auxclick', (e) => {
  if (e.button !== 1) {
    return;
  }
  const hit = routeOf(e.target);
  if (hit) {
    e.preventDefault();
    openFromEvent(hit.route, e, hit.node);
  }
});

document.addEventListener('contextmenu', (e) => {
  if (e.target.closest('input, textarea')) {
    return;
  }
  const hit = routeOf(e.target);
  if (!hit) {
    e.preventDefault();
    return;
  }
  e.preventDefault();
  const r = hit.route;
  const url = r.type === 'watch' ? videoUrl(r.id) : r.type === 'channel' ? channelUrl(r.id)
    : null;
  const items = [
    ['Abrir', () => tabs.open(r)],
    ['Abrir en pestaña nueva', () => tabs.open(r, { newTab: true })],
    ['Abrir en segundo plano', () => tabs.open(r, { background: true })],
  ];
  if (url) {
    items.push(null,
      ['Copiar enlace', () => { np.copy(url); toast('Enlace copiado'); }],
      ['Abrir en el navegador', () => np.openExternal(url)]);
  }
  const video = hit.node.closest('[data-video]');
  if (video) {
    try {
      const v = JSON.parse(video.dataset.video);
      items.push(null, [store.inList('later', v.id) ? 'Quitar de Ver más tarde'
        : 'Guardar en Ver más tarde', () => toast(store.toggleInList('later', v)
        ? 'Guardado en Ver más tarde' : 'Quitado de Ver más tarde')]);
      if (v.channelId) {
        items.push(null, [`Ir al canal${v.channel ? `: ${v.channel}` : ''}`,
          () => tabs.open({ type: 'channel', id: v.channelId })]);
      }
    } catch {
      // sin datos del video
    }
  }
  showMenu(e.clientX, e.clientY, items);
});

/* -------------------------------------------------------------------------------------------
 * Menú contextual
 * ----------------------------------------------------------------------------------------- */
const menu = $('menu');
function showMenu(x, y, items) {
  menu.replaceChildren(...items.map((it) => (it === null ? el('div.menu-sep')
    : el('button.menu-item', { text: it[0], disabled: it[2] || null, onclick: () => {
      hideMenu();
      it[1]();
    } }))));
  menu.hidden = false;
  const r = menu.getBoundingClientRect();
  menu.style.left = `${Math.min(x, window.innerWidth - r.width - 6)}px`;
  menu.style.top = `${Math.min(y, window.innerHeight - r.height - 6)}px`;
}
function hideMenu() {
  menu.hidden = true;
}
document.addEventListener('mousedown', (e) => {
  if (!menu.hidden && !e.target.closest('#menu')) {
    hideMenu();
  }
}, true);
window.addEventListener('blur', hideMenu);

/* -------------------------------------------------------------------------------------------
 * Barra: atrás, adelante, recargar, logo, biblioteca, nueva pestaña
 * ----------------------------------------------------------------------------------------- */
$('back').onclick = () => tabs.active && tabs.active.go(-1);
$('forward').onclick = () => tabs.active && tabs.active.go(1);
$('reload').onclick = () => tabs.active && tabs.active.reload();
$('newtab').onclick = () => tabs.add({ type: 'home' });
$('logo').addEventListener('click', (e) => {
  e.preventDefault();
  openFromEvent({ type: 'home' }, e);
});
$('logo').addEventListener('auxclick', (e) => {
  if (e.button === 1) {
    openFromEvent({ type: 'home' }, e);
  }
});
$('settings').onclick = (e) => openFromEvent({ type: 'settings' }, e);
$('library').onclick = (e) => openFromEvent({ type: 'library' }, e);
document.querySelector('#tabstrip .drag-fill').addEventListener('dblclick', () => {
  tabs.add({ type: 'home' });
});

/* -------------------------------------------------------------------------------------------
 * Búsqueda con sugerencias; también acepta enlaces de YouTube
 * ----------------------------------------------------------------------------------------- */
const input = $('search');
const suggest = $('suggest');
let suggestTimer = null;
let suggestIndex = -1;
let suggestions = [];

async function handleUrl(url, e = {}) {
  try {
    const target = await np.resolve(url);
    if (target && target.type === 'watch') {
      openFromEvent({ type: 'watch', id: target.id, t: target.t ? parseInt(target.t, 10)
        : undefined }, e);
      return true;
    }
    if (target && target.type === 'channel') {
      openFromEvent({ type: 'channel', id: target.id }, e);
      return true;
    }
    if (target && target.type === 'playlist') {
      openFromEvent({ type: 'playlist', id: target.id }, e);
      return true;
    }
    if (target && target.type === 'search') {
      openFromEvent({ type: 'search', q: target.q }, e);
      return true;
    }
  } catch {
    // no es un enlace que la app entienda
  }
  np.openExternal(url);
  return false;
}

function runSearch(query, e = {}) {
  const q = query.trim();
  if (!q) {
    return;
  }
  closeSuggest();
  input.blur();
  if (/^https?:\/\//i.test(q)) {
    handleUrl(q, e);
    return;
  }
  openFromEvent({ type: 'search', q }, e);
}

$('searchform').addEventListener('submit', (e) => {
  e.preventDefault();
  const q = suggestIndex >= 0 ? suggestions[suggestIndex] : input.value;
  runSearch(q);
});

function closeSuggest() {
  suggest.hidden = true;
  suggestIndex = -1;
}

function paintSuggest() {
  suggest.replaceChildren(...suggestions.map((s, i) => el(
    `li${i === suggestIndex ? '.selected' : ''}`, { html: `${icons.search}<span></span>`,
      onmousedown: (e) => {
        e.preventDefault();
        input.value = s;
        runSearch(s, e);
      } })));
  suggest.querySelectorAll('li span').forEach((span, i) => { span.textContent = suggestions[i]; });
  suggest.hidden = !suggestions.length;
}

input.addEventListener('input', () => {
  clearTimeout(suggestTimer);
  const q = input.value;
  if (!q.trim() || /^https?:/i.test(q)) {
    suggestions = [];
    closeSuggest();
    return;
  }
  suggestTimer = setTimeout(async () => {
    try {
      suggestions = await np.suggestions(q);
      suggestIndex = -1;
      if (document.activeElement === input && input.value === q) {
        paintSuggest();
      }
    } catch {
      suggestions = [];
    }
  }, 180);
});
input.addEventListener('keydown', (e) => {
  if (e.key === 'Enter' && e.altKey) {
    // Alt+Enter: buscar en una pestaña nueva, como en el navegador
    e.preventDefault();
    runSearch(suggestIndex >= 0 ? suggestions[suggestIndex] : input.value, { shiftKey: true });
    return;
  }
  if (suggest.hidden) {
    return;
  }
  const n = suggestions.length;
  if (e.key === 'ArrowDown') {
    e.preventDefault();
    suggestIndex = suggestIndex + 1 >= n ? -1 : suggestIndex + 1;
    paintSuggest();
  } else if (e.key === 'ArrowUp') {
    e.preventDefault();
    suggestIndex = suggestIndex - 1 < -1 ? n - 1 : suggestIndex - 1;
    paintSuggest();
  } else if (e.key === 'Escape') {
    closeSuggest();
  }
});
input.addEventListener('blur', () => setTimeout(closeSuggest, 120));
input.addEventListener('focus', () => input.select());

/* -------------------------------------------------------------------------------------------
 * Atajos de teclado
 * ----------------------------------------------------------------------------------------- */
document.addEventListener('keydown', (e) => {
  const typing = e.target.closest('input, textarea, select, [contenteditable]');
  const ctrl = e.ctrlKey || e.metaKey;
  const tab = tabs.active;
  const key = e.key.toLowerCase();

  if (ctrl && e.shiftKey && key === 't') {
    e.preventDefault();
    tabs.reopenClosed();
  } else if (ctrl && key === 't') {
    e.preventDefault();
    tabs.add({ type: 'home' });
    input.focus();
  } else if (ctrl && key === 'w') {
    e.preventDefault();
    if (tab) {
      tabs.close(tab);
    }
  } else if (ctrl && e.key === 'Tab') {
    e.preventDefault();
    tabs.cycle(e.shiftKey ? -1 : 1);
  } else if (ctrl && (e.key === 'PageDown' || e.key === 'PageUp')) {
    e.preventDefault();
    tabs.cycle(e.key === 'PageDown' ? 1 : -1);
  } else if (ctrl && /^[1-9]$/.test(e.key)) {
    e.preventDefault();
    const n = Number(e.key);
    tabs.activate(n === 9 ? tabs.tabs[tabs.tabs.length - 1] : tabs.tabs[n - 1]);
  } else if (e.altKey && e.key === 'ArrowLeft') {
    e.preventDefault();
    if (tab) {
      tab.go(-1);
    }
  } else if (e.altKey && e.key === 'ArrowRight') {
    e.preventDefault();
    if (tab) {
      tab.go(1);
    }
  } else if ((ctrl && key === 'l') || (!typing && e.key === '/')) {
    e.preventDefault();
    input.focus();
  } else if (e.key === 'F5' || (ctrl && key === 'r')) {
    e.preventDefault();
    if (tab) {
      tab.reload();
    }
  } else if (!typing && !ctrl && !e.altKey && tab && tab.page && tab.page.togglePlay) {
    const p = tab.page;
    const actions = {
      ' ': () => p.togglePlay(), k: () => p.togglePlay(),
      j: () => p.seekBy(-10), l: () => p.seekBy(10),
      arrowleft: () => p.seekBy(-5), arrowright: () => p.seekBy(5),
      f: () => p.toggleFullscreen(), m: () => p.toggleMute(),
    };
    // la barra espaciadora sobre un botón enfocado con el teclado pulsa ese botón
    const onButton = key === ' ' && e.target.matches('button:focus-visible, a:focus-visible');
    if (actions[key] && !onButton) {
      e.preventDefault();
      actions[key]();
    }
  }
});

// botones laterales del mouse: atrás / adelante
document.addEventListener('mouseup', (e) => {
  if (e.button === 3 && tabs.active) {
    e.preventDefault();
    tabs.active.go(-1);
  } else if (e.button === 4 && tabs.active) {
    e.preventDefault();
    tabs.active.go(1);
  }
});

np.onOpenLink((url) => handleUrl(url, { shiftKey: true }));

restore();

if (settings.values.updates) {
  np.newerVersion().then((n) => {
    if (n) {
      toast(`Hay una versión nueva (#${n.build}). Está en Ajustes.`, 6000);
    }
  }).catch(() => {});
}
