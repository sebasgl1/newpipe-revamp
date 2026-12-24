// Pestañas, como en un navegador. Cada pestaña tiene su propio historial (atrás/adelante)
// y su página. Solo la pestaña activa puede reproducir: al cambiar se pausa la anterior y,
// al volver, sigue donde iba.

import { el, icons } from './util.js';
import { pageFor } from './pages.js';

let nextId = 1;

export class Tab {
  constructor(manager, route) {
    this.manager = manager;
    this.id = nextId++;
    this.history = [];
    this.index = -1;
    this.page = null;
    this.layer = el('div.tab-layer', { 'data-tab': this.id });
    this.scroll = new Map(); // posición de desplazamiento por entrada del historial
    this.button = this.buildButton();
    if (route) {
      this.navigate(route);
    }
  }

  get route() {
    return this.history[this.index] || { type: 'home' };
  }

  get active() {
    return this.manager.active === this;
  }

  buildButton() {
    const icon = el('span.tab-icon');
    const title = el('span.tab-title');
    const sound = el('span.tab-sound', { html: icons.speaker, title: 'Reproduciendo' });
    const close = el('button.tab-close', { html: icons.close, title: 'Cerrar (Ctrl+W)',
      onclick: (e) => {
        e.stopPropagation();
        this.manager.close(this);
      } });
    const button = el('div.tab', { role: 'tab', tabindex: '0', draggable: 'true',
      'data-tab': this.id, onkeydown: (e) => {
        if (e.target === button && (e.key === 'Enter' || e.key === ' ')) {
          e.preventDefault();
          e.stopPropagation();
          this.manager.activate(this);
        }
      } },
      icon, title, sound, close);
    button.addEventListener('mousedown', (e) => {
      if (e.button === 0 && !e.target.closest('.tab-close')) {
        this.manager.activate(this);
      }
    });
    button.addEventListener('auxclick', (e) => {
      if (e.button === 1) {
        e.preventDefault();
        this.manager.close(this);
      }
    });
    button.addEventListener('contextmenu', (e) => {
      e.preventDefault();
      this.manager.onTabMenu(this, e);
    });
    button.addEventListener('dragstart', (e) => {
      e.dataTransfer.setData('text/x-npr-tab', String(this.id));
      e.dataTransfer.effectAllowed = 'move';
      button.classList.add('dragging');
    });
    button.addEventListener('dragend', () => button.classList.remove('dragging'));
    button.addEventListener('dragover', (e) => {
      if (e.dataTransfer.types.includes('text/x-npr-tab')) {
        e.preventDefault();
      }
    });
    button.addEventListener('drop', (e) => {
      const id = Number(e.dataTransfer.getData('text/x-npr-tab'));
      if (id && id !== this.id) {
        e.preventDefault();
        const rect = button.getBoundingClientRect();
        this.manager.move(id, this, e.clientX > rect.left + rect.width / 2);
      }
    });
    this.parts = { icon, title, sound };
    return button;
  }

  /* Contexto que recibe la página para hablar con su pestaña. */
  context() {
    return {
      isActive: () => this.active,
      changed: () => this.paint(),
      navigate: (route, opts) => this.manager.open(route, { ...opts, from: this }),
      settings: this.manager.settings,
      setSetting: (k, v) => this.manager.setSetting(k, v),
      menu: (x, y, items) => this.manager.showMenu(x, y, items),
    };
  }

  render() {
    if (this.page) {
      this.page.destroy();
    }
    const key = this.index;
    this.page = pageFor(this.context(), this.route);
    this.layer.replaceChildren(this.page.root);
    this.layer.scrollTop = this.scroll.get(key) || 0;
    this.paint();
    this.manager.changed(this);
  }

  rememberState() {
    if (this.page && this.history[this.index]) {
      this.scroll.set(this.index, this.layer.scrollTop);
      const state = this.page.state();
      if (state && this.route.type === 'watch' && state.t != null) {
        this.history[this.index] = { ...this.route, t: state.t, autoplay: undefined };
      }
    }
  }

