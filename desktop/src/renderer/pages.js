// Páginas de la app: inicio, búsqueda, video, canal y biblioteca.
// Cada página vive dentro de su pestaña y avisa a la pestaña su título, ícono y si suena.

import { el, icons, iconButton, store, formatTime, formatCount, agoSeconds, richText, toast,
  videoUrl, channelUrl, pool } from './util.js';
import { createPlayer } from './player.js';

const np = window.np;

/* -------------------------------------------------------------------------------------------
 * Piezas comunes
 * ----------------------------------------------------------------------------------------- */
const routeAttr = (route) => JSON.stringify(route);

function avatar(url, size = 36, cls = '') {
  return el(`img.avatar${cls ? `.${cls}` : ''}`, { src: url || '', width: size, height: size,
    alt: '', loading: 'lazy', referrerpolicy: 'no-referrer' });
}

const durationSeconds = (text) => String(text || '').split(':').map(Number)
  .reduce((acc, n) => (Number.isNaN(n) ? NaN : acc * 60 + n), 0);

/* Listas abiertas en esta sesión, para seguir con el siguiente video de la misma lista. */
const openLists = new Map();

export function videoCard(v, layout = 'grid', list = null) {
  const progress = store.progress(v.id);
  const total = durationSeconds(v.duration);
  const pct = progress && total > 0 ? Math.min(100, Math.round((progress / total) * 100)) : 0;
  const thumb = el('div.thumb', {},
    el('img', { src: v.thumb, alt: '', loading: 'lazy', referrerpolicy: 'no-referrer' }),
    v.live ? el('span.badge.live', { text: 'EN VIVO' })
      : (v.duration ? el('span.badge', { text: v.duration }) : null),
    pct ? el('div.progress', {}, el('div', { style: `width:${pct}%` })) : null);
  const meta = [v.views, v.published].filter(Boolean).join(' • ');
  const channelLine = v.channel
    ? el('div.channel-name', { 'data-route': v.channelId
      ? routeAttr({ type: 'channel', id: v.channelId }) : null }, v.channel,
    v.verified ? el('span.verified', { html: icons.verified }) : null)
    : null;
  return el(`a.card.video-card.${layout}`, { href: '#', 'data-route': routeAttr({ type: 'watch',
    id: v.id, list: list || undefined }), 'data-video': JSON.stringify({ id: v.id,
    title: v.title, channel: v.channel, channelId: v.channelId, thumb: v.thumb,
    duration: v.duration }), title: v.title },
  thumb,
  el('div.card-body', {},
    layout === 'grid' && v.channelAvatar ? avatar(v.channelAvatar, 36) : null,
    el('div.card-text', {},
      el('div.card-title', { text: v.title }),
      channelLine,
      meta ? el('div.card-meta', { text: meta }) : null)));
}

function channelCard(c) {
  return el('a.card.channel-card', { href: '#', 'data-route': routeAttr({ type: 'channel',
    id: c.id }), title: c.title },
  avatar(c.thumb, 120, 'big'),
  el('div.card-text', {},
    el('div.card-title', { text: c.title }),
    el('div.card-meta', { text: [c.handle, c.subscribers].filter(Boolean).join(' • ') }),
    c.description ? el('div.card-desc', { text: c.description }) : null));
}

function playlistCard(p) {
  return el('a.card.video-card.grid.playlist-card', { href: '#',
    'data-route': routeAttr({ type: 'playlist', id: p.id }), title: p.title },
  el('div.thumb', {}, el('img', { src: p.thumb, alt: '', loading: 'lazy',
    referrerpolicy: 'no-referrer' }), el('span.badge', { text: p.count || 'Lista' })),
  el('div.card-body', {}, el('div.card-text', {},
    el('div.card-title', { text: p.title }),
    el('div.card-meta', { text: `${p.channel || ''} · Lista de reproducción` }))));
}

export function cardFor(item, layout, list = null) {
  if (item.kind === 'channel') {
    return channelCard(item);
  }
  if (item.kind === 'playlist') {
    return playlistCard(item);
  }
  return videoCard(item, layout, list);
}

function spinner() {
  return el('div.spinner-box', {}, el('div.spinner'));
}

function errorBox(message, onRetry) {
  return el('div.error-box', {},
    el('span.error-icon', { html: icons.error }),
    el('div.error-text', { text: message }),
    onRetry ? el('button.btn', { text: 'Reintentar', onclick: onRetry }) : null);
}

/* Lista que carga más resultados al llegar al final. */
function infiniteList(container, initialMore, loadMore, layout, list = null) {
  let more = initialMore;
  let busy = false;
  const sentinel = el('div.sentinel');
  container.after(sentinel);
  const observer = new IntersectionObserver(async (entries) => {
    if (!entries.some((e) => e.isIntersecting) || busy || !more) {
      return;
    }
    busy = true;
    sentinel.replaceChildren(spinner());
    try {
      const res = await loadMore(more);
      more = res.more;
      for (const item of res.items) {
        container.append(cardFor(item, layout, list));
      }
    } catch (e) {
      more = null;
      toast(`No se pudieron cargar más: ${e.message}`);
    }
    sentinel.replaceChildren();
    busy = false;
  }, { rootMargin: '800px' });
  observer.observe(sentinel);
  return () => observer.disconnect();
}

