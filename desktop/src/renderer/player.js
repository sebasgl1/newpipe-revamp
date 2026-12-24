// Reproductor de video (Shaka Player, el mismo tipo de reproductor DASH que usan las webs
// de video). Prueba primero DASH (mejor calidad), luego HLS y por último un archivo simple.

/* global shaka */

let polyfilled = false;

const UI_CONFIG = {
  controlPanelElements: ['play_pause', 'time_and_duration', 'spacer', 'mute', 'volume',
    'captions', 'overflow_menu', 'picture_in_picture', 'fullscreen'],
  overflowMenuButtons: ['quality', 'captions', 'language', 'playback_rate', 'loop',
    'statistics'],
  playbackRates: [0.25, 0.5, 0.75, 1, 1.25, 1.5, 1.75, 2],
  seekBarColors: { base: 'rgba(255,255,255,0.25)', buffered: 'rgba(255,255,255,0.45)',
    played: '#ff0033' },
  volumeBarColors: { base: 'rgba(255,255,255,0.3)', level: '#ffffff' },
  enableTooltips: true,
  doubleClickForFullscreen: true,
  singleClickForPlayAndPause: true,
  enableKeyboardPlaybackControls: false, // los atajos los maneja la app (solo la pestaña activa)
  fadeDelay: 1.5,
};

const PLAYER_CONFIG = {
  abr: { defaultBandwidthEstimate: 6e6 },
  preferredVideo: [{ codec: 'vp09' }, { codec: 'avc1' }],
  streaming: {
    bufferingGoal: 40,
    rebufferingGoal: 2,
    retryParameters: { maxAttempts: 4, baseDelay: 800, backoffFactor: 2, timeout: 30000 },
  },
};

function toDataUri(xml, mime) {
  const bytes = new TextEncoder().encode(xml);
  let bin = '';
  for (let i = 0; i < bytes.length; i += 0x8000) {
    bin += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
  }
  return `data:${mime};base64,${btoa(bin)}`;
}

/**
 * Crea un reproductor dentro de `host`.
 * @returns objeto con video, play(), pause(), seek(), destroy()
 */
export async function createPlayer(host, source, options = {}) {
  const wrap = document.createElement('div');
  wrap.className = 'player-wrap';
  const video = document.createElement('video');
  video.autoplay = false;
  video.playsInline = true;
  video.preload = 'auto';
  if (options.poster) {
    video.poster = options.poster;
  }
  wrap.append(video);
  host.replaceChildren(wrap);

  const handle = {
    video,
    player: null,
    ui: null,
    destroyed: false,
    async destroy() {
      this.destroyed = true;
      try {
        video.pause();
      } catch {
        // ya estaba detenido
      }
      try {
        if (this.ui) {
          await this.ui.destroy();
        } else if (this.player) {
          await this.player.destroy();
        }
      } catch {
        // nada que liberar
      }
      video.removeAttribute('src');
      video.load();
    },
    play: () => video.play().catch(() => {}),
    pause: () => video.pause(),
    seek: (t) => { video.currentTime = t; },
    get playing() {
      return !video.paused && !video.ended;
    },
  };

  const start = options.start || 0;
  const attempts = [];
  if (source.dash) {
    attempts.push(['DASH', toDataUri(source.dash, 'application/dash+xml'),
      'application/dash+xml']);
  }
  if (source.hls) {
    attempts.push(['HLS', source.hls, 'application/x-mpegurl']);
  }
  if (source.progressive) {
    attempts.push(['MP4', source.progressive, 'video/mp4']);
  }

  const shakaReady = typeof shaka !== 'undefined';
  if (shakaReady) {
    if (!polyfilled) {
      shaka.polyfill.installAll();
      polyfilled = true;
    }
    const player = new shaka.Player();
    await player.attach(video);
    player.configure(PLAYER_CONFIG);
    if (options.maxHeight) {
      // límite para la calidad automática; a mano se puede elegir más
      player.configure('abr.restrictions.maxHeight', options.maxHeight);
    }
    const ui = new shaka.ui.Overlay(player, wrap, video);
    ui.configure(UI_CONFIG);
    handle.player = player;
    handle.ui = ui;

    const errors = [];
    for (const [name, uri, mime] of attempts) {
      if (handle.destroyed) {
        return handle;
      }
      try {
        await player.load(uri, start || null, mime);
        handle.format = name;
        break;
      } catch (e) {
        errors.push(`${name}: ${e && (e.code || e.message)}`);
      }
    }
    if (!handle.format) {
      await handle.destroy();
      throw new Error(`El reproductor no pudo abrir el video (${errors.join(', ')})`);
    }
    // un corte a mitad del video (YouTube deja de entregar el archivo)
    player.addEventListener('error', (e) => {
      if (e.detail && e.detail.severity === shaka.util.Error.Severity.CRITICAL
        && options.onFail && !handle.destroyed) {
        options.onFail(e.detail);
      }
    });
    handle.addCaptions = async (list) => {
      for (const c of list || []) {
        try {
          const url = new URL(c.url);
          url.searchParams.set('fmt', 'vtt');
          await player.addTextTrackAsync(url.toString(), c.lang, 'subtitles', 'text/vtt', '',
            c.label);
        } catch {
          // subtítulo no disponible
        }
      }
    };
    handle.addCaptions(options.captions);
  } else {
    // sin Shaka: el reproductor del navegador con el archivo simple
    if (!source.progressive) {
      throw new Error('No hay un formato que se pueda reproducir sin el reproductor');
    }
    video.controls = true;
    video.src = source.progressive;
    if (start) {
      video.currentTime = start;
    }
    handle.format = 'MP4';
  }
  return handle;
}
