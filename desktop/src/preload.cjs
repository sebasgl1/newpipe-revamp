// Puente entre la interfaz y el proceso principal: solo expone estas funciones.
const { contextBridge, ipcRenderer } = require('electron');

const call = async (channel, ...args) => {
  const res = await ipcRenderer.invoke(channel, ...args);
  if (!res || !res.ok) {
    throw new Error((res && res.error) || 'Error desconocido');
  }
  return res.data;
};

contextBridge.exposeInMainWorld('np', {
  search: (query, filter) => call('search', query, filter),
  searchMore: (token) => call('search-more', token),
  suggestions: (query) => call('suggestions', query),
  home: () => call('home'),
  video: (id) => call('video', id),
  playback: (id, skip) => call('playback', id, skip),
  comments: (id, token) => call('comments', id, token),
  channel: (id) => call('channel', id),
  channelMore: (token) => call('channel-more', token),
  channelLatest: (id) => call('channel-latest', id),
  playlist: (id) => call('playlist', id),
  playlistMore: (token) => call('playlist-more', token),
  segments: (id) => call('segments', id),
  dislikes: (id) => call('dislikes', id),
  newerVersion: () => call('newer-version'),
  version: () => call('version'),
  download: (id, kind) => call('download', id, kind),
  showFile: (file) => call('show-file', file),
  theme: (light) => call('theme', light),
  onDownloadProgress: (fn) => ipcRenderer.on('download-progress', (_e, p) => fn(p)),
  resolve: (url) => call('resolve', url),
  copy: (text) => call('copy', text),
  openExternal: (url) => call('open-external', url),
  platform: process.platform,
  onOpenLink: (fn) => ipcRenderer.on('open-link', (_e, url) => fn(url)),
});