function basePage(title) {
  return {
    title,
    icon: null,
    root: el('div.page'),
    cleanups: [],
    destroy() {
      for (const fn of this.cleanups) {
        try {
          fn();
        } catch {
          // nada
        }
      }
    },
    onShow() {},
    onHide() {},
    get playing() {
      return false;
    },
    state() {
      return {};
    },
  };
}

/* -------------------------------------------------------------------------------------------
 * Inicio
 * ----------------------------------------------------------------------------------------- */
const EXPLORE = [
  ['Música', 'música'], ['Videojuegos', 'videojuegos'], ['Noticias', 'noticias'],
  ['Deportes', 'deportes'], ['Tecnología', 'tecnología'], ['Podcasts', 'podcast'],
  ['Películas y tráilers', 'tráiler oficial'], ['Aprender', 'tutorial'],
];

export function homePage(ctx) {
  const page = basePage('Inicio');
  page.iconHtml = icons.home;
  const root = page.root;
  root.classList.add('home');

  const chips = el('div.chips', {}, EXPLORE.map(([label, q]) => el('a.chip', { href: '#',
    text: label, 'data-route': routeAttr({ type: 'search', q }) })));
  root.append(chips);

  // seguir viendo (historial con progreso)
  const resume = store.history().filter((h) => store.progress(h.id)).slice(0, 8);
  if (resume.length) {
    root.append(el('h2.section-title', { text: 'Seguir viendo' }),
      el('div.grid', {}, resume.map((v) => videoCard(v))));
  }

  const subs = store.subscriptions();
  const feedBox = el('div');
  root.append(feedBox);
  if (subs.length) {
    feedBox.append(el('h2.section-title', {}, 'Novedades de tus suscripciones',
      el('span.section-note', { text: ` · ${subs.length} canales` })));
    const grid = el('div.grid');
    feedBox.append(grid);
    const cache = store.feedCache();
    const fresh = Date.now() - cache.at < 30 * 60 * 1000 && cache.items.length;
    const show = (items) => {
      grid.replaceChildren(...items.slice(0, 60).map((v) => videoCard(v)));
    };
    if (cache.items.length) {
      show(cache.items);
    } else {
      grid.append(spinner());
    }
    if (!fresh) {
      pool(subs, 8, (s) => np.channelLatest(s.id)).then((lists) => {
        if (page.destroyed) {
          return;
        }
        const avatars = new Map(subs.map((s) => [s.id, s.avatar]));
        const when = (v) => v.at || Date.now() - agoSeconds(v.published) * 1000;
        const items = lists.filter(Boolean).flat()
          .map((v) => ({ ...v, channelAvatar: v.channelAvatar || avatars.get(v.channelId) }))
          .sort((a, b) => when(b) - when(a));
        if (items.length) {
          store.setFeedCache(items.slice(0, 120));
          show(items);
        } else if (!cache.items.length) {
          grid.replaceChildren(errorBox('No se pudieron cargar las novedades.'));
        }
      });
    }
  }

  // lo que YouTube recomiende sin cuenta (a veces no hay nada)
  const recBox = el('div');
  root.append(recBox);
  np.home().then((res) => {
    if (page.destroyed || !res.items.length) {
      return;
    }
    recBox.append(el('h2.section-title', { text: 'Recomendados' }),
      el('div.grid', {}, res.items.filter((i) => i.kind === 'video').slice(0, 48)
        .map((v) => videoCard(v))));
  }).catch(() => {});

  if (!subs.length && !resume.length) {
    root.append(el('div.welcome', {},
      el('h1', { text: 'Bienvenido a NewPipe Revamp' }),
      el('p', { text: 'Busca arriba o pega un enlace de YouTube. Cada video puede abrirse en su '
        + 'propia pestaña (clic con la rueda o Ctrl+clic), y solo suena la pestaña que estás '
        + 'viendo.' }),
      el('p', { text: 'Para ver las novedades de tus canales aquí, suscríbete a ellos o importa '
        + 'tus suscripciones de NewPipe desde la Biblioteca.' }),
      el('a.btn', { href: '#', text: 'Abrir Biblioteca', 'data-route': routeAttr({
        type: 'library' }) })));
  }
  page.destroy = function destroy() {
    this.destroyed = true;
  };
  return page;
}

/* -------------------------------------------------------------------------------------------
 * Búsqueda
 * ----------------------------------------------------------------------------------------- */
const SEARCH_FILTERS = [['all', 'Todo'], ['videos', 'Videos'], ['channels', 'Canales'],
  ['playlists', 'Listas']];

