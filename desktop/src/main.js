// NewPipe Revamp para escritorio: proceso principal de Electron.
// Abre la ventana, sirve la interfaz por el protocolo app:// y responde a la interfaz
// (búsquedas, videos, canales) usando youtubei.js. No usa cuenta de Google ni anuncios.

import { app, BrowserWindow, ipcMain, protocol, net, session, shell, Menu, clipboard }
  from 'electron';
import path from 'node:path';
import fs from 'node:fs';
import { Readable, Writable } from 'node:stream';
import { fileURLToPath, pathToFileURL } from 'node:url';
import * as yt from './youtube.js';
import * as extras from './extras.js';

const dirname = path.dirname(fileURLToPath(import.meta.url));
const MOCK = process.env.NPR_MOCK === '1';
const RENDERER = path.join(dirname, 'renderer');
const VENDOR = {
  'shaka-player.ui.js': path.join(dirname, '..', 'node_modules', 'shaka-player', 'dist',
    'shaka-player.ui.js'),
  'controls.css': path.join(dirname, '..', 'node_modules', 'shaka-player', 'dist',
    'controls.css'),
};

protocol.registerSchemesAsPrivileged([{
  scheme: 'app',
  privileges: { standard: true, secure: true, supportFetchAPI: true, stream: true },
}]);

// una sola instancia: si se abre otra vez (o con un enlace), se usa la ventana que ya está
const primary = app.requestSingleInstanceLock();
if (!primary) {
  app.quit();
}

let win = null;

function linkFromArgs(argv) {
  return argv.find((a) => /^https?:\/\/(www\.|m\.|music\.)?(youtube\.com|youtu\.be)\//i
    .test(a)) || null;
}

/* Archivo local con soporte de rangos (para poder adelantar el video de prueba). */
async function serveRange(file, request) {
  const { size } = await fs.promises.stat(file);
  const m = /bytes=(\d*)-(\d*)/.exec(request.headers.get('range') || '');
  const start = m && m[1] ? Number(m[1]) : 0;
  const end = m && m[2] ? Math.min(Number(m[2]), size - 1) : size - 1;
  const stream = Readable.toWeb(fs.createReadStream(file, { start, end }));
  return new Response(stream, {
    status: m ? 206 : 200,
    headers: {
      'Content-Type': 'video/mp4',
      'Accept-Ranges': 'bytes',
      'Content-Length': String(end - start + 1),
      ...(m ? { 'Content-Range': `bytes ${start}-${end}/${size}` } : {}),
    },
  });
}

function serveApp() {
  protocol.handle('app', (request) => {
    const url = new URL(request.url);
    let file;
    if (url.pathname.startsWith('/vendor/')) {
      file = VENDOR[url.pathname.slice('/vendor/'.length)];
    } else if (MOCK && url.pathname === '/mock/sample.mp4' && process.env.NPR_MOCK_VIDEO) {
      return serveRange(process.env.NPR_MOCK_VIDEO, request); // solo en modo de ejemplo
    } else {
      const rel = path.normalize(decodeURIComponent(url.pathname)).replace(/^([/\\])+/, '');
      file = path.join(RENDERER, rel || 'index.html');
      if (!file.startsWith(RENDERER)) {
        file = null; // nada fuera de la carpeta de la interfaz
      }
    }
    if (!file) {
      return new Response('No encontrado', { status: 404 });
    }
    return net.fetch(pathToFileURL(file).toString());
  });
}

// Los servidores de video de YouTube esperan el navegador o la app que pidió el video
// (va en el parámetro c del enlace); además, la interfaz necesita permiso (CORS) para leerlos.
function fixVideoRequests() {
  const filter = { urls: ['*://*.googlevideo.com/*', '*://*.youtube.com/api/manifest/*'] };
  session.defaultSession.webRequest.onBeforeSendHeaders(filter, (details, callback) => {
    const headers = { ...details.requestHeaders };
    const ua = yt.userAgentFor(new URL(details.url).searchParams.get('c'));
    if (ua) {
      headers['User-Agent'] = ua;
    }
    headers.Origin = 'https://www.youtube.com';
    headers.Referer = 'https://www.youtube.com/';
    callback({ requestHeaders: headers });
  });
  session.defaultSession.webRequest.onHeadersReceived(filter, (details, callback) => {
    const headers = {};
    for (const [k, v] of Object.entries(details.responseHeaders || {})) {
      if (!k.toLowerCase().startsWith('access-control-')) {
        headers[k] = v;
      }
    }
    headers['Access-Control-Allow-Origin'] = ['*'];
    headers['Access-Control-Allow-Headers'] = ['*'];
    headers['Access-Control-Expose-Headers'] = ['*'];
    callback({ responseHeaders: headers });
  });
}

function createWindow() {
  win = new BrowserWindow({
    width: 1400,
    height: 880,
    minWidth: 760,
    minHeight: 500,
    backgroundColor: '#0f0f0f',
    title: 'NewPipe Revamp',
    icon: path.join(dirname, '..', 'build', 'icon.png'),
    // barra de pestañas propia, con los botones de Windows a la derecha (como Chrome)
    titleBarStyle: 'hidden',
    titleBarOverlay: { color: '#0f0f0f', symbolColor: '#f1f1f1', height: 40 },
    webPreferences: {
      preload: path.join(dirname, 'preload.cjs'),
      contextIsolation: true,
      sandbox: true,
      nodeIntegration: false,
      spellcheck: false,
    },
  });
  Menu.setApplicationMenu(null);
  win.loadURL('app://ui/index.html');

  // enlaces externos al navegador del sistema, nunca ventanas nuevas dentro de la app
  win.webContents.setWindowOpenHandler(({ url }) => {
    if (/^https?:/i.test(url)) {
      shell.openExternal(url);
    }
    return { action: 'deny' };
  });
  win.webContents.on('will-navigate', (event, url) => {
    if (!url.startsWith('app://')) {
      event.preventDefault();
    }
  });

  const link = linkFromArgs(process.argv);
  if (link) {
    win.webContents.once('did-finish-load', () => win.webContents.send('open-link', link));
  }
}

