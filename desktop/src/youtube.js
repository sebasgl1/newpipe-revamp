// Acceso a YouTube con youtubei.js (la API interna de YouTube, sin cuenta ni anuncios).
// Todo lo que sale de aquí son objetos simples (JSON) que la interfaz puede mostrar.

import vm from 'node:vm';
import path from 'node:path';
import { app } from 'electron';
import { parseRss } from './extras.js';
import { Innertube, Platform, UniversalCache, Constants } from 'youtubei.js';

// youtubei.js necesita ejecutar un trozo del reproductor de YouTube para descifrar los
// enlaces de video. Se ejecuta aislado (sin acceso a archivos ni a Node) y con tiempo límite.
Platform.shim.eval = (data) => {
  const sandbox = { URL, URLSearchParams, TextEncoder, TextDecoder, atob, btoa };
  sandbox.window = sandbox;
  sandbox.self = sandbox;
  return vm.runInNewContext(`(function(){${data.output}\n})()`, sandbox, { timeout: 5000 });
};

let clientPromise = null;
function client() {
  clientPromise ??= Innertube.create({
    lang: 'es',
    location: 'CO',
    retrieve_player: true,
    generate_session_locally: true,
    cache: new UniversalCache(true, path.join(app.getPath('userData'), 'yt-cache')),
  }).catch((e) => {
    clientPromise = null; // se reintenta la próxima vez
    throw e;
  });
  return clientPromise;
}

/* -------------------------------------------------------------------------------------------
 * Continuaciones ("cargar más"): la interfaz recibe un número y aquí se guarda el objeto.
 * ----------------------------------------------------------------------------------------- */
const pending = new Map();
let nextToken = 1;
function keep(feed) {
  if (!feed || !feed.has_continuation) {
    return null;
  }
  const token = nextToken++;
  pending.set(token, feed);
  if (pending.size > 200) {
    pending.delete(pending.keys().next().value);
  }
  return token;
}
function take(token) {
  const feed = pending.get(token);
  if (!feed) {
    throw new Error('Ya no hay más resultados');
  }
  pending.delete(token);
  return feed;
}

/* -------------------------------------------------------------------------------------------
 * Convertir lo que da YouTube (muchos formatos distintos) en tarjetas simples.
 * ----------------------------------------------------------------------------------------- */
const txt = (t) => {
  if (t == null) {
    return '';
  }
  if (typeof t === 'string') {
    return t;
  }
  return (t.text ?? t.toString?.() ?? '').toString().trim();
};

function bestThumb(list, minWidth = 320) {
  if (!Array.isArray(list) || list.length === 0) {
    return '';
  }
  const sorted = [...list].filter((t) => t && t.url).sort((a, b) => (a.width || 0)
    - (b.width || 0));
  const pick = sorted.find((t) => (t.width || 0) >= minWidth) || sorted[sorted.length - 1];
  let url = pick ? pick.url : '';
  if (url.startsWith('//')) {
    url = `https:${url}`;
  }
  return url;
}

const videoThumb = (id) => `https://i.ytimg.com/vi/${id}/hqdefault.jpg`;

function author(a) {
  if (!a) {
    return { name: '', id: '', avatar: '' };
  }
  return {
    name: a.name && a.name !== 'N/A' ? a.name : '',
    id: a.id && a.id !== 'N/A' ? a.id : '',
    avatar: bestThumb(a.thumbnails, 48),
    verified: Boolean(a.is_verified || a.is_verified_artist),
  };
}

function lengthText(node) {
  try {
    const d = node.duration;
    if (d && d.text) {
      return d.text;
    }
  } catch {
    // algunos nodos calculan la duración y fallan si no la tienen
  }
  return txt(node.length_text);
}

function overlayBadges(view) {
  const out = [];
  for (const o of (view && view.overlays) || []) {
    for (const b of o.badges || []) {
      if (b.text) {
        out.push(b.text);
      }
    }
    if (o.badge && o.badge.text) {
      out.push(o.badge.text);
    }
  }
  return out;
}