export function searchPage(ctx, route) {
  const page = basePage(`${route.q} - Búsqueda`);
  page.iconHtml = icons.search;
  const root = page.root;
  root.classList.add('search-page');
  const filter = route.filter || 'all';
  root.append(el('div.chips', {}, SEARCH_FILTERS.map(([key, label]) => el(
    `a.chip${key === filter ? '.active' : ''}`, { href: '#', text: label,
      'data-route': routeAttr({ type: 'search', q: route.q, filter: key }),
      'data-replace': '1' }))));
  const list = el('div.result-list');
  root.append(list);
  list.append(spinner());

  const load = () => {
    list.replaceChildren(spinner());
    np.search(route.q, filter).then((res) => {
      if (page.destroyed) {
        return;
      }
      list.replaceChildren();
      if (!res.items.length) {
        list.append(el('div.empty', { text: 'No hay resultados.' }));
        return;
      }
      for (const item of res.items) {
        list.append(cardFor(item, 'row'));
      }
      page.cleanups.push(infiniteList(list, res.more, (t) => np.searchMore(t), 'row'));
    }).catch((e) => list.replaceChildren(errorBox(`No se pudo buscar: ${e.message}`, load)));
  };
  load();
  const destroy = page.destroy;
  page.destroy = function d() {
    this.destroyed = true;
    destroy.call(this);
  };
  return page;
}

/* -------------------------------------------------------------------------------------------
 * Video
 * ----------------------------------------------------------------------------------------- */
const SEGMENT_NAMES = { sponsor: 'patrocinio', selfpromo: 'autopromoción', intro: 'intro',
  interaction: 'recordatorio de suscribirse', outro: 'cierre', music_offtopic: 'parte sin música' };

/* Botones de descarga que muestran cuánto va. */
const progressLabels = new Map();
np.onDownloadProgress(({ id, percent }) => {
  const label = progressLabels.get(id);
  if (label) {
    label.textContent = `Descargando ${percent} %`;
  }
});

