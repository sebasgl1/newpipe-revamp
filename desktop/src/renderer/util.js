// Utilidades de la interfaz: íconos, creación de elementos, datos guardados y formatos.

const P = (d) => `<svg viewBox="0 0 24 24" aria-hidden="true"><path d="${d}"/></svg>`;

export const icons = {
  back: P('M20 11H7.83l5.59-5.59L12 4l-8 8 8 8 1.41-1.41L7.83 13H20v-2z'),
  forward: P('M12 4l-1.41 1.41L16.17 11H4v2h12.17l-5.58 5.59L12 20l8-8z'),
  reload: P('M17.65 6.35A7.96 7.96 0 0 0 12 4a8 8 0 1 0 7.73 10h-2.08A6 6 0 1 1 12 6c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35z'),
  plus: P('M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z'),
  close: P('M19 6.41 17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z'),
  search: P('M15.5 14h-.79l-.28-.27A6.47 6.47 0 0 0 16 9.5 6.5 6.5 0 1 0 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z'),
  library: P('M4 6H2v14c0 1.1.9 2 2 2h14v-2H4V6zm16-4H8c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2zm-8 12.5v-9l6 4.5-6 4.5z'),
  home: P('M10 20v-6h4v6h5v-8h3L12 3 2 12h3v8z'),
  play: P('M8 5v14l11-7z'),
  speaker: P('M3 9v6h4l5 5V4L7 9H3zm13.5 3A4.5 4.5 0 0 0 14 7.97v8.05c1.48-.73 2.5-2.25 2.5-4.02z'),
  pause: P('M6 19h4V5H6v14zm8-14v14h4V5h-4z'),
  share: P('M18 16.08c-.76 0-1.44.3-1.96.77L8.91 12.7c.05-.23.09-.46.09-.7s-.04-.47-.09-.7l7.05-4.11A2.99 2.99 0 0 0 21 5a3 3 0 1 0-5.91.7L8.04 9.81A2.99 2.99 0 0 0 3 12a3 3 0 0 0 5.04 2.19l7.12 4.16c-.05.21-.08.43-.08.65A2.92 2.92 0 1 0 18 16.08z'),
  external: P('M19 19H5V5h7V3H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14c1.1 0 2-.9 2-2v-7h-2v7zM14 3v2h3.59l-9.83 9.83 1.41 1.41L19 6.41V10h2V3h-7z'),
  like: P('M1 21h4V9H1v12zm22-11c0-1.1-.9-2-2-2h-6.31l.95-4.57.03-.32c0-.41-.17-.79-.44-1.06L14.17 1 7.59 7.59C7.22 7.95 7 8.45 7 9v10c0 1.1.9 2 2 2h9c.83 0 1.54-.5 1.84-1.22l3.02-7.05c.09-.23.14-.47.14-.73v-2z'),
  bell: P('M12 22c1.1 0 2-.9 2-2h-4a2 2 0 0 0 2 2zm6-6v-5c0-3.07-1.64-5.64-4.5-6.32V4a1.5 1.5 0 0 0-3 0v.68C7.63 5.36 6 7.92 6 11v5l-2 2v1h16v-1l-2-2z'),
  history: P('M13 3a9 9 0 0 0-9 9H1l3.89 3.89.07.14L9 12H6c0-3.87 3.13-7 7-7s7 3.13 7 7-3.13 7-7 7c-1.93 0-3.68-.79-4.94-2.06l-1.42 1.42A8.95 8.95 0 0 0 13 21a9 9 0 0 0 0-18zm-1 5v5l4.28 2.54.72-1.21-3.5-2.08V8H12z'),
  verified: P('M12 2C6.5 2 2 6.5 2 12s4.5 10 10 10 10-4.5 10-10S17.5 2 12 2zM9.8 17.3l-4.2-4.1L7 11.8l2.8 2.7L17 7.4l1.4 1.4-8.6 8.5z'),
  dislike: P('M15 3H6c-.83 0-1.54.5-1.84 1.22l-3.02 7.05c-.09.23-.14.47-.14.73v2c0 1.1.9 2 2 2h6.31l-.95 4.57-.03.32c0 .41.17.79.44 1.06L9.83 23l6.59-6.59c.36-.36.58-.86.58-1.41V5c0-1.1-.9-2-2-2zm4 0v12h4V3h-4z'),
  later: P('M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zm0 18a8 8 0 1 1 0-16 8 8 0 0 1 0 16zm.5-13H11v6l5.2 3.2.8-1.3-4.5-2.7V7z'),
  check: P('M9 16.17 4.83 12l-1.42 1.41L9 19 21 7l-1.41-1.41z'),
  download: P('M19 9h-4V3H9v6H5l7 7 7-7zM5 18v2h14v-2H5z'),
  gear: P('M19.14 12.94a7.07 7.07 0 0 0 0-1.88l2.03-1.58a.5.5 0 0 0 .12-.61l-1.92-3.32a.49.49 0 0 0-.59-.22l-2.39.96a7.03 7.03 0 0 0-1.62-.94l-.36-2.54a.48.48 0 0 0-.48-.41h-3.84a.47.47 0 0 0-.47.41l-.36 2.54c-.59.24-1.13.57-1.62.94l-2.39-.96a.48.48 0 0 0-.59.22L2.74 8.87a.47.47 0 0 0 .12.61l2.03 1.58a7.07 7.07 0 0 0 0 1.88l-2.03 1.58a.5.5 0 0 0-.12.61l1.92 3.32c.12.22.37.29.59.22l2.39-.96c.5.38 1.03.7 1.62.94l.36 2.54c.05.24.24.41.48.41h3.84c.24 0 .44-.17.47-.41l.36-2.54c.59-.24 1.13-.56 1.62-.94l2.39.96c.22.08.47 0 .59-.22l1.92-3.32a.47.47 0 0 0-.12-.61l-2.01-1.58zM12 15.6a3.6 3.6 0 1 1 0-7.2 3.6 3.6 0 0 1 0 7.2z'),
  error: P('M11 15h2v2h-2zm0-8h2v6h-2zm.99-5C6.47 2 2 6.48 2 12s4.47 10 9.99 10C17.52 22 22 17.52 22 12S17.52 2 11.99 2zM12 20c-4.42 0-8-3.58-8-8s3.58-8 8-8 8 3.58 8 8-3.58 8-8 8z'),
};