function lockupVideo(node) {
  const meta = node.metadata || {};
  const rows = (meta.metadata && meta.metadata.metadata_rows) || [];
  const parts = rows.map((r) => (r.metadata_parts || []).map((p) => txt(p.text))
    .filter(Boolean));
  const channelName = (parts[0] || [])[0] || '';
  const second = parts[1] || parts[0]?.slice(1) || [];
  const avatarView = meta.image && (meta.image.avatar || meta.image);
  const badges = overlayBadges(node.content_image);
  const duration = badges.find((b) => /^\d+(:\d\d)+$/.test(b)) || '';
  let channelId = '';
  try {
    channelId = meta.image?.renderer_context?.command_context?.on_tap?.payload?.browseId
      || '';
  } catch {
    channelId = '';
  }
  return {
    kind: 'video',
    id: node.content_id,
    title: txt(meta.title),
    channel: channelName,
    channelId,
    channelAvatar: bestThumb(avatarView && avatarView.image, 48),
    thumb: bestThumb(node.content_image && node.content_image.image) || videoThumb(node.content_id),
    duration,
    views: second[0] || '',
    published: second[1] || '',
    live: badges.some((b) => /en vivo|live/i.test(b)),
  };
}

function classicVideo(node) {
  const id = node.video_id || node.id;
  const a = author(node.author);
  const badges = (node.badges || []).map((b) => txt(b.label || b.text)).filter(Boolean);
  return {
    kind: 'video',
    id,
    title: txt(node.title),
    channel: a.name || txt(node.short_byline_text || node.byline_text),
    channelId: a.id,
    channelAvatar: a.avatar,
    verified: a.verified,
    thumb: bestThumb(node.thumbnails) || videoThumb(id),
    duration: lengthText(node),
    views: txt(node.short_view_count) || txt(node.view_count),
    published: txt(node.published),
    live: Boolean(node.is_live) || badges.some((b) => /en vivo|live/i.test(b)),
  };
}

function shortVideo(node) {
  const id = node.id || node.on_tap_endpoint?.payload?.videoId
    || (node.entity_id || '').replace(/^shorts-shelf-item-/, '');
  return {
    kind: 'video',
    short: true,
    id,
    title: txt(node.title) || txt(node.overlay_metadata?.primary_text) || node.accessibility_text
      || '',
    channel: '',
    channelId: '',
    thumb: bestThumb(node.thumbnails || node.thumbnail) || videoThumb(id),
    duration: 'Short',
    views: txt(node.views) || txt(node.overlay_metadata?.secondary_text),
    published: '',
  };
}

function channelCard(node) {
  const a = author(node.author);
  return {
    kind: 'channel',
    id: a.id || node.id,
    title: a.name || txt(node.title),
    thumb: a.avatar ? a.avatar.replace(/=s\d+/, '=s176') : '',
    subscribers: txt(node.subscriber_count) || txt(node.video_count),
    handle: txt(node.subscriber_count).startsWith('@') ? txt(node.subscriber_count) : '',
    description: txt(node.description_snippet),
  };
}

function playlistCard(node) {
  return {
    kind: 'playlist',
    id: node.id || node.content_id,
    title: txt(node.title) || txt(node.metadata?.title),
    thumb: bestThumb(node.thumbnails) || bestThumb(node.content_image?.primary_thumbnail?.image),
    count: txt(node.video_count) || txt(node.video_count_short),
    channel: author(node.author).name,
  };
}

/* Convierte un nodo en tarjeta, o null si no es algo que se muestre. */
function toCard(node) {
  if (!node || typeof node !== 'object') {
    return null;
  }
  switch (node.type) {
    case 'Video':
    case 'CompactVideo':
    case 'GridVideo':
    case 'PlaylistVideo':
    case 'PlaylistPanelVideo':
    case 'VideoCard':
      return (node.video_id || node.id) ? classicVideo(node) : null;
    case 'LockupView':
      if (node.content_type === 'VIDEO' && node.content_id) {
        return lockupVideo(node);
      }
      if ((node.content_type === 'PLAYLIST' || node.content_type === 'PODCAST')
        && node.content_id) {
        return playlistCard(node);
      }
      return null;
    case 'ReelItem':
    case 'ShortsLockupView':
      return shortVideo(node);
    case 'Channel':
    case 'GridChannel':
      return channelCard(node);
    case 'Playlist':
    case 'GridPlaylist':
      return playlistCard(node);
    default:
      return null;
  }
}

const SKIP_KEYS = new Set(['endpoint', 'menu', 'on_tap_endpoint', 'menu_on_tap',
  'inline_player_data', 'service_endpoint', 'service_endpoints', 'navigation_endpoint',
  'renderer_context', 'actions', 'session', 'accessibility', 'thumbnail_overlays',
  'rich_thumbnail', 'header', 'badges']);