export function watchPage(ctx, route) {
  const page = basePage('Cargando…');
  page.iconHtml = icons.play;
  const root = page.root;
  root.classList.add('watch');

  const playerHost = el('div.player-host', {}, el('div.player-placeholder', {}, spinner()));
  const info = el('div.watch-info', {}, el('div.skeleton.title-skeleton'));
  const comments = el('section.comments');
  const related = el('aside.related', {}, spinner());
  root.append(el('div.watch-main', {}, playerHost, info, comments), related);

  let handle = null;
  let data = null;
  let resumeOnShow = false;
  let saveTimer = null;
  let addedToHistory = false;
  let captionsAdded = false;
  let segments = [];
  const failed = []; // formas de pedir el video que no funcionaron
  let startAt = route.t != null ? Number(route.t) : store.progress(route.id);
  const autoplayWanted = route.autoplay !== false;

  page.state = () => ({ t: handle ? Math.floor(handle.video.currentTime || 0) : route.t });
  Object.defineProperty(page, 'playing', { get: () => Boolean(handle && handle.playing) });

  const saveProgress = () => {
    if (handle && data && !data.live) {
      store.setProgress(route.id, handle.video.currentTime, handle.video.duration);
    }
  };

  page.onHide = () => {
    // solo suena la pestaña activa: al salir se pausa y se recuerda para seguir al volver
    if (handle && handle.playing) {
      resumeOnShow = true;
      handle.pause();
    }
    saveProgress();
  };
  page.onShow = () => {
    if (page.media) {
      navigator.mediaSession.metadata = page.media; // teclas multimedia y panel de Windows
    }
    if (handle && resumeOnShow) {
      resumeOnShow = false;
      handle.play();
    }
  };

  const showError = (message) => {
    playerHost.replaceChildren(el('div.player-placeholder.error', {},
      errorBox(message, () => { playerHost.replaceChildren(el('div.player-placeholder', {},
        spinner())); failed.length = 0; loadPlayer(); }),
      el('button.btn.ghost', { text: 'Abrir en el navegador',
        onclick: () => np.openExternal(videoUrl(route.id)) })));
  };

  /* Si una forma de pedir el video falla (YouTube las va cerrando), prueba la siguiente. */
  async function openPlayer() {
    for (;;) {
      const source = await np.playback(route.id, [...failed]);
      if (page.destroyed) {
        return null;
      }
      try {
        return await createPlayer(playerHost, source, {
          start: startAt || 0,
          poster: `https://i.ytimg.com/vi/${route.id}/maxresdefault.jpg`,
          captions: data ? data.captions : [],
          maxHeight: ctx.settings.maxHeight,
          onFail: () => recover(source.client),
        });
      } catch (e) {
        if (failed.includes(source.client)) {
          throw e;
        }
        failed.push(source.client);
        playerHost.replaceChildren(el('div.player-placeholder', {}, spinner()));
      }
    }
  }

  function recover(clientName) {
    if (page.destroyed || failed.includes(clientName) || !handle) {
      return;
    }
    failed.push(clientName);
    startAt = handle.video.currentTime || startAt;
    const old = handle;
    handle = null;
    clearInterval(saveTimer);
    old.destroy();
    playerHost.replaceChildren(el('div.player-placeholder', {}, spinner()));
    loadPlayer();
  }

  function nextVideo() {
    const list = route.list && openLists.get(route.list);
    if (list) {
      const i = list.findIndex((v) => v.id === route.id);
      return i >= 0 && list[i + 1] ? { type: 'watch', id: list[i + 1].id, list: route.list }
        : null;
    }
    const next = data && data.related.find((r) => r.kind === 'video' && !r.live);
    return next ? { type: 'watch', id: next.id } : null;
  }

  function skipSegments(v) {
    if (v.paused || v.seeking) {
      return;
    }
    const s = segments.find((x) => !x.done && v.currentTime >= x.start
      && v.currentTime < x.end - 0.5);
    if (s) {
      s.done = true; // si te devuelves a propósito, no vuelve a saltar
      v.currentTime = Math.min(s.end, v.duration || s.end);
      toast(`Saltado: ${SEGMENT_NAMES[s.category] || s.category}`);
    }
  }

  async function loadPlayer() {
    try {
      const opened = await openPlayer();
      if (!opened) {
        return;
      }
      handle = opened;
      captionsAdded = Boolean(data);
      if (page.destroyed) {
        handle.destroy();
        return;
      }
      const v = handle.video;
      v.addEventListener('play', () => {
        // si por algo empieza a sonar en una pestaña que no se ve, se pausa
        if (!ctx.isActive()) {
          v.pause();
          resumeOnShow = true;
          return;
        }
        if (!addedToHistory && data) {
          addedToHistory = true;
          store.addHistory({ id: route.id, title: data.title, channel: data.channel.name,
            channelId: data.channel.id, thumb: `https://i.ytimg.com/vi/${route.id}/hqdefault.jpg`,
            duration: data.duration ? formatTime(data.duration) : '' });
        }
        ctx.changed();
      });
      v.addEventListener('pause', () => { saveProgress(); ctx.changed(); });
      v.addEventListener('timeupdate', () => skipSegments(v));
      v.addEventListener('ended', () => {
        ctx.changed();
        store.setProgress(route.id, 0, 0);
        const next = ctx.isActive() && ctx.settings.autoplayNext ? nextVideo() : null;
        if (next) {
          ctx.navigate(next);
        }
      });
      saveTimer = setInterval(saveProgress, 5000);
      if (autoplayWanted) {
        if (ctx.isActive()) {
          handle.play();
        } else {
          resumeOnShow = true; // empezará cuando abras la pestaña
        }
      }
    } catch (e) {
      if (!page.destroyed) {
        showError(e.message);
      }
    }
  }

  /* Botón de una lista propia (Me gusta, Ver más tarde). */
  function listPill(name, icon, text, extra) {
    const pill = el('button.pill', { title: text });
    const paint = () => {
      const on = store.inList(name, route.id);
      pill.classList.toggle('on', on);
      pill.setAttribute('aria-pressed', String(on));
      pill.innerHTML = icons[on && name === 'later' ? 'check' : icon];
      pill.append(el('span', { text: extra || text }));
    };
    pill.onclick = () => {
      const on = store.toggleInList(name, { id: route.id, title: data.title,
        channel: data.channel.name, channelId: data.channel.id,
        thumb: `https://i.ytimg.com/vi/${route.id}/hqdefault.jpg`,
        duration: data.duration ? formatTime(data.duration) : '' });
      toast(`${on ? 'Guardado en' : 'Quitado de'} ${text}`);
      paint();
    };
    paint();
    return pill;
  }

  function dislikePill() {
    const pill = el('span.pill', { hidden: true, title: 'No me gusta (estimado)',
      html: icons.dislike });
    if (ctx.settings.dislikes) {
      np.dislikes(route.id).then((n) => {
        if (n != null) {
          pill.append(el('span', { text: formatCount(n) }));
          pill.hidden = false;
        }
      }).catch(() => {});
    }
    return pill;
  }

  function downloadPill() {
    const label = el('span', { text: 'Descargar' });
    const pill = el('button.pill', { html: icons.download });
    pill.append(label);
    pill.onclick = () => {
      const r = pill.getBoundingClientRect();
      ctx.menu(r.left, r.bottom + 4, [
        ['Video (un solo archivo)', () => startDownload(pill, label, 'video')],
        ['Solo audio (.m4a)', () => startDownload(pill, label, 'audio')],
      ]);
    };
    return pill;
  }

  async function startDownload(pill, label, kind) {
    pill.disabled = true;
    label.textContent = 'Descargando…';
    progressLabels.set(route.id, label);
    try {
      const res = await np.download(route.id, kind);
      toast(`Guardado en Descargas: ${res.name}`, 5000);
      np.showFile(res.file);
    } catch (e) {
      toast(e.message.split('\n')[0], 5000);
    }
    progressLabels.delete(route.id);
    pill.disabled = false;
    label.textContent = 'Descargar';
  }

  function renderInfo(d) {
    page.title = d.title;
    if (navigator.mediaSession && window.MediaMetadata) {
      page.media = new MediaMetadata({ title: d.title, artist: d.channel.name,
        artwork: [{ src: `https://i.ytimg.com/vi/${route.id}/hqdefault.jpg` }] });
      if (ctx.isActive()) {
        navigator.mediaSession.metadata = page.media;
      }
    }
    page.icon = d.channel.avatar || null;
    ctx.changed();
    const subscribed = () => store.isSubscribed(d.channel.id);
    const subBtn = el('button.btn.subscribe', { onclick: () => {
      if (subscribed()) {
        store.unsubscribe(d.channel.id);
      } else {
        store.subscribe(d.channel);
        toast(`Suscrito a ${d.channel.name}`);
      }
      paintSub();
    } });
    const paintSub = () => {
      subBtn.textContent = subscribed() ? 'Suscrito' : 'Suscribirse';
      subBtn.classList.toggle('subscribed', subscribed());
    };
    paintSub();

    const desc = el('div.description.collapsed');
    const descText = el('div.desc-text');
    descText.append(richText(d.description, (s) => handle && handle.seek(s)));
    desc.append(el('div.desc-meta', { text: [d.views, d.published].filter(Boolean)
      .join('  ·  ') }), descText);
    if (d.chapters.length) {
      desc.append(el('div.chapters', {}, el('h3', { text: 'Capítulos' }),
        d.chapters.map((c) => el('a.chapter', { href: '#', onclick: (e) => {
          e.preventDefault();
          if (handle) {
            handle.seek(c.start);
            handle.play();
          }
        } }, el('span.chapter-time', { text: formatTime(c.start) }), c.title))));
    }
    const toggle = el('button.desc-toggle', { text: 'Mostrar más', onclick: (e) => {
      e.stopPropagation();
      const collapsed = desc.classList.toggle('collapsed');
      toggle.textContent = collapsed ? 'Mostrar más' : 'Mostrar menos';
    } });
    desc.addEventListener('click', (e) => {
      if (desc.classList.contains('collapsed') && !e.target.closest('a')) {
        desc.classList.remove('collapsed');
        toggle.textContent = 'Mostrar menos';
      }
    });
    desc.append(toggle);

    info.replaceChildren(
      el('h1.video-title', { text: d.title }),
      el('div.owner-row', {},
        el('a.owner', { href: '#', 'data-route': routeAttr({ type: 'channel',
          id: d.channel.id }) },
        avatar(d.channel.avatar, 40),
        el('div', {}, el('div.owner-name', {}, d.channel.name,
          d.channel.verified ? el('span.verified', { html: icons.verified }) : null),
        el('div.owner-subs', { text: d.channel.subscribers }))),
        subBtn,
        el('div.actions', {},
          listPill('liked', 'like', 'Me gusta', d.likes != null ? formatCount(d.likes) : null),
          dislikePill(),
          listPill('later', 'later', 'Ver más tarde'),
          downloadPill(),
          el('button.pill', { html: `${icons.share}<span>Copiar enlace</span>`, onclick: () => {
            np.copy(videoUrl(route.id, handle ? handle.video.currentTime : 0));
            toast('Enlace copiado (con el minuto actual)');
          } }),
          el('button.pill', { html: `${icons.external}<span>Abrir en YouTube</span>`,
            onclick: () => np.openExternal(videoUrl(route.id)) }))),
      desc);

    related.replaceChildren(
      el('div.related-head', {}, el('span', { text: 'A continuación' }),
        el('label.switch', { title: 'Al terminar, pasar al siguiente video' },
          el('input', { type: 'checkbox', checked: ctx.settings.autoplayNext || null,
            onchange: (e) => ctx.setSetting('autoplayNext', e.target.checked) }),
          el('span', { text: 'Reproducción automática' }))),
      ...d.related.map((r) => cardFor(r, 'compact')));
    setupComments();
  }

  function setupComments() {
    const list = el('div.comment-list');
    const head = el('h2.comments-head', { text: 'Comentarios' });
    comments.replaceChildren(head, list);
    let more = null;
    let busy = false;
    const sentinel = el('div.sentinel');
    comments.append(sentinel);
    const load = async (token) => {
      busy = true;
      sentinel.replaceChildren(spinner());
      try {
        const res = await np.comments(route.id, token);
        if (!token && res.count) {
          head.textContent = `${res.count} comentarios`;
        }
        for (const c of res.items) {
          list.append(el('div.comment', {},
            el('a', { href: '#', 'data-route': c.authorId ? routeAttr({ type: 'channel',
              id: c.authorId }) : null }, avatar(c.avatar, 36)),
            el('div.comment-body', {},
              el('div.comment-head', {},
                el('span.comment-author', { text: c.author }),
                c.owner ? el('span.owner-tag', { text: 'Creador' }) : null,
                el('span.comment-date', { text: c.published }),
                c.pinned ? el('span.pinned', { text: 'Fijado' }) : null),
              el('div.comment-text', {}, richText(c.text, (s) => handle && handle.seek(s))),
              el('div.comment-foot', {},
                c.likes ? el('span', {}, el('span', { html: icons.like }), String(c.likes))
                  : null,
                c.replies ? el('span.replies', { text: `${c.replies} respuestas` }) : null))));
        }
        more = res.more;
        if (!token && !res.items.length) {
          list.append(el('div.empty', { text: 'Los comentarios están desactivados o no hay.' }));
        }
      } catch (e) {
        more = null;
        if (!token) {
          list.append(el('div.empty', { text: `No se pudieron cargar los comentarios.` }));
        }
      }
      sentinel.replaceChildren();
      busy = false;
    };
    let started = false;
    const observer = new IntersectionObserver((entries) => {
      if (!entries.some((e) => e.isIntersecting) || busy) {
        return;
      }
      if (!started) {
        started = true;
        load(null);
      } else if (more) {
        load(more);
      }
    }, { rootMargin: '600px' });
    observer.observe(sentinel);
    page.cleanups.push(() => observer.disconnect());
  }

  const loadInfo = () => np.video(route.id).then((d) => {
    if (page.destroyed) {
      return;
    }
    data = d;
    renderInfo(d);
    // si el video ya estaba listo, se le agregan ahora los subtítulos
    if (handle && !captionsAdded && handle.addCaptions) {
      captionsAdded = true;
      handle.addCaptions(d.captions);
    }
  }).catch((e) => {
    if (!page.destroyed) {
      info.replaceChildren(errorBox(`No se pudieron cargar los datos del video: ${e.message}`,
        () => { info.replaceChildren(spinner()); loadInfo(); }));
      related.replaceChildren();
    }
  });

  if (ctx.settings.sponsorblock) {
    np.segments(route.id).then((list) => { segments = list; }).catch(() => {});
  }

  // datos y video a la vez; los subtítulos se agregan si los datos llegan primero
  loadInfo().finally(() => {});
  loadPlayer();

  const destroyBase = page.destroy;
  page.destroy = function d() {
    this.destroyed = true;
    clearInterval(saveTimer);
    saveProgress();
    destroyBase.call(this);
    if (handle) {
      handle.destroy();
    }
  };
  page.togglePlay = () => {
    if (!handle) {
      return;
    }
    if (handle.playing) {
      handle.pause();
    } else {
      handle.play();
    }
  };
  page.seekBy = (s) => handle && handle.seek(Math.max(0, handle.video.currentTime + s));
  page.toggleMute = () => {
    if (handle) {
      handle.video.muted = !handle.video.muted;
    }
  };
  page.toggleFullscreen = () => {
    if (!handle) {
      return;
    }
    if (document.fullscreenElement) {
      document.exitFullscreen();
    } else {
      playerHost.querySelector('.player-wrap')?.requestFullscreen();
    }
  };
  return page;
}