/* Crea un elemento: el('div.clase#id', {atributos}, hijos...) */
export function el(spec, attrs = {}, ...children) {
  const m = spec.match(/^([a-z0-9]+)?((?:[.#][\w-]+)*)$/i);
  const node = document.createElement((m && m[1]) || 'div');
  for (const part of ((m && m[2]) || '').match(/[.#][\w-]+/g) || []) {
    if (part[0] === '.') {
      node.classList.add(part.slice(1));
    } else {
      node.id = part.slice(1);
    }
  }
  for (const [k, v] of Object.entries(attrs || {})) {
    if (v == null || v === false) {
      continue;
    }
    if (k.startsWith('on') && typeof v === 'function') {
      node.addEventListener(k.slice(2), v);
    } else if (k === 'html') {
      node.innerHTML = v;
    } else if (k === 'text') {
      node.textContent = v;
    } else if (k === 'dataset') {
      Object.assign(node.dataset, v);
    } else {
      node.setAttribute(k, v === true ? '' : v);
    }
  }
  for (const c of children.flat()) {
    if (c == null || c === false) {
      continue;
    }
    node.append(c instanceof Node ? c : document.createTextNode(String(c)));
  }
  return node;
}

export function iconButton(name, title, onclick, extraClass = '') {
  return el(`button.icon-btn${extraClass ? `.${extraClass}` : ''}`,
    { title, 'aria-label': title, html: icons[name], onclick });
}

/* -------------------------------------------------------------------------------------------
 * Datos guardados en este equipo (suscripciones, historial, pestañas)
 * ----------------------------------------------------------------------------------------- */
const read = (key, fallback) => {
  try {
    const v = localStorage.getItem(key);
    return v == null ? fallback : JSON.parse(v);
  } catch {
    return fallback;
  }
};
const write = (key, value) => {
  try {
    localStorage.setItem(key, JSON.stringify(value));
  } catch {
    // almacenamiento lleno o no disponible: se sigue sin guardar
  }
};

export const store = {
  subscriptions: () => read('npr.subs', []),
  isSubscribed: (id) => store.subscriptions().some((s) => s.id === id),
  subscribe(channel) {
    const subs = store.subscriptions().filter((s) => s.id !== channel.id);
    subs.push({ id: channel.id, name: channel.name, avatar: channel.avatar || '' });
    subs.sort((a, b) => a.name.localeCompare(b.name, 'es'));
    write('npr.subs', subs);
  },
  unsubscribe(id) {
    write('npr.subs', store.subscriptions().filter((s) => s.id !== id));
  },
  setSubscriptions(list) {
    write('npr.subs', list);
  },

  /* listas propias: 'later' (Ver más tarde) y 'liked' (Me gusta) */
  list: (name) => read(`npr.list.${name}`, []),
  inList: (name, id) => store.list(name).some((v) => v.id === id),
  toggleInList(name, video) {
    const had = store.inList(name, video.id);
    const rest = store.list(name).filter((v) => v.id !== video.id);
    write(`npr.list.${name}`, had ? rest : [{ kind: 'video', ...video }, ...rest]);
    return !had;
  },

  history: () => read('npr.history', []),
  addHistory(video) {
    const list = store.history().filter((h) => h.id !== video.id);
    list.unshift({ ...video, watchedAt: Date.now() });
    write('npr.history', list.slice(0, 500));
  },
  clearHistory() {
    write('npr.history', []);
    write('npr.progress', {});
  },

  /* minuto en que quedó cada video, para seguir donde iba */
  progress: (id) => read('npr.progress', {})[id] || 0,
  setProgress(id, seconds, duration) {
    const all = read('npr.progress', {});
    if (!duration || seconds < 15 || seconds > duration - 20) {
      delete all[id];
    } else {
      all[id] = Math.floor(seconds);
    }
    const keys = Object.keys(all);
    if (keys.length > 400) {
      delete all[keys[0]];
    }
    write('npr.progress', all);
  },

  session: () => read('npr.session', null),
  setSession(value) {
    write('npr.session', value);
  },

  feedCache: () => read('npr.feed', { at: 0, items: [] }),
  setFeedCache(items) {
    write('npr.feed', { at: Date.now(), items });
  },
};

/* -------------------------------------------------------------------------------------------
 * Formatos
 * ----------------------------------------------------------------------------------------- */
export function formatTime(seconds) {
  const s = Math.max(0, Math.floor(seconds || 0));
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const r = String(s % 60).padStart(2, '0');
  return h ? `${h}:${String(m).padStart(2, '0')}:${r}` : `${m}:${r}`;
}

export function formatCount(n) {
  if (n == null || Number.isNaN(n)) {
    return '';
  }
  if (n >= 1e9) {
    return `${(n / 1e9).toFixed(1).replace('.0', '')} mil M`;
  }
  if (n >= 1e6) {
    return `${(n / 1e6).toFixed(1).replace('.0', '')} M`;
  }
  if (n >= 1e3) {
    return `${(n / 1e3).toFixed(1).replace('.0', '')} k`;
  }
  return String(n);
}

const UNITS = [
  [/segundo|second/i, 1], [/minuto|minute/i, 60], [/hora|hour/i, 3600],
  [/día|dia|day/i, 86400], [/semana|week/i, 604800], [/mes|month/i, 2592000],
  [/año|ano|year/i, 31536000],
];

/* "hace 3 días" → segundos aproximados (para ordenar las novedades). */
export function agoSeconds(text) {
  const t = String(text || '');
  const n = parseInt((t.match(/\d+/) || ['1'])[0], 10);
  for (const [re, mult] of UNITS) {
    if (re.test(t)) {
      return n * mult;
    }
  }
  return Number.MAX_SAFE_INTEGER;
}

/* Convierte enlaces y marcas de tiempo de una descripción en elementos que se pueden tocar. */
export function richText(text, onTime) {
  const frag = document.createDocumentFragment();
  const re = /(https?:\/\/[^\s<]+)|(\b(?:\d{1,2}:)?\d{1,2}:\d{2}\b)/g;
  let last = 0;
  let m;
  const str = String(text || '');
  while ((m = re.exec(str))) {
    frag.append(str.slice(last, m.index));
    if (m[1]) {
      const url = m[1];
      frag.append(el('a.link', { href: '#', text: url, 'data-url': url }));
    } else {
      const parts = m[2].split(':').map(Number);
      const secs = parts.reduce((acc, v) => acc * 60 + v, 0);
      frag.append(el('a.link.time', { href: '#', text: m[2],
        onclick: (e) => { e.preventDefault(); onTime && onTime(secs); } }));
    }
    last = m.index + m[0].length;
  }
  frag.append(str.slice(last));
  return frag;
}

export function toast(message, ms = 2600) {
  const box = document.getElementById('toast');
  box.textContent = message;
  box.hidden = false;
  clearTimeout(toast.timer);
  toast.timer = setTimeout(() => { box.hidden = true; }, ms);
}

export const videoUrl = (id, t) => `https://www.youtube.com/watch?v=${id}${t ? `&t=${Math.floor(t)}s` : ''}`;
export const channelUrl = (id) => `https://www.youtube.com/channel/${id}`;

/* Ejecuta tareas de a pocas a la vez. */
export async function pool(items, size, fn) {
  const out = new Array(items.length);
  let i = 0;
  const worker = async () => {
    while (i < items.length) {
      const idx = i++;
      try {
        out[idx] = await fn(items[idx], idx);
      } catch {
        out[idx] = null;
      }
    }
  };
  await Promise.all(Array.from({ length: Math.min(size, items.length) }, worker));
  return out;
}