/* Recorre la respuesta y junta todas las tarjetas, sin repetir videos. */
function collect(root, limit = 120) {
  const out = [];
  const seen = new Set();
  const visited = new Set();
  const walk = (value, depth) => {
    if (out.length >= limit || depth > 14 || !value || typeof value !== 'object'
      || visited.has(value)) {
      return;
    }
    visited.add(value);
    if (Array.isArray(value)) {
      for (const v of value) {
        walk(v, depth + 1);
      }
      return;
    }
    const card = value.type ? toCard(value) : null;
    if (card) {
      const key = `${card.kind}:${card.id}`;
      if (card.id && !seen.has(key)) {
        seen.add(key);
        out.push(card);
      }
      return;
    }
    for (const [k, v] of Object.entries(value)) {
      if (!SKIP_KEYS.has(k) && v && typeof v === 'object') {
        walk(v, depth + 1);
      }
    }
  };
  walk(root, 0);
  return out;
}

/* -------------------------------------------------------------------------------------------
 * Búsqueda
 * ----------------------------------------------------------------------------------------- */
const FILTERS = {
  all: {},
  videos: { type: 'video' },
  channels: { type: 'channel' },
  playlists: { type: 'playlist' },
};

export async function search(query, filter = 'all') {
  const yt = await client();
  const result = await yt.search(String(query), FILTERS[filter] || {});
  return {
    items: collect(result.results),
    more: keep(result),
    estimated: result.estimated_results || 0,
  };
}

export async function searchMore(token) {
  const next = await take(token).getContinuation();
  return { items: collect(next.results), more: keep(next) };
}

export async function suggestions(query) {
  const q = String(query || '').trim();
  if (!q) {
    return [];
  }
  const yt = await client();
  return (await yt.getSearchSuggestions(q)).slice(0, 10);
}

/* -------------------------------------------------------------------------------------------
 * Inicio: lo que YouTube muestre sin cuenta (puede venir vacío)
 * ----------------------------------------------------------------------------------------- */
export async function home() {
  const yt = await client();
  try {
    const feed = await yt.getHomeFeed();
    return { items: collect(feed.contents || feed) };
  } catch {
    return { items: [] };
  }
}

/* -------------------------------------------------------------------------------------------
 * Página de un video: datos, videos relacionados y subtítulos
 * ----------------------------------------------------------------------------------------- */
export async function video(id) {
  const yt = await client();
  const info = await yt.getInfo(String(id));
  const b = info.basic_info || {};
  const p = info.primary_info;
  const s = info.secondary_info;
  const owner = s && s.owner;
  const ownerAuthor = owner ? author(owner.author) : { name: b.author, id: b.channel_id };
  const captions = ((info.captions && info.captions.caption_tracks) || []).map((c) => ({
    url: c.base_url,
    label: txt(c.name),
    lang: c.language_code,
    auto: c.kind === 'asr',
  }));
  return {
    id: b.id || id,
    title: (p && txt(p.title)) || b.title || '',
    description: (s && txt(s.description)) || b.short_description || '',
    views: (p && p.view_count && (txt(p.view_count.view_count)
      || txt(p.view_count.short_view_count))) || (b.view_count != null
      ? `${b.view_count.toLocaleString('es-CO')} vistas` : ''),
    published: (p && (txt(p.relative_date) || txt(p.published))) || '',
    likes: b.like_count != null ? b.like_count : null,
    duration: b.duration || 0,
    live: Boolean(b.is_live),
    channel: {
      id: ownerAuthor.id || b.channel_id || '',
      name: ownerAuthor.name || b.author || '',
      avatar: ownerAuthor.avatar || '',
      verified: Boolean(ownerAuthor.verified),
      subscribers: owner ? txt(owner.subscriber_count) : '',
    },
    thumb: bestThumb(b.thumbnail, 1280) || `https://i.ytimg.com/vi/${id}/maxresdefault.jpg`,
    related: collect(info.watch_next_feed, 40).filter((c) => c.id !== id),
    captions,
    chapters: chaptersOf(info),
  };
}

function chaptersOf(info) {
  try {
    const markers = info.player_overlays?.decorated_player_bar?.player_bar?.markers_map || [];
    for (const m of markers) {
      const list = m.value?.chapters;
      if (Array.isArray(list) && list.length) {
        return list.map((c) => ({
          title: txt(c.title),
          start: Math.round((c.time_range_start_millis || 0) / 1000),
        }));
      }
    }
  } catch {
    // sin capítulos
  }
  return [];
}

/* -------------------------------------------------------------------------------------------
 * Reproducción. YouTube cambia a menudo qué aplicación puede pedir el video sin trabas;
 * se prueban varias en orden, como hacen NewPipe y yt-dlp.
 * ----------------------------------------------------------------------------------------- */