  navigate(route, { replace = false } = {}) {
    this.rememberState();
    if (replace && this.index >= 0) {
      this.history[this.index] = route;
    } else {
      this.history = this.history.slice(0, this.index + 1);
      this.history.push(route);
      this.index = this.history.length - 1;
    }
    this.scroll.delete(this.index);
    this.render();
  }

  go(delta) {
    const target = this.index + delta;
    if (target < 0 || target >= this.history.length) {
      return;
    }
    this.rememberState();
    this.index = target;
    // al volver a un video no se reproduce solo: queda donde iba
    if (this.route.type === 'watch') {
      this.history[this.index] = { ...this.route, autoplay: false };
    }
    this.render();
  }

  reload() {
    this.rememberState();
    this.render();
  }

  get canBack() {
    return this.index > 0;
  }

  get canForward() {
    return this.index < this.history.length - 1;
  }

  paint() {
    const page = this.page;
    const title = (page && page.title) || this.savedTitle || 'Nueva pestaña';
    this.parts.title.textContent = title;
    this.button.title = title;
    const iconUrl = page ? page.icon : this.savedIcon;
    if (iconUrl) {
      this.parts.icon.replaceChildren(el('img', { src: iconUrl, alt: '',
        referrerpolicy: 'no-referrer' }));
    } else {
      this.parts.icon.innerHTML = (page && page.iconHtml) || icons.home;
    }
    this.button.classList.toggle('playing', Boolean(page && page.playing));
    this.button.classList.toggle('active', this.active);
    this.button.setAttribute('aria-selected', String(this.active));
    if (this.active) {
      document.title = `${title} - NewPipe Revamp`;
      this.manager.onActiveChanged(this);
    }
  }

  destroy() {
    if (this.page) {
      this.page.destroy();
      this.page = null;
    }
    this.layer.remove();
    this.button.remove();
  }

  serialize() {
    if (this.page) {
      this.rememberState();
    }
    return { history: this.history.map((r) => ({ ...r, autoplay: undefined })),
      index: this.index,
      title: (this.page && this.page.title) || this.savedTitle || '',
      icon: (this.page && this.page.icon) || this.savedIcon || '' };
  }
}

export class TabManager {
  constructor({ strip, pages, settings, onActiveChanged, onTabMenu, onChange, showMenu }) {
    this.strip = strip;
    this.pages = pages;
    this.tabs = [];
    this.active = null;
    this.closed = []; // para reabrir con Ctrl+Shift+T
    this.settings = settings.values;
    this.saveSettings = settings.save;
    this.onActiveChanged = onActiveChanged;
    this.onTabMenu = onTabMenu;
    this.onChange = onChange;
    this.showMenu = showMenu;
  }

  setSetting(key, value) {
    this.settings[key] = value;
    this.saveSettings(this.settings);
  }

  /** Abre una ruta: en la pestaña actual, en una nueva o en una nueva en segundo plano. */
  open(route, { newTab = false, background = false, replace = false, from = null } = {}) {
    if (newTab || background || !this.active) {
      const index = from ? this.tabs.indexOf(from) + 1 : this.tabs.length;
      // un video abierto en segundo plano no suena hasta que abras su pestaña
      const tab = this.add(route, { index, activate: !background });
      return tab;
    }
    const tab = from || this.active;
    tab.navigate(route, { replace });
    return tab;
  }

  add(route, { index = this.tabs.length, activate = true } = {}) {
    const tab = new Tab(this, null);
    this.tabs.splice(index, 0, tab);
    this.pages.append(tab.layer);
    this.layoutStrip();
    if (activate) {
      this.activate(tab);
    }
    tab.navigate(route || { type: 'home' });
    return tab;
  }