/* -------------------------------------------------------------------------------------------
 * Canal
 * ----------------------------------------------------------------------------------------- */
export function channelPage(ctx, route) {
  const page = basePage('Canal');
  const root = page.root;
  root.classList.add('channel-page');
  root.append(spinner());

  const load = () => {
    root.replaceChildren(spinner());
    np.channel(route.id).then((c) => {
      if (page.destroyed) {
        return;
      }
      page.title = c.name || 'Canal';
      page.icon = c.avatar || null;
      ctx.changed();
      const info = { id: c.id || route.id, name: c.name, avatar: c.avatar };
      const subBtn = el('button.btn.subscribe');
      const paint = () => {
        const on = store.isSubscribed(info.id);
        subBtn.textContent = on ? 'Suscrito' : 'Suscribirse';
        subBtn.classList.toggle('subscribed', on);
      };
      subBtn.onclick = () => {
        if (store.isSubscribed(info.id)) {
          store.unsubscribe(info.id);
        } else {
          store.subscribe(info);
          toast(`Suscrito a ${info.name}`);
        }
        paint();
      };
      paint();
      const grid = el('div.grid');
      root.replaceChildren(
        c.banner ? el('div.banner', { style: `background-image:url("${encodeURI(c.banner)}")` })
          : '',
        el('div.channel-header', {},
          avatar(c.avatar, 120, 'big'),
          el('div.channel-meta', {},
            el('h1', { text: c.name }),
            el('div.card-meta', { text: [c.handle, c.subscribers].filter(Boolean)
              .join(' • ') }),
            c.description ? el('div.channel-desc', { text: c.description }) : null,
            el('div.channel-actions', {}, subBtn,
              el('button.btn.ghost', { text: 'Abrir en YouTube',
                onclick: () => np.openExternal(channelUrl(info.id)) })))),
        el('h2.section-title', { text: 'Videos' }),
        grid);
      for (const item of c.items) {
        grid.append(cardFor(item, 'grid'));
      }
      if (!c.items.length) {
        grid.append(el('div.empty', { text: 'Este canal no tiene videos públicos.' }));
      }
      page.cleanups.push(infiniteList(grid, c.more, (t) => np.channelMore(t), 'grid'));
    }).catch((e) => root.replaceChildren(errorBox(`No se pudo abrir el canal: ${e.message}`,
      load)));
  };
  load();
  const destroy = page.destroy;
  page.destroy = function d() {
    this.destroyed = true;
    destroy.call(this);
  };
  return page;
}

