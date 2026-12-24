// Datos de ejemplo para revisar la interfaz sin internet (npm run mock).
// No se usa en la app normal.

const COLORS = ['#c0392b', '#2980b9', '#27ae60', '#8e44ad', '#d35400', '#16a085', '#2c3e50'];

function svgThumb(label, i, w = 480, h = 270) {
  const color = COLORS[i % COLORS.length];
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="${w}" height="${h}">`
    + `<rect width="100%" height="100%" fill="${color}"/>`
    + `<text x="50%" y="50%" fill="#fff" font-size="${Math.round(h / 6)}" font-family="Arial"`
    + ` text-anchor="middle" dominant-baseline="middle">${label}</text></svg>`;
  return `data:image/svg+xml;base64,${Buffer.from(svg).toString('base64')}`;
}

function videos(prefix, n, offset = 0) {
  return Array.from({ length: n }, (_, k) => {
    const i = k + offset;
    return {
      kind: 'video',
      id: `${prefix.slice(0, 4)}${String(i).padStart(7, '0')}`,
      title: `${prefix} video de ejemplo número ${i + 1} con un título bastante largo para ver `
        + 'cómo se corta en dos líneas',
      channel: `Canal ${(i % 5) + 1}`,
      channelId: `UCmock${(i % 5) + 1}`,
      channelAvatar: svgThumb(String((i % 5) + 1), i % 5, 88, 88),
      thumb: svgThumb(`${prefix} ${i + 1}`, i),
      duration: `${(i % 12) + 1}:${String((i * 7) % 60).padStart(2, '0')}`,
      views: `${(i + 1) * 13} k vistas`,
      published: `hace ${(i % 6) + 1} días`,
    };
  });
}

const wait = (ms) => new Promise((r) => setTimeout(r, ms));

export async function search(query) {
  await wait(300);
  return { items: [
    { kind: 'channel', id: 'UCmock1', title: `Canal de ${query}`, thumb: svgThumb('C', 2, 176, 176),
      subscribers: '1,2 M de suscriptores', handle: '@ejemplo', description: 'Un canal.' },
    { kind: 'playlist', id: 'PLmock', title: 'Lista de ejemplo', thumb: svgThumb('L', 3),
      count: '12', channel: 'Canal 1' },
    ...videos('busq', 12),
  ], more: 1 };
}

export async function searchMore(token) {
  await wait(300);
  return { items: videos('mas', 8, token * 8), more: token < 3 ? token + 1 : null };
}

export async function suggestions(query) {
  return [`${query} en vivo`, `${query} 2026`, `${query} tutorial`, `${query} música`];
}

export async function home() {
  await wait(200);
  return { items: videos('inicio', 12) };
}

export async function video(id) {
  await wait(250);
  return {
    id,
    title: `Video ${id}: prueba de la página de reproducción`,
    description: 'Descripción de ejemplo con un enlace https://example.com y marcas de tiempo.\n'
      + '0:00 Inicio\n0:05 Segunda parte\n0:12 Final\n\nMás texto para ver el recorte.',
    views: '123.456 vistas',
    published: 'hace 3 días',
    likes: 4567,
    duration: 20,
    live: false,
    channel: { id: 'UCmock1', name: 'Canal 1', avatar: svgThumb('1', 0, 88, 88),
      verified: true, subscribers: '1,2 M de suscriptores' },
    thumb: svgThumb(id, 3, 1280, 720),
    related: videos('rel', 10),
    captions: [],
    chapters: [{ title: 'Inicio', start: 0 }, { title: 'Segunda parte', start: 5 },
      { title: 'Final', start: 12 }],
  };
}

export async function playback(id, skip = []) {
  await wait(300);
  if (id.startsWith('rel') && !skip.length) {
    // un primer intento que falla, para probar el cambio de método
    return { client: 'ROTO', dash: null, hls: null, progressive: 'app://ui/mock/nada.mp4',
      live: false };
  }
  return { client: 'MOCK', dash: null, hls: null, progressive: 'app://ui/mock/sample.mp4',
    live: false };
}

export async function comments(id, token) {
  await wait(300);
  const start = token ? token * 10 : 0;
  return {
    count: '1,2 k',
    items: Array.from({ length: 10 }, (_, k) => ({
      id: `c${start + k}`, author: `@persona${start + k}`, authorId: 'UCmock2',
      avatar: svgThumb('P', k, 72, 72), text: `Comentario de ejemplo ${start + k + 1}. 0:07`,
      published: 'hace 1 día', likes: String(10 * k), replies: k % 3 ? '' : '4',
      pinned: start + k === 0, owner: false,
    })),
    more: start < 20 ? (token || 0) + 1 : null,
  };
}

export async function channel(id) {
  await wait(300);
  return { id, name: `Canal ${id.slice(-1)}`, avatar: svgThumb('C', 1, 176, 176),
    banner: svgThumb('Banner', 4, 2120, 350), handle: '@canal', subscribers: '1,2 M',
    description: 'Descripción del canal de ejemplo.', items: videos('canal', 12), more: 1 };
}

export async function channelMore(token) {
  return searchMore(token);
}

export async function channelLatest(id) {
  return (await channel(id)).items.slice(0, 6);
}

export async function resolve(url) {
  const m = String(url).match(/v=([\w-]{11})/);
  return m ? { type: 'watch', id: m[1] } : null;
}

export async function playlist(id) {
  return { id, title: 'Lista de ejemplo', channel: 'Canal 1', channelId: 'UCmock1',
    count: '12 videos', thumb: svgThumb('Lista', 3), items: videos('lista', 12), more: null };
}

export async function playlistMore() {
  return { items: [], more: null };
}

export async function segments() {
  return [{ start: 4, end: 9, category: 'sponsor' }];
}

export async function dislikes() {
  return 321;
}

export async function newerVersion() {
  return { build: 99, url: 'https://github.com/sebasgl1/newpipe-revamp/releases' };
}

export async function openDownload(id, kind) {
  const data = new Uint8Array(200000);
  return { title: `Prueba: ${id}? <${kind}>`, size: data.length,
    stream: new Blob([data]).stream() };
}