const PLAYBACK_CLIENTS = ['ANDROID_VR', 'TV', 'IOS', 'WEB_EMBEDDED', 'MWEB', 'WEB'];

const USER_AGENTS = new Map();
for (const c of Object.values(Constants.CLIENTS || {})) {
  if (c && c.NAME && c.USER_AGENT) {
    USER_AGENTS.set(c.NAME.toUpperCase(), c.USER_AGENT); // en los enlaces va "IOS", no "iOS"
  }
}

/* El navegador o la app que corresponde a un enlace de video (parámetro c=). */
export function userAgentFor(clientName) {
  return (clientName && USER_AGENTS.get(clientName.toUpperCase())) || null;
}

/* `skip`: formas que ya fallaron al reproducir, para probar con la siguiente. */
export async function playback(id, skip = []) {
  const yt = await client();
  const errors = [];
  for (const name of PLAYBACK_CLIENTS) {
    if (skip.includes(name)) {
      continue;
    }
    try {
      const info = await yt.getBasicInfo(String(id), { client: name });
      const status = info.playability_status || {};
      if (status.status && status.status !== 'OK') {
        errors.push(`${name}: ${status.reason || status.status}`);
        continue;
      }
      const sd = info.streaming_data;
      if (!sd) {
        errors.push(`${name}: sin datos de video`);
        continue;
      }
      const out = { client: name, dash: null, hls: sd.hls_manifest_url || null,
        progressive: null, live: Boolean(info.basic_info?.is_live) };
      if (!out.live && sd.adaptive_formats && sd.adaptive_formats.length) {
        try {
          out.dash = await info.toDash();
        } catch (e) {
          errors.push(`${name} (DASH): ${e.message}`);
        }
      }
      try {
        const f = info.chooseFormat({ type: 'video+audio', quality: 'best' });
        out.progressive = await f.decipher(yt.session.player);
      } catch {
        // no todos tienen video con audio en un solo archivo
      }
      if (out.dash || out.hls || out.progressive) {
        return out;
      }
      errors.push(`${name}: sin formatos reproducibles`);
    } catch (e) {
      errors.push(`${name}: ${e.message}`);
    }
  }
  throw new Error(`No se pudo reproducir este video.\n${errors.join('\n')}`);
}

/* -------------------------------------------------------------------------------------------
 * Comentarios
 * ----------------------------------------------------------------------------------------- */
function commentOf(thread) {
  const c = thread.comment || thread;
  const a = author(c.author);
  return {
    id: c.comment_id,
    author: a.name,
    authorId: a.id,
    avatar: a.avatar || c.author?.avatar_thumbnail_url || '',
    text: txt(c.content),
    published: c.published_time || '',
    likes: c.like_count || '',
    replies: c.reply_count || '',
    pinned: Boolean(c.is_pinned),
    owner: Boolean(c.author_is_channel_owner),
  };
}

export async function comments(id, token) {
  let page;
  if (token) {
    page = await take(token).getContinuation();
  } else {
    const yt = await client();
    page = await yt.getComments(String(id));
  }
  return {
    count: page.header ? txt(page.header.count || page.header.comments_count) : '',
    items: (page.contents || []).filter((t) => t && (t.comment || t.type === 'CommentView'))
      .map(commentOf),
    more: keep(page),
  };
}

/* -------------------------------------------------------------------------------------------
 * Canales
 * ----------------------------------------------------------------------------------------- */
function channelHeader(ch) {
  const m = ch.metadata || {};
  const h = ch.header || {};
  let banner = '';
  let subscribers = '';
  let handle = '';
  try {
    banner = bestThumb(h.banner?.image || h.banner || h.content?.banner?.image, 1060);
  } catch {
    banner = '';
  }
  try {
    const rows = h.content?.metadata?.metadata_rows || [];
    const parts = rows.flatMap((r) => (r.metadata_parts || []).map((p) => txt(p.text)));
    handle = parts.find((t) => t.startsWith('@')) || '';
    subscribers = parts.find((t) => /suscriptor|subscriber/i.test(t)) || '';
  } catch {
    // otro tipo de cabecera
  }
  if (!subscribers) {
    subscribers = txt(h.subscribers || h.subscriber_count);
  }
  return {
    id: m.external_id || '',
    name: m.title || '',
    avatar: bestThumb(m.avatar || m.thumbnail, 176),
    banner,
    handle,
    subscribers,
    description: m.description || '',
  };
}