/* -------------------------------------------------------------------------------------------
 * Lista de reproducción
 * ----------------------------------------------------------------------------------------- */
export function playlistPage(ctx, route) {
  const page = basePage('Lista');
  page.iconHtml = icons.library;
  const { root } = page;
  const load = () => {
    root.replaceChildren(spinner());
    np.playlist(route.id).then((p) => {
      if (page.destroyed) {
        return;
      }
      page.title = p.title || 'Lista';
      ctx.changed();
      const videos = p.items.filter((v) => v.kind === 'video');
      openLists.set(route.id, videos);
      const list = el('div.result-list', {}, videos.map((v) => videoCard(v, 'row', route.id)));
      root.replaceChildren(
        el('h1.page-title', { text: page.title }),
        el('div.card-meta', { text: [p.channel, p.count].filter(Boolean).join(' • ') }),
        el('div.channel-actions.list-actions', {}, videos.length ? el('a.btn', { href: '#',
          text: 'Reproducir todo', 'data-route': routeAttr({ type: 'watch', id: videos[0].id,
            list: route.id }) }) : null),
        list);
      if (!videos.length) {
        list.append(el('div.empty', { text: 'Esta lista está vacía o es privada.' }));
      }
      page.cleanups.push(infiniteList(list, p.more, async (t) => {
        const res = await np.playlistMore(t);
        videos.push(...res.items.filter((v) => v.kind === 'video'));
        return res;
      }, 'row', route.id));
    }).catch((e) => root.replaceChildren(errorBox(`No se pudo abrir la lista: ${e.message}`,
      load)));
  };
  load();
  const destroy = page.destroy;
  page.destroy = function d() {
    this.destroyed = true;
    destroy.call(this);
  };
  return page;
}