app.on('second-instance', (_event, argv) => {
  if (!win) {
    return;
  }
  if (win.isMinimized()) {
    win.restore();
  }
  win.focus();
  const link = linkFromArgs(argv);
  if (link) {
    win.webContents.send('open-link', link);
  }
});

function handle(channel, fn) {
  ipcMain.handle(channel, async (_event, ...args) => {
    try {
      return { ok: true, data: await fn(...args) };
    } catch (e) {
      console.error(`[${channel}]`, e);
      const detail = `${(e && e.message) || e} ${(e && e.cause && e.cause.code) || ''}`;
      if (/fetch failed|ENOTFOUND|ECONNRESET|ECONNREFUSED|ETIMEDOUT|EAI_AGAIN/i.test(detail)) {
        return { ok: false, error: 'No hay conexión con YouTube. Revisa tu internet.' };
      }
      return { ok: false, error: String((e && e.message) || e) };
    }
  });
}

function registerApi() {
  const api = MOCK ? mockApi() : yt;
  handle('search', (query, filter) => api.search(query, filter));
  handle('search-more', (token) => api.searchMore(token));
  handle('suggestions', (query) => api.suggestions(query));
  handle('home', () => api.home());
  handle('video', (id) => api.video(id));
  handle('playback', (id, skip) => api.playback(id, skip));
  handle('comments', (id, token) => api.comments(id, token));
  handle('channel', (id) => api.channel(id));
  handle('channel-more', (token) => api.channelMore(token));
  handle('channel-latest', (id) => api.channelLatest(id));
  handle('playlist', (id) => api.playlist(id));
  handle('playlist-more', (token) => api.playlistMore(token));
  const ex = MOCK ? api : extras;
  handle('segments', (id) => ex.segments(id));
  handle('dislikes', (id) => ex.dislikes(id));
  handle('newer-version', () => ex.newerVersion(app.getVersion()));
  handle('version', () => app.getVersion());
  handle('download', (id, kind) => download(api, id, kind));
  handle('show-file', (file) => {
    if (downloaded.has(file)) {
      shell.showItemInFolder(file); // solo archivos que esta app descargó
    }
  });
  handle('theme', (light) => {
    if (win && process.platform === 'win32') {
      win.setTitleBarOverlay({ color: light ? '#e9e9e9' : '#050505',
        symbolColor: light ? '#0f0f0f' : '#f1f1f1', height: 40 });
    }
  });
  handle('resolve', (url) => api.resolve(url));
  handle('copy', (text) => clipboard.writeText(String(text)));
  handle('open-external', (url) => {
    if (/^https?:/i.test(url)) {
      shell.openExternal(url);
    }
  });
}

/* Guarda un video (o su audio) en la carpeta Descargas y avisa cuánto va. */
const downloaded = new Set();
async function download(api, id, kind) {
  const { title, size, stream } = await api.openDownload(id, kind);
  // Windows no deja usar estos caracteres en los nombres, ni un punto al final
  // eslint-disable-next-line no-control-regex
  const base = title.replace(/[<>:"/\\|?*\x00-\x1f]+/g, ' ').replace(/\s+/g, ' ').trim()
    .slice(0, 120).replace(/[. ]+$/, '') || String(id);
  const ext = kind === 'audio' ? 'm4a' : 'mp4';
  const dir = app.getPath('downloads');
  let file = path.join(dir, `${base}.${ext}`);
  for (let n = 2; fs.existsSync(file); n++) {
    file = path.join(dir, `${base} (${n}).${ext}`);
  }
  const part = `${file}.part`;
  let done = 0;
  let last = 0;
  const count = new TransformStream({
    transform(chunk, ctl) {
      done += chunk.length;
      if (size && win && Date.now() - last > 500) {
        last = Date.now();
        win.setProgressBar(Math.min(1, done / size));
        win.webContents.send('download-progress', { id, percent: Math.round((100 * done)
          / size) });
      }
      ctl.enqueue(chunk);
    },
  });
  try {
    await stream.pipeThrough(count).pipeTo(Writable.toWeb(fs.createWriteStream(part)));
    await fs.promises.rename(part, file);
  } catch (e) {
    await fs.promises.rm(part, { force: true });
    throw e;
  } finally {
    if (win) {
      win.setProgressBar(-1);
    }
  }
  downloaded.add(file);
  return { file, name: path.basename(file) };
}

let mockModule = null;
function mockApi() {
  // el modo de prueba carga datos de ejemplo sin internet (para revisar la interfaz)
  return new Proxy({}, {
    get: (_t, name) => async (...args) => {
      mockModule ??= await import('./mock.js');
      return mockModule[name](...args);
    },
  });
}

app.whenReady().then(() => {
  if (!primary) {
    return;
  }
  serveApp();
  fixVideoRequests();
  registerApi();
  createWindow();
});

app.on('window-all-closed', () => app.quit());