  activate(tab) {
    if (!tab || this.active === tab) {
      return;
    }
    if (document.fullscreenElement) {
      document.exitFullscreen().catch(() => {}); // el video en pantalla completa se queda atrás
    }
    const prev = this.active;
    if (prev) {
      prev.layer.classList.remove('visible');
      if (prev.page) {
        prev.page.onHide();
      }
      prev.paint();
    }
    this.active = tab;
    tab.layer.classList.add('visible');
    if (tab.pendingRender) {
      // pestaña restaurada: se carga la primera vez que la abres
      tab.pendingRender = false;
      tab.render();
    } else if (tab.page) {
      tab.page.onShow();
    }
    tab.paint();
    tab.button.scrollIntoView({ block: 'nearest', inline: 'nearest' });
    this.changed(tab);
  }

  close(tab) {
    const i = this.tabs.indexOf(tab);
    if (i < 0) {
      return;
    }
    this.closed.push(tab.serialize());
    if (this.closed.length > 20) {
      this.closed.shift();
    }
    if (this.active === tab) {
      const next = this.tabs[i + 1] || this.tabs[i - 1];
      if (next) {
        this.activate(next);
      } else {
        this.active = null;
      }
    }
    this.tabs.splice(i, 1);
    tab.destroy();
    if (!this.tabs.length) {
      this.add({ type: 'home' });
    }
    this.layoutStrip();
    this.changed(this.active);
  }

  closeOthers(keep) {
    for (const t of [...this.tabs]) {
      if (t !== keep) {
        this.close(t);
      }
    }
  }

  closeRight(of) {
    const i = this.tabs.indexOf(of);
    for (const t of this.tabs.slice(i + 1)) {
      this.close(t);
    }
  }

  reopenClosed() {
    const data = this.closed.pop();
    if (!data) {
      return;
    }
    const tab = this.restoreTab(data, { activate: true });
    return tab;
  }

  duplicate(tab) {
    const data = tab.serialize();
    return this.restoreTab(data, { activate: true, index: this.tabs.indexOf(tab) + 1 });
  }

  restoreTab(data, { activate = false, index = this.tabs.length, lazy = false } = {}) {
    const tab = new Tab(this, null);
    tab.savedTitle = data.title || '';
    tab.savedIcon = data.icon || '';
    tab.history = (data.history || []).map((r) => (r.type === 'watch'
      ? { ...r, autoplay: false } : r));
    tab.index = Math.min(Math.max(0, data.index || 0), tab.history.length - 1);
    if (!tab.history.length) {
      tab.history = [{ type: 'home' }];
      tab.index = 0;
    }
    this.tabs.splice(index, 0, tab);
    this.pages.append(tab.layer);
    tab.pendingRender = true;
    this.layoutStrip();
    if (activate) {
      this.activate(tab); // la carga
    } else if (!lazy) {
      tab.pendingRender = false;
      tab.render();
    }
    return tab;
  }

  move(id, target, after) {
    const tab = this.tabs.find((t) => t.id === id);
    if (!tab || tab === target) {
      return;
    }
    this.tabs.splice(this.tabs.indexOf(tab), 1);
    const i = this.tabs.indexOf(target) + (after ? 1 : 0);
    this.tabs.splice(i, 0, tab);
    this.layoutStrip();
    this.changed(this.active);
  }

  cycle(delta) {
    if (this.tabs.length < 2) {
      return;
    }
    const i = this.tabs.indexOf(this.active);
    this.activate(this.tabs[(i + delta + this.tabs.length) % this.tabs.length]);
  }

  layoutStrip() {
    this.strip.replaceChildren(...this.tabs.map((t) => t.button));
    for (const t of this.tabs) {
      t.paint();
    }
  }

  changed(tab) {
    if (this.onChange) {
      this.onChange(tab);
    }
  }

  serialize() {
    return { tabs: this.tabs.map((t) => t.serialize()),
      active: Math.max(0, this.tabs.indexOf(this.active)) };
  }
}