/* -------------------------------------------------------------------------------------------
 * Ajustes
 * ----------------------------------------------------------------------------------------- */
export function settingsPage(ctx) {
  const page = basePage('Ajustes');
  page.iconHtml = icons.gear;
  const toggle = (key, title, text) => el('label.setting', {},
    el('div', {}, el('div.setting-title', { text: title }), el('div.card-meta', { text })),
    el('input', { type: 'checkbox', checked: ctx.settings[key] || null,
      onchange: (e) => ctx.setSetting(key, e.target.checked) }));
  const choice = (key, title, text, options) => {
    const select = el('select', { onchange: (e) => ctx.setSetting(key, options[
      e.target.selectedIndex][0]) }, options.map(([, label]) => el('option', { text: label })));
    select.selectedIndex = Math.max(0, options.findIndex(([v]) => v === ctx.settings[key]));
    return el('label.setting', {}, el('div', {}, el('div.setting-title', { text: title }),
      el('div.card-meta', { text })), select);
  };
  const version = el('div.card-meta', { text: '…' });
  const update = el('div');
  page.root.classList.add('settings');
  page.root.append(
    el('h1.page-title', { text: 'Ajustes' }),
    choice('theme', 'Tema', 'Colores de la app', [['dark', 'Oscuro'], ['light', 'Claro'],
      ['system', 'Igual que Windows']]),
    choice('maxHeight', 'Calidad automática', 'Lo máximo que elige sola; en el video puedes '
      + 'elegir más', [[0, 'Sin límite'], [1080, '1080p'], [720, '720p'], [480, '480p']]),
    toggle('autoplayNext', 'Reproducción automática', 'Al terminar un video, sigue con otro'),
    toggle('sponsorblock', 'SponsorBlock', 'Salta patrocinios, intros y recordatorios (datos '
      + 'de la comunidad). No se envía qué video ves'),
    toggle('dislikes', 'Mostrar "no me gusta"', 'Número estimado. Envía el id del video a '
      + 'Return YouTube Dislike'),
    toggle('updates', 'Avisar de versiones nuevas', 'Revisa GitHub al abrir la app'),
    el('div.setting', {}, el('div', {}, el('div.setting-title', { text: 'Versión' }), version),
      update));
  np.version().then((v) => { version.textContent = v; });
  const check = async () => {
    try {
      const n = await np.newerVersion();
      update.replaceChildren(n ? el('button.btn', { text: `Descargar la #${n.build}`,
        onclick: () => np.openExternal(n.url) }) : el('span.card-meta', {
        text: 'Tienes la más reciente' }));
    } catch {
      toast('No se pudo revisar si hay una versión nueva');
    }
  };
  update.append(el('button.btn.ghost', { text: 'Buscar actualización', onclick: check }));
  return page;
}

/* -------------------------------------------------------------------------------------------
 * Biblioteca: suscripciones, historial, importar y exportar
 * ----------------------------------------------------------------------------------------- */
function parseSubscriptionsFile(text) {
  const json = JSON.parse(text);
  // NewPipe: { subscriptions: [{ service_id, url, name }] }; también listas simples
  const list = Array.isArray(json) ? json : (json.subscriptions || []);
  const out = [];
  for (const s of list) {
    const url = s.url || s.channelUrl || '';
    const m = String(url).match(/channel\/(UC[\w-]{20,})/) || [null, s.id];
    if (m[1] && (s.service_id == null || s.service_id === 0)) {
      out.push({ id: m[1], name: s.name || s.title || m[1], avatar: '' });
    }
  }
  return out;
}