export async function channel(id) {
  const yt = await client();
  const ch = await yt.getChannel(String(id));
  let videos = ch;
  try {
    if (ch.has_videos) {
      videos = await ch.getVideos();
    }
  } catch {
    videos = ch;
  }
  const header = channelHeader(ch);
  header.id = header.id || String(id);
  const items = collect(videos.current_tab || videos.videos || videos).map((v) => ({
    ...v,
    channel: v.channel || header.name,
    channelId: v.channelId || header.id,
  }));
  return { ...header, items, more: keep(videos) };
}

export async function channelMore(token) {
  const next = await take(token).getContinuation();
  return { items: collect(next.contents || next), more: keep(next) };
}

/* Los videos más nuevos de un canal (para el inicio con suscripciones). */
export async function channelLatest(id) {
  try {
    const res = await fetch('https://www.youtube.com/feeds/videos.xml?channel_id='
      + encodeURIComponent(id), { signal: AbortSignal.timeout(15000) });
    const items = res.ok ? parseRss(await res.text(), id) : [];
    if (items.length) {
      return items.slice(0, 12);
    }
  } catch {
    // sin RSS: se abre el canal
  }
  const data = await channel(id);
  return data.items.filter((v) => v.kind === 'video').slice(0, 12).map((v) => ({
    ...v,
    channel: data.name,
    channelId: data.id,
    channelAvatar: data.avatar,
  }));
}

/* -------------------------------------------------------------------------------------------
 * Enlaces de YouTube pegados en la búsqueda o abiertos desde fuera
 * ----------------------------------------------------------------------------------------- */
export async function resolve(url) {
  let u;
  try {
    u = new URL(String(url));
  } catch {
    return null;
  }
  const host = u.hostname.replace(/^(www|m|music)\./, '');
  if (host === 'youtu.be') {
    return { type: 'watch', id: u.pathname.slice(1).split('/')[0], t: u.searchParams.get('t') };
  }
  if (host !== 'youtube.com') {
    return null;
  }
  if (u.pathname === '/playlist' && u.searchParams.get('list')) {
    return { type: 'playlist', id: u.searchParams.get('list') };
  }
  if (u.searchParams.get('v')) {
    return { type: 'watch', id: u.searchParams.get('v'), t: u.searchParams.get('t') };
  }
  const shorts = u.pathname.match(/^\/(shorts|live|embed)\/([\w-]{11})/);
  if (shorts) {
    return { type: 'watch', id: shorts[2] };
  }
  const ch = u.pathname.match(/^\/channel\/(UC[\w-]+)/);
  if (ch) {
    return { type: 'channel', id: ch[1] };
  }
  if (/^\/(@[^/]+|c\/[^/]+|user\/[^/]+)/.test(u.pathname)) {
    const yt = await client();
    const ep = await yt.resolveURL(u.toString());
    const browseId = ep?.payload?.browseId;
    return browseId ? { type: 'channel', id: browseId } : null;
  }
  if (u.searchParams.get('search_query')) {
    return { type: 'search', q: u.searchParams.get('search_query') };
  }
  return null;
}


/* -------------------------------------------------------------------------------------------
 * Listas de reproducción
 * ----------------------------------------------------------------------------------------- */
export async function playlist(id) {
  const yt = await client();
  const p = await yt.getPlaylist(String(id));
  const i = p.info || {};
  return {
    id: String(id),
    title: txt(i.title),
    channel: author(i.author).name,
    channelId: author(i.author).id,
    count: txt(i.total_items),
    thumb: bestThumb(i.thumbnails, 480),
    items: collect(p.items),
    more: keep(p),
  };
}

export async function playlistMore(token) {
  const next = await take(token).getContinuation();
  return { items: collect(next.items || next), more: keep(next) };
}

/* -------------------------------------------------------------------------------------------
 * Descargas: un solo archivo de video con audio, o solo el audio
 * ----------------------------------------------------------------------------------------- */
export async function openDownload(id, kind) {
  const yt = await client();
  const errors = [];
  for (const name of PLAYBACK_CLIENTS) {
    try {
      const info = await yt.getBasicInfo(String(id), { client: name });
      const options = { type: kind === 'audio' ? 'audio' : 'video+audio', quality: 'best',
        format: 'mp4', client: name };
      const format = info.chooseFormat(options);
      return { title: info.basic_info?.title || String(id), size: format.content_length || 0,
        stream: await info.download(options) };
    } catch (e) {
      errors.push(`${name}: ${e.message}`);
    }
  }
  throw new Error(`No se pudo descargar.\n${errors.join('\n')}`);
}
