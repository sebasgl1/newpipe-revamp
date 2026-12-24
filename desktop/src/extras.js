// Servicios de la comunidad y avisos de versión: SponsorBlock, Return YouTube Dislike y
// las versiones publicadas en GitHub.

import { createHash } from 'node:crypto';

const get = (url) => fetch(url, { signal: AbortSignal.timeout(12000) });

/* Tramos para saltar. Solo se envía el comienzo de un código del video, no cuál es. */
export async function segments(id) {
  const prefix = createHash('sha256').update(String(id)).digest('hex').slice(0, 4);
  const cats = ['sponsor', 'selfpromo', 'interaction', 'intro', 'outro', 'music_offtopic'];
  const res = await get(`https://sponsor.ajay.app/api/skipSegments/${prefix}?categories=${
    encodeURIComponent(JSON.stringify(cats))}`);
  return res.ok ? parseSegments(await res.json(), id) : [];
}

export function parseSegments(list, id) {
  const mine = (list || []).find((v) => v.videoID === id);
  return ((mine && mine.segments) || [])
    .filter((s) => (s.actionType || 'skip') === 'skip' && s.segment[1] - s.segment[0] >= 1)
    .map((s) => ({ start: s.segment[0], end: s.segment[1], category: s.category }));
}

export async function dislikes(id) {
  const res = await get('https://returnyoutubedislikeapi.com/votes?videoId='
    + encodeURIComponent(id));
  const n = res.ok ? (await res.json()).dislikes : null;
  return Number.isFinite(n) ? n : null;
}

/* La versión de escritorio más nueva: { build, url }, o null si esta es la última. */
export async function newerVersion(version) {
  const res = await get('https://api.github.com/repos/sebasgl1/newpipe-revamp/releases?per_page=50');
  return res.ok ? newest(await res.json(), version) : null;
}

export function newest(releases, version) {
  const mine = Number(String(version).split('.')[2]) || 0;
  let best = null;
  for (const r of releases || []) {
    const m = /^desktop-(\d+)$/.exec(r.tag_name || '');
    if (m && Number(m[1]) > Math.max(mine, best ? best.build : 0)) {
      best = { build: Number(m[1]), url: r.html_url };
    }
  }
  return mine ? best : null; // 0 = compilada a mano: no avisa
}

const unxml = (t) => t.replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"')
  .replace(/&#39;/g, "'").replace(/&amp;/g, '&');

function ago(ms) {
  const s = Math.max(60, (Date.now() - ms) / 1000);
  for (const [size, one, many] of [[31536000, 'año', 'años'], [2592000, 'mes', 'meses'],
    [604800, 'semana', 'semanas'], [86400, 'día', 'días'], [3600, 'hora', 'horas'],
    [60, 'minuto', 'minutos']]) {
    if (s >= size) {
      const n = Math.floor(s / size);
      return `hace ${n} ${n === 1 ? one : many}`;
    }
  }
  return '';
}

/* Lee el canal RSS de YouTube: una sola descarga pequeña por canal, con la fecha exacta. */
export function parseRss(xml, id) {
  const name = unxml((/<title>([^<]*)<\/title>/.exec(xml) || [])[1] || '');
  return xml.split('<entry>').slice(1).map((e) => {
    const pick = (re) => unxml((re.exec(e) || [])[1] || '');
    const vid = pick(/<yt:videoId>([^<]+)</);
    const at = Date.parse(pick(/<published>([^<]+)</)) || 0;
    const views = Number(pick(/<media:statistics views="(\d+)"/));
    return {
      kind: 'video', id: vid, title: pick(/<title>([^<]*)</), channel: name, channelId: id,
      channelAvatar: '', thumb: `https://i.ytimg.com/vi/${vid}/hqdefault.jpg`, duration: '', at, published: ago(at),
      views: views ? `${views.toLocaleString('es-CO')} vistas` : '',
    };
  }).filter((v) => v.id);
}