export function libraryPage(ctx) {
  const page = basePage('Biblioteca');
  page.iconHtml = icons.library;
  const root = page.root;
  root.classList.add('library');

  const render = () => {
    const subs = store.subscriptions();
    const hist = store.history();
    const fileInput = el('input', { type: 'file', accept: '.json,application/json', hidden: true,
      onchange: async (e) => {
        const file = e.target.files[0];
        if (!file) {
          return;
        }
        try {
          const imported = parseSubscriptionsFile(await file.text());
          const merged = new Map(store.subscriptions().map((s) => [s.id, s]));
          for (const s of imported) {
            if (!merged.has(s.id)) {
              merged.set(s.id, s);
            }
          }
          store.setSubscriptions([...merged.values()].sort((a, b) => a.name.localeCompare(
            b.name, 'es')));
          store.setFeedCache([]);
          toast(`Importadas ${imported.length} suscripciones`);
          render();
        } catch (err) {
          toast(`No se pudo leer el archivo: ${err.message}`);
        }
      } });
    const exportSubs = () => {
      const data = { app_version: 'NewPipe Revamp Desktop', app_version_int: 1,
        subscriptions: store.subscriptions().map((s) => ({ service_id: 0,
          url: channelUrl(s.id), name: s.name })) };
      const blob = new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' });
      const a = el('a', { href: URL.createObjectURL(blob),
        download: 'newpipe-revamp-suscripciones.json' });
      a.click();
      setTimeout(() => URL.revokeObjectURL(a.href), 5000);
    };

    root.replaceChildren(
      el('h1.page-title', { text: 'Biblioteca' }),
      el('section', {},
        el('div.section-head', {},
          el('h2.section-title', { text: `Suscripciones (${subs.length})` }),
          el('div.section-actions', {},
            el('button.btn.ghost', { text: 'Importar de NewPipe (.json)',
              onclick: () => fileInput.click() }),
            subs.length ? el('button.btn.ghost', { text: 'Exportar', onclick: exportSubs })
              : null)),
        fileInput,
        subs.length ? el('div.subs-grid', {}, subs.map((s) => el('div.sub-item', {},
          el('a', { href: '#', 'data-route': routeAttr({ type: 'channel', id: s.id }) },
            avatar(s.avatar, 64, 'big'), el('div.sub-name', { text: s.name })),
          el('button.link-btn', { text: 'Quitar', onclick: () => {
            store.unsubscribe(s.id);
            store.setFeedCache([]);
            render();
          } }))))
          : el('p.empty', { text: 'Aún no tienes suscripciones. En NewPipe del celular: '
            + 'Suscripciones → ⋮ → Exportar a… → archivo, y luego impórtalo aquí.' })),
      ...[['later', 'Ver más tarde'], ['liked', 'Me gusta']].map(([name, title]) => {
        const videos = store.list(name);
        openLists.set(`own:${name}`, videos);
        return el('section', {},
          el('h2.section-title', { text: `${title} (${videos.length})` }),
          videos.length ? el('div.grid', {}, videos.map((v) => videoCard(v, 'grid',
            `own:${name}`))) : el('p.empty', { text: 'Todavía no hay videos aquí.' }));
      }),
      el('section', {},
        el('div.section-head', {},
          el('h2.section-title', { text: 'Historial' }),
          hist.length ? el('button.btn.ghost', { text: 'Borrar historial', onclick: () => {
            store.clearHistory();
            render();
          } }) : null),
        hist.length ? el('div.result-list', {}, hist.slice(0, 100).map((v) => videoCard(v,
          'row'))) : el('p.empty', { text: 'Todavía no has visto videos.' })),
      el('section.shortcuts', {},
        el('h2.section-title', { text: 'Atajos de teclado' }),
        el('div.shortcut-grid', {}, [
          ['Ctrl+T', 'Nueva pestaña'], ['Ctrl+W', 'Cerrar pestaña'],
          ['Ctrl+Shift+T', 'Reabrir pestaña cerrada'], ['Ctrl+Tab', 'Pestaña siguiente'],
          ['Ctrl+1…9', 'Ir a la pestaña'], ['Rueda / Ctrl+clic', 'Abrir en otra pestaña'],
          ['Alt+← / Alt+→', 'Atrás / adelante'], ['Ctrl+L o /', 'Buscar'],
          ['Espacio o K', 'Reproducir / pausar'], ['J / L', '−10 s / +10 s'],
          ['← / →', '−5 s / +5 s'], ['F', 'Pantalla completa'], ['M', 'Silenciar'],
        ].map(([k, v]) => el('div.shortcut', {}, el('kbd', { text: k }), el('span', {
          text: v }))))));
  };
  render();
  page.onShow = render; // pudo cambiar en otra pestaña
  return page;
}

export function pageFor(ctx, route) {
  switch (route.type) {
    case 'search':
      return searchPage(ctx, route);
    case 'watch':
      return watchPage(ctx, route);
    case 'channel':
      return channelPage(ctx, route);
    case 'playlist':
      return playlistPage(ctx, route);
    case 'settings':
      return settingsPage(ctx);
    case 'library':
      return libraryPage(ctx);
    default:
      return homePage(ctx);
  }
}
