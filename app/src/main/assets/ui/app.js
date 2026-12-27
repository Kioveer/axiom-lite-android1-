(function () {
  'use strict';

  const THEMES = [
    { id: 'obsidian-blue', name: 'Obsidian Blue', base: '#06080E', surface: '#09090E', elevated: '#111119', card: '#161622', accent: '#2D5DA8', accent2: '#5B5CE6' },
    { id: 'dark-indigo', name: 'Dark Indigo', base: '#07060F', surface: '#0B0A16', elevated: '#141226', card: '#1C1A33', accent: '#5B5CE6', accent2: '#818CF8' },
    { id: 'midnight-oled', name: 'Midnight OLED', base: '#000000', surface: '#050507', elevated: '#0C0C10', card: '#14141B', accent: '#3B82F6', accent2: '#60A5FA' },
    { id: 'emerald-night', name: 'Emerald Night', base: '#050B09', surface: '#08110E', elevated: '#0E1C17', card: '#152822', accent: '#10B981', accent2: '#34D399' },
    { id: 'warm-obsidian', name: 'Warm Obsidian', base: '#0C0907', surface: '#110D0A', elevated: '#1A1410', card: '#241C16', accent: '#D97706', accent2: '#F59E0B' },
    { id: 'frost', name: 'Frost', base: '#0D1117', surface: '#131922', elevated: '#1A2230', card: '#222D40', accent: '#38BDF8', accent2: '#7DD3FC' }
  ];

  const SHORTCUTS = [
    { name: 'YouTube', glyph: '▶', bg: 'linear-gradient(135deg,#EF4444,#991B1B)', url: 'https://m.youtube.com' },
    { name: 'GitHub', glyph: 'GH', bg: 'linear-gradient(135deg,#374151,#111827)', url: 'https://github.com/Kioveer/axiom-lite' },
    { name: 'Яндекс Музыка', glyph: '♪', bg: 'linear-gradient(135deg,#F59E0B,#D97706)', url: 'https://music.yandex.ru' },
    { name: 'Telegram', glyph: '✈', bg: 'linear-gradient(135deg,#38BDF8,#0284C7)', url: 'https://web.telegram.org' },
    { name: 'Почта', glyph: '@', bg: 'linear-gradient(135deg,#6366F1,#4338CA)', url: 'https://mail.yandex.ru' },
    { name: 'Погода', glyph: '☾', bg: 'linear-gradient(135deg,#2D5DA8,#1E3A8A)', url: 'https://yandex.ru/pogoda' }
  ];

  const SEARCH_ENGINES = ['DuckDuckGo', 'Google', 'Яндекс', 'Brave', 'Bing'];
  const UA_OPTIONS = ['Chrome Android', 'Firefox', 'Safari iPhone', 'Desktop Chrome'];
  const GEMINI_MODELS = ['gemini-3.5-flash-lite', 'gemini-3.6-flash', 'gemini-3.8-flash'];

  const bridge = window.AxiomBridge || null;

  let uiState = {
    activeTabId: 'tab-1',
    tabs: [{ id: 'tab-1', title: 'Новая вкладка', url: 'axiom://newtab', isStartPage: true, sleeping: false, canGoBack: false, canGoForward: false }],
    settings: {
      themeId: 'obsidian-blue',
      customAccent: '',
      searchEngine: 'DuckDuckGo',
      adBlockEnabled: true,
      blockedCount: 0,
      gpc: true,
      dnt: true,
      hideReferer: true,
      userAgent: 'Chrome Android',
      geminiModel: 'gemini-3.5-flash-lite',
      hasApiKey: false,
      geminiApiKeyMasked: ''
    },
    bookmarks: [],
    history: [],
    downloads: [],
    media: { active: false, playing: false, title: 'Нет медиа', artist: 'Откройте музыку во вкладке', source: 'Островок', artwork: '', duration: 0, currentTime: 0 },
    islandMode: 'music',
    islandExpanded: false,
    openSheet: null,
    menuSubView: null,
    agentActions: []
  };

  const $ = (id) => document.getElementById(id);

  function esc(str) {
    return String(str == null ? '' : str).replace(/[&<>"']/g, function (m) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[m];
    });
  }

  function fmtTime(sec) {
    const s = Math.max(0, Math.floor(sec || 0));
    return Math.floor(s / 60) + ':' + String(s % 60).padStart(2, '0');
  }

  function hexToRgba(hex, a) {
    const clean = String(hex || '').replace('#', '');
    if (clean.length !== 6) return 'rgba(45,93,168,' + a + ')';
    const n = parseInt(clean, 16);
    return 'rgba(' + ((n >> 16) & 255) + ',' + ((n >> 8) & 255) + ',' + (n & 255) + ',' + a + ')';
  }

  let toastTimer = null;
  function showToast(msg) {
    const el = $('toast');
    if (!el) return;
    el.textContent = msg;
    el.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => el.classList.remove('show'), 2200);
  }

  function getActiveTab() {
    return uiState.tabs.find(t => t.id === uiState.activeTabId) || uiState.tabs[0];
  }

  function getTheme() {
    return THEMES.find(t => t.id === uiState.settings.themeId) || THEMES[0];
  }

  function applyTheme() {
    const t = getTheme();
    const accent = uiState.settings.customAccent || t.accent;
    const root = document.documentElement.style;
    root.setProperty('--bg-base', t.base);
    root.setProperty('--bg-surface', t.surface);
    root.setProperty('--bg-elevated', t.elevated);
    root.setProperty('--bg-card', t.card);
    root.setProperty('--accent', accent);
    root.setProperty('--accent-2', uiState.settings.customAccent ? accent : t.accent2);
    root.setProperty('--accent-glow', hexToRgba(accent, 0.44));
    root.setProperty('--accent-soft', hexToRgba(accent, 0.22));
  }

  function syncTouchZones() {
    if (!bridge) return;
    const active = getActiveTab();
    const modal = Boolean(uiState.openSheet || uiState.islandExpanded || (active && active.isStartPage));
    bridge.setModalOpen(modal);
    const rects = [];
    ['island', 'bottomDock'].forEach(id => {
      const el = $(id);
      if (!el) return;
      const r = el.getBoundingClientRect();
      rects.push({ left: r.left, top: r.top, right: r.right, bottom: r.bottom });
    });
    bridge.setInteractiveRects(JSON.stringify(rects));
  }

  function updateClock() {
    const now = new Date();
    const hh = String(now.getHours()).padStart(2, '0');
    const mm = String(now.getMinutes()).padStart(2, '0');
    const sc = $('startClock');
    if (sc) sc.textContent = hh + ':' + mm;
    const sd = $('startDate');
    if (sd) {
      try { sd.textContent = now.toLocaleDateString('ru-RU', { weekday: 'long', day: 'numeric', month: 'long' }); }
      catch (_) { sd.textContent = ''; }
    }
  }

  function renderShortcuts() {
    const grid = $('shortcutsGrid');
    grid.innerHTML = SHORTCUTS.map(s =>
      '<button class="shortcut-tile" data-url="' + esc(s.url) + '">' +
        '<div class="shortcut-icon" style="background:' + s.bg + '">' + esc(s.glyph) + '</div>' +
        '<span class="shortcut-name">' + esc(s.name) + '</span>' +
      '</button>'
    ).join('');
    grid.querySelectorAll('[data-url]').forEach(btn => {
      btn.addEventListener('click', () => {
        if (bridge) bridge.navigate(btn.dataset.url);
      });
    });
  }

  function renderMainState() {
    applyTheme();
    const tab = getActiveTab();
    const isStart = Boolean(tab && tab.isStartPage);
    $('app').classList.toggle('start-mode', isStart);

    $('btnBack').disabled = !(tab && (tab.canGoBack || !tab.isStartPage));
    $('btnFwd').disabled = !(tab && tab.canGoForward);

    const input = $('omniboxInput');
    input.placeholder = 'Введите запрос в ' + (uiState.settings.searchEngine || 'DuckDuckGo');
    if (document.activeElement !== input) {
      input.value = isStart ? '' : (tab.url || '');
    }

    $('tabCountBadge').textContent = uiState.tabs.length;
    $('statTabs').textContent = uiState.tabs.length;
    $('statBlocked').textContent = uiState.settings.blockedCount || 0;
    $('statEngine').textContent = uiState.settings.searchEngine || 'DuckDuckGo';

    const sb = $('shieldBadge');
    sb.textContent = uiState.settings.adBlockEnabled ? (uiState.settings.blockedCount || 0) : 'OFF';
    sb.classList.toggle('off', !uiState.settings.adBlockEnabled);

    renderIsland();
    if (uiState.openSheet === 'tabs') renderTabsSheet();
    if (uiState.openSheet === 'menu') renderMenuSheet();
    if (uiState.openSheet === 'settings') renderSettingsSheet();
    if (uiState.openSheet === 'shield') renderShieldPopover();
    setTimeout(syncTouchZones, 40);
  }

  function renderIsland() {
    const island = $('island');
    const compact = $('islandCompact');
    const expanded = $('islandExpanded');
    const dl = uiState.downloads[0];
    const showDl = uiState.islandMode === 'download' && dl;

    island.classList.toggle('expanded', uiState.islandExpanded);

    if (showDl) {
      compact.innerHTML =
        '<div class="island-art-mini">↓</div>' +
        '<span class="island-label-mini">' + (dl.progress < 100 ? dl.progress + '%' : 'Готово') + '</span>' +
        '<span style="font-size:10.5px;font-weight:700;color:var(--success)">' + (dl.progress < 100 ? '↓' : '✓') + '</span>';
    } else {
      const m = uiState.media;
      const art = m.artwork ? '<img src="' + esc(m.artwork) + '" alt="" />' : '♪';
      compact.innerHTML =
        '<div class="island-art-mini">' + art + '</div>' +
        '<span class="island-label-mini">' + esc(m.active ? m.title : 'Axiom Островок') + '</span>' +
        '<div class="eq ' + (m.playing ? 'playing' : '') + '"><span></span><span></span><span></span><span></span></div>';
    }

    const modeBar =
      '<div class="island-top-row">' +
        '<div class="island-mode-pills">' +
          '<button class="island-pill-btn ' + (uiState.islandMode === 'music' ? 'active' : '') + '" data-imode="music">Музыка</button>' +
          '<button class="island-pill-btn ' + (uiState.islandMode === 'download' ? 'active' : '') + '" data-imode="download">Загрузка</button>' +
        '</div>' +
        '<button class="close-mini" data-icollapse="1">×</button>' +
      '</div>';

    if (showDl) {
      expanded.innerHTML = modeBar +
        '<div class="island-track-row">' +
          '<div class="island-art-lg" style="font-size:20px">↓</div>' +
          '<div class="island-meta"><div class="island-title">' + esc(dl.name) + '</div><div class="island-artist">' + esc(dl.status) + '</div></div>' +
        '</div>' +
        '<div class="island-progress-bar"><div class="island-progress-fill" style="width:' + dl.progress + '%"></div></div>' +
        '<div class="island-times"><span>' + dl.progress + '%</span><span>DownloadManager</span></div>';
    } else {
      const m = uiState.media;
      const pct = m.duration > 0 ? Math.min(100, (m.currentTime / m.duration) * 100) : 0;
      const art = m.artwork ? '<img src="' + esc(m.artwork) + '" alt="" />' : '♪';
      expanded.innerHTML = modeBar +
        '<div class="island-track-row">' +
          '<div class="island-art-lg">' + art + '</div>' +
          '<div class="island-meta">' +
            '<div class="island-title">' + esc(m.title) + '</div>' +
            '<div class="island-artist">' + esc(m.artist) + ' · ' + esc(m.source) + '</div>' +
          '</div>' +
          '<div class="eq ' + (m.playing ? 'playing' : '') + '"><span></span><span></span><span></span><span></span></div>' +
        '</div>' +
        '<div>' +
          '<div class="island-progress-bar" id="islandScrub"><div class="island-progress-fill" style="width:' + pct + '%"></div></div>' +
          '<div class="island-times"><span>' + fmtTime(m.currentTime) + '</span><span>' + fmtTime(m.duration) + '</span></div>' +
        '</div>' +
        '<div class="island-controls">' +
          '<div class="island-transport">' +
            '<button class="ctrl-btn" data-mc="prev">⏮</button>' +
            '<button class="ctrl-btn primary" data-mc="toggle">' + (m.playing ? '⏸' : '▶') + '</button>' +
            '<button class="ctrl-btn" data-mc="next">⏭</button>' +
          '</div>' +
          '<button class="pill-btn" data-jump-media="1">К вкладке</button>' +
        '</div>' +
        '<div class="island-hint">Перетаскивай островок · двойной тап — в центр</div>';
    }

    expanded.querySelectorAll('[data-imode]').forEach(btn => {
      btn.addEventListener('click', (e) => { e.stopPropagation(); uiState.islandMode = btn.dataset.imode; renderIsland(); syncTouchZones(); });
    });
    expanded.querySelectorAll('[data-icollapse]').forEach(btn => {
      btn.addEventListener('click', (e) => { e.stopPropagation(); uiState.islandExpanded = false; renderIsland(); syncTouchZones(); });
    });
    expanded.querySelectorAll('[data-mc]').forEach(btn => {
      btn.addEventListener('click', (e) => { e.stopPropagation(); if (bridge) bridge.mediaControl(btn.dataset.mc, 0); });
    });
    const jmp = expanded.querySelector('[data-jump-media]');
    if (jmp) jmp.addEventListener('click', (e) => { e.stopPropagation(); uiState.islandExpanded = false; if (bridge) bridge.jumpToMediaTab(); renderIsland(); syncTouchZones(); });
    const scrub = $('islandScrub');
    if (scrub) {
      scrub.addEventListener('click', (e) => {
        e.stopPropagation();
        if (!uiState.media.duration) return;
        const r = scrub.getBoundingClientRect();
        const ratio = Math.max(0, Math.min(1, (e.clientX - r.left) / r.width));
        if (bridge) bridge.mediaControl('seek', uiState.media.duration * ratio);
      });
    }
  }

  /* Jelly-Spring Drag Physics */
  const jelly = { x: 0, y: 0, sx: 1, sy: 1, skew: 0, vsx: 0, vsy: 0, vskew: 0, dragging: false, moved: false, startPX: 0, startPY: 0, startX: 0, startY: 0, lastPX: 0, lastTap: 0, raf: null };

  function applyJelly() {
    $('island').style.transform = 'translate(calc(-50% + ' + jelly.x + 'px), ' + jelly.y + 'px) scale(' + jelly.sx.toFixed(4) + ',' + jelly.sy.toFixed(4) + ') skewX(' + jelly.skew.toFixed(2) + 'deg)';
  }

  function kickJelly() {
    if (jelly.raf) return;
    const loop = () => {
      jelly.vsx = (jelly.vsx + (1 - jelly.sx) * 0.22) * 0.72;
      jelly.vsy = (jelly.vsy + (1 - jelly.sy) * 0.22) * 0.72;
      jelly.vskew = (jelly.vskew - jelly.skew * 0.22) * 0.72;
      jelly.sx += jelly.vsx; jelly.sy += jelly.vsy; jelly.skew += jelly.vskew;
      applyJelly();
      syncTouchZones();
      if (jelly.dragging || Math.abs(1 - jelly.sx) > 0.002 || Math.abs(1 - jelly.sy) > 0.002 || Math.abs(jelly.skew) > 0.05) {
        jelly.raf = requestAnimationFrame(loop);
      } else {
        jelly.sx = 1; jelly.sy = 1; jelly.skew = 0; applyJelly(); jelly.raf = null; syncTouchZones();
      }
    };
    jelly.raf = requestAnimationFrame(loop);
  }

  function setupIslandDrag() {
    const island = $('island');
    island.addEventListener('pointerdown', (e) => {
      if (uiState.islandExpanded || e.target.closest('button')) return;
      jelly.dragging = true; jelly.moved = false;
      jelly.startPX = e.clientX; jelly.startPY = e.clientY; jelly.lastPX = e.clientX;
      jelly.startX = jelly.x; jelly.startY = jelly.y;
      try { island.setPointerCapture(e.pointerId); } catch (_) {}
      jelly.sx = 1.08; jelly.sy = 0.93; kickJelly();
    });
    island.addEventListener('pointermove', (e) => {
      if (!jelly.dragging) return;
      const dx = e.clientX - jelly.startPX, dy = e.clientY - jelly.startPY;
      if (Math.hypot(dx, dy) > 6) jelly.moved = true;
      const vx = e.clientX - jelly.lastPX; jelly.lastPX = e.clientX;
      const maxX = Math.max(40, (window.innerWidth - 150) / 2);
      const maxY = Math.max(60, window.innerHeight - 170);
      jelly.x = Math.max(-maxX, Math.min(maxX, jelly.startX + dx));
      jelly.y = Math.max(0, Math.min(maxY, jelly.startY + dy));
      jelly.sx = 1 + Math.min(0.24, Math.abs(vx) * 0.015);
      jelly.sy = 1 - Math.min(0.1, Math.abs(vx) * 0.006);
      jelly.skew = Math.max(-14, Math.min(14, -vx * 0.55));
      kickJelly();
    });
    const finish = () => {
      if (!jelly.dragging) return;
      jelly.dragging = false;
      if (!jelly.moved) {
        const now = Date.now();
        if (now - jelly.lastTap < 270) {
          jelly.x = 0; jelly.y = 0; jelly.sx = 1.18; jelly.sy = 0.84;
          showToast('Островок возвращён в центр');
        } else {
          jelly.x = 0; jelly.y = Math.min(jelly.y, 4);
          uiState.islandExpanded = true; renderIsland();
        }
        jelly.lastTap = now;
      } else {
        jelly.sx = 1.12; jelly.sy = 0.88;
      }
      kickJelly();
    };
    island.addEventListener('pointerup', finish);
    island.addEventListener('pointercancel', finish);
    applyJelly();
  }

  /* Overlays */
  function openSheet(name) {
    uiState.openSheet = uiState.openSheet === name ? null : name;
    if (uiState.openSheet) uiState.islandExpanded = false;
    renderOverlays();
  }

  function closeOverlays() {
    uiState.openSheet = null;
    uiState.menuSubView = null;
    renderOverlays();
  }

  function renderOverlays() {
    $('overlayBackdrop').classList.toggle('open', Boolean(uiState.openSheet && uiState.openSheet !== 'shield'));
    $('sheetTabs').classList.toggle('open', uiState.openSheet === 'tabs');
    $('sheetMenu').classList.toggle('open', uiState.openSheet === 'menu');
    $('sheetAgent').classList.toggle('open', uiState.openSheet === 'agent');
    $('sheetSettings').classList.toggle('open', uiState.openSheet === 'settings');
    renderShieldPopover();
    if (uiState.openSheet === 'tabs') renderTabsSheet();
    if (uiState.openSheet === 'menu') renderMenuSheet();
    if (uiState.openSheet === 'agent') renderAgentSheet();
    if (uiState.openSheet === 'settings') renderSettingsSheet();
    renderIsland();
    setTimeout(syncTouchZones, 60);
  }

  function renderShieldPopover() {
    const pop = $('shieldPopover');
    const open = uiState.openSheet === 'shield';
    pop.classList.toggle('open', open);
    if (!open) return;
    pop.innerHTML =
      '<div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:8px">' +
        '<b style="font-size:13.5px">Защита Axiom</b>' +
        '<label class="switch"><input type="checkbox" id="toggleAdBlock" ' + (uiState.settings.adBlockEnabled ? 'checked' : '') + ' /><span class="slider"></span></label>' +
      '</div>' +
      '<div style="font-size:12px;color:var(--text-dim)">Заблокировано: <b style="color:var(--success)">' + (uiState.settings.blockedCount || 0) + '</b> трекеров и баннеров</div>';
    $('toggleAdBlock').addEventListener('change', (e) => {
      if (bridge) bridge.updateSetting('adBlockEnabled', String(e.target.checked));
    });
  }

  function renderTabsSheet() {
    $('sheetTabCount').textContent = '(' + uiState.tabs.length + ')';
    const body = $('tabsSheetBody');
    body.innerHTML = '<div class="tabs-grid">' + uiState.tabs.map(t => {
      const act = t.id === uiState.activeTabId;
      return '<div class="tab-card ' + (act ? 'active' : '') + '" data-sw="' + esc(t.id) + '">' +
        '<div class="tab-card-top"><span class="tab-card-title">' + esc(t.title) + '</span><button class="tab-close" data-cl="' + esc(t.id) + '">×</button></div>' +
        '<div class="tab-card-preview">' +
          '<div style="font-size:10.5px;color:var(--text-muted);word-break:break-all">' + esc(t.url) + '</div>' +
          (t.sleeping ? '<span class="sleep-badge">☾ спит</span>' : (t.hasMedia ? '<span class="playing-badge">♪ медиа</span>' : '')) +
        '</div></div>';
    }).join('') + '</div>';
    body.querySelectorAll('[data-sw]').forEach(el => {
      el.addEventListener('click', (e) => { if (e.target.closest('[data-cl]')) return; if (bridge) bridge.switchTab(el.dataset.sw); closeOverlays(); });
    });
    body.querySelectorAll('[data-cl]').forEach(btn => {
      btn.addEventListener('click', (e) => { e.stopPropagation(); if (bridge) bridge.closeTab(btn.dataset.cl); });
    });
  }

  function renderMenuSheet() {
    const title = $('menuSheetTitle');
    const body = $('menuSheetBody');
    if (uiState.menuSubView === 'bookmarks') {
      title.textContent = 'Закладки';
      body.innerHTML = '<button class="btn-ghost" data-mb="1" style="margin-bottom:10px">← Назад</button>' +
        uiState.bookmarks.map(b => '<div class="list-row" data-go="' + esc(b.url) + '"><div style="min-width:0;flex:1"><div style="font-size:13px;font-weight:700">' + esc(b.title) + '</div><div style="font-size:10.5px;color:var(--text-muted)">' + esc(b.url) + '</div></div></div>').join('');
    } else if (uiState.menuSubView === 'history') {
      title.textContent = 'История';
      body.innerHTML = '<div style="display:flex;justify-content:space-between;margin-bottom:10px"><button class="btn-ghost" data-mb="1">← Назад</button><button class="btn-ghost" id="btnClrH">Очистить</button></div>' +
        (uiState.history.length ? uiState.history.map(h => '<div class="list-row" data-go="' + esc(h.url) + '"><div style="flex:1;min-width:0"><div style="font-size:12.5px;font-weight:600">' + esc(h.title) + '</div><div style="font-size:10.5px;color:var(--text-muted)">' + esc(h.url) + '</div></div><span style="font-size:10.5px;color:var(--text-muted)">' + esc(h.time || '') + '</span></div>').join('') : '<div style="text-align:center;color:var(--text-muted);padding:18px">История пуста</div>');
    } else if (uiState.menuSubView === 'downloads') {
      title.textContent = 'Загрузки';
      body.innerHTML = '<button class="btn-ghost" data-mb="1" style="margin-bottom:10px">← Назад</button>' +
        (uiState.downloads.length ? uiState.downloads.map(d => '<div class="glass-card" style="margin-bottom:8px"><div style="display:flex;justify-content:space-between;font-size:12.5px;font-weight:700"><span>' + esc(d.name) + '</span><span>' + d.progress + '%</span></div><div style="font-size:10.5px;color:var(--text-muted);margin:3px 0 6px">' + esc(d.status) + '</div><div class="island-progress-bar"><div class="island-progress-fill" style="width:' + d.progress + '%"></div></div></div>').join('') : '<div style="text-align:center;color:var(--text-muted);padding:18px">Загрузок пока нет</div>');
    } else {
      title.textContent = 'Меню Axiom Lite';
      body.innerHTML = '<div class="menu-grid">' +
        '<button class="menu-item" data-ma="bookmarks"><span class="menu-ico">★</span>Закладки</button>' +
        '<button class="menu-item" data-ma="history"><span class="menu-ico">↺</span>История</button>' +
        '<button class="menu-item" data-ma="downloads"><span class="menu-ico">↓</span>Загрузки</button>' +
        '<button class="menu-item" data-ma="agent"><span class="menu-ico">✦</span>Агент Gemini</button>' +
        '<button class="menu-item" data-ma="sleep"><span class="menu-ico">☾</span>Усыпить фоновые</button>' +
        '<button class="menu-item" data-ma="settings"><span class="menu-ico">⚙</span>Настройки и темы</button>' +
      '</div>';
    }
    body.querySelectorAll('[data-ma]').forEach(btn => {
      btn.addEventListener('click', () => {
        const a = btn.dataset.ma;
        if (a === 'bookmarks' || a === 'history' || a === 'downloads') { uiState.menuSubView = a; renderMenuSheet(); }
        else if (a === 'agent') { uiState.menuSubView = null; openSheet('agent'); }
        else if (a === 'settings') { uiState.menuSubView = null; openSheet('settings'); }
        else if (a === 'sleep') { if (bridge) bridge.sleepBackgroundTabs(); showToast('Фоновые вкладки усыплены'); closeOverlays(); }
      });
    });
    const back = body.querySelector('[data-mb]');
    if (back) back.addEventListener('click', () => { uiState.menuSubView = null; renderMenuSheet(); });
    const clr = $('btnClrH');
    if (clr) clr.addEventListener('click', () => { if (bridge) bridge.clearHistory(); showToast('История очищена'); });
    body.querySelectorAll('[data-go]').forEach(el => {
      el.addEventListener('click', () => { if (bridge) bridge.navigate(el.dataset.go); closeOverlays(); });
    });
  }

  function renderAgentSheet() {
    const body = $('agentSheetBody');
    const chips = ['Открой YouTube', 'Включи тёмную тему', 'Смени акцент на изумрудный', 'Закрой вкладки'];
    body.innerHTML =
      '<div class="agent-chips">' + chips.map(c => '<button class="agent-chip" data-chip="' + esc(c) + '">' + esc(c) + '</button>').join('') + '</div>' +
      uiState.agentActions.map(a =>
        '<div class="agent-action-card">' +
          '<div style="font-size:11.5px;color:var(--text-muted)">«' + esc(a.prompt) + '» ' + (a.offline ? '· офлайн' : '· Gemini') + '</div>' +
          '<div class="agent-steps"><span class="step-badge">✓ Выполнено</span></div>' +
          '<div style="display:flex;align-items:center;justify-content:space-between;gap:8px">' +
            '<span style="font-size:12.5px;font-weight:600">' + (a.undone ? 'Отменено' : esc(a.reply)) + '</span>' +
            (!a.undone ? '<button class="btn-ghost" data-undo="' + a.id + '">Вернуть</button>' : '') +
          '</div>' +
        '</div>'
      ).join('') +
      '<form class="agent-input-row" id="agentForm">' +
        '<input class="agent-input" id="agentInput" placeholder="Команда для агента Gemini…" autocomplete="off" />' +
        '<button class="btn-primary" type="submit">→</button>' +
      '</form>';

    body.querySelectorAll('[data-chip]').forEach(b => b.addEventListener('click', () => sendAgentPrompt(b.dataset.chip)));
    body.querySelectorAll('[data-undo]').forEach(b => b.addEventListener('click', () => {
      const item = uiState.agentActions.find(x => String(x.id) === b.dataset.undo);
      if (item && item.prevSettings && bridge) {
        bridge.updateSetting('themeId', item.prevSettings.themeId);
        bridge.updateSetting('customAccent', item.prevSettings.customAccent || '');
        bridge.updateSetting('adBlockEnabled', String(item.prevSettings.adBlockEnabled));
        item.undone = true;
        renderAgentSheet();
        showToast('Настройки возвращены');
      }
    }));
    $('agentForm').addEventListener('submit', (e) => {
      e.preventDefault();
      const v = $('agentInput').value.trim();
      if (!v) return;
      $('agentInput').value = '';
      sendAgentPrompt(v);
    });
  }

  function sendAgentPrompt(prompt) {
    if (bridge) bridge.runGeminiPrompt(prompt);
    showToast('Выполняю…');
  }

  function applyAgentActions(actions) {
    if (!Array.isArray(actions) || !bridge) return;
    actions.forEach(act => {
      if (!act) return;
      const t = act.type, v = String(act.value || '');
      if (t === 'open_url' || t === 'search') bridge.navigate(v);
      else if (t === 'set_theme') bridge.updateSetting('themeId', v);
      else if (t === 'set_accent') bridge.updateSetting('customAccent', v);
      else if (t === 'close_other_tabs') bridge.closeOtherTabs();
      else if (t === 'sleep_background_tabs') bridge.sleepBackgroundTabs();
      else if (t === 'toggle_adblock') bridge.updateSetting('adBlockEnabled', v);
      else if (t === 'media_action') bridge.mediaControl(v, 0);
    });
  }

  function renderSettingsSheet() {
    const body = $('settingsSheetBody');
    const curAccent = uiState.settings.customAccent || getTheme().accent;
    body.innerHTML =
      '<div class="section-lbl">Темы оформления</div>' +
      '<div class="themes-grid">' + THEMES.map(t =>
        '<button class="theme-swatch ' + (uiState.settings.themeId === t.id ? 'active' : '') + '" data-th="' + t.id + '">' +
          '<span class="swatch-dot" style="background:linear-gradient(135deg,' + t.accent + ',' + t.accent2 + ')"></span>' +
          '<span>' + esc(t.name) + '</span>' +
        '</button>'
      ).join('') + '</div>' +
      '<div class="section-lbl">Цвет акцента</div>' +
      '<div class="setting-row"><div><div class="setting-row-title">Градиент и свечение</div></div><input type="color" id="accentPicker" value="' + esc(curAccent) + '" style="width:36px;height:28px;border:none;background:none;padding:0" /></div>' +
      '<div class="section-lbl">Поисковая система</div>' +
      '<div class="seg-row" style="grid-template-columns:repeat(3,1fr)">' + SEARCH_ENGINES.map(en =>
        '<button class="seg-btn ' + (uiState.settings.searchEngine === en ? 'active' : '') + '" data-eng="' + esc(en) + '">' + esc(en) + '</button>'
      ).join('') + '</div>' +
      '<div class="section-lbl">Агент Gemini (локально)</div>' +
      '<div class="setting-row"><div><div class="setting-row-title">Модель</div></div><select class="styled-select" id="gmModel">' + GEMINI_MODELS.map(m => '<option value="' + m + '" ' + (uiState.settings.geminiModel === m ? 'selected' : '') + '>' + m + '</option>').join('') + '</select></div>' +
      '<div class="setting-row" style="flex-direction:column;align-items:stretch;gap:6px"><div class="setting-row-title">API-ключ Gemini ' + (uiState.settings.hasApiKey ? '<span style="color:var(--success)">(сохранён)</span>' : '(опционально)') + '</div><div style="display:flex;gap:6px"><input class="agent-input" id="gmKey" type="password" placeholder="' + (uiState.settings.geminiApiKeyMasked || 'AIza…') + '" /><button class="btn-primary" id="btnSaveKey">OK</button></div></div>' +
      '<div class="section-lbl">Приватность</div>' +
      '<div class="setting-row"><div><div class="setting-row-title">Global Privacy Control</div></div><label class="switch"><input type="checkbox" data-pv="gpc" ' + (uiState.settings.gpc ? 'checked' : '') + ' /><span class="slider"></span></label></div>' +
      '<div class="setting-row"><div><div class="setting-row-title">Do Not Track</div></div><label class="switch"><input type="checkbox" data-pv="dnt" ' + (uiState.settings.dnt ? 'checked' : '') + ' /><span class="slider"></span></label></div>' +
      '<div class="setting-row"><div><div class="setting-row-title">Скрытие Referer</div></div><label class="switch"><input type="checkbox" data-pv="hideReferer" ' + (uiState.settings.hideReferer ? 'checked' : '') + ' /><span class="slider"></span></label></div>' +
      '<div class="setting-row"><div><div class="setting-row-title">User-Agent</div></div><select class="styled-select" id="uaSel">' + UA_OPTIONS.map(u => '<option value="' + u + '" ' + (uiState.settings.userAgent === u ? 'selected' : '') + '>' + u + '</option>').join('') + '</select></div>';

    body.querySelectorAll('[data-th]').forEach(b => b.addEventListener('click', () => { if (bridge) bridge.updateSetting('themeId', b.dataset.th); }));
    $('accentPicker').addEventListener('input', (e) => { if (bridge) bridge.updateSetting('customAccent', e.target.value); });
    body.querySelectorAll('[data-eng]').forEach(b => b.addEventListener('click', () => { if (bridge) bridge.updateSetting('searchEngine', b.dataset.eng); }));
    $('gmModel').addEventListener('change', (e) => { if (bridge) bridge.updateSetting('geminiModel', e.target.value); });
    $('btnSaveKey').addEventListener('click', () => { if (bridge) bridge.updateSetting('geminiApiKey', $('gmKey').value); showToast('Ключ сохранён локально'); });
    body.querySelectorAll('[data-pv]').forEach(c => c.addEventListener('change', () => { if (bridge) bridge.updateSetting(c.dataset.pv, String(c.checked)); }));
    $('uaSel').addEventListener('change', (e) => { if (bridge) bridge.updateSetting('userAgent', e.target.value); });
  }

  /* Global callbacks from Kotlin */
  window.__axiomOnInsets = function (json) {
    try {
      const i = JSON.parse(json);
      document.documentElement.style.setProperty('--inset-top', (i.top || 28) + 'px');
      document.documentElement.style.setProperty('--inset-bottom', (i.bottom || 14) + 'px');
      syncTouchZones();
    } catch (_) {}
  };
  window.__axiomOnState = function (json) {
    try {
      const s = JSON.parse(json);
      uiState.activeTabId = s.activeTabId || uiState.activeTabId;
      uiState.tabs = s.tabs || uiState.tabs;
      uiState.settings = Object.assign(uiState.settings, s.settings || {});
      uiState.bookmarks = s.bookmarks || [];
      uiState.history = s.history || [];
      renderMainState();
    } catch (_) {}
  };
  window.__axiomOnBlocked = function (count) {
    uiState.settings.blockedCount = Number(count) || 0;
    const sb = $('shieldBadge');
    if (sb && uiState.settings.adBlockEnabled) sb.textContent = uiState.settings.blockedCount;
    const st = $('statBlocked');
    if (st) st.textContent = uiState.settings.blockedCount;
  };
  window.__axiomOnMedia = function (json) {
    try {
      const m = JSON.parse(json);
      uiState.media = Object.assign(uiState.media, m);
      renderIsland();
    } catch (_) {}
  };
  window.__axiomOnDownload = function (json) {
    try {
      const d = JSON.parse(json);
      const idx = uiState.downloads.findIndex(x => x.id === d.id);
      if (idx >= 0) uiState.downloads[idx] = d;
      else uiState.downloads.unshift(d);
      uiState.islandMode = 'download';
      renderIsland();
      if (uiState.openSheet === 'menu' && uiState.menuSubView === 'downloads') renderMenuSheet();
    } catch (_) {}
  };
  window.__axiomOnAgentResponse = function (json) {
    try {
      const r = JSON.parse(json);
      const prevSettings = Object.assign({}, uiState.settings);
      applyAgentActions(r.actions || []);
      uiState.agentActions.unshift({ id: Date.now(), prompt: r.prompt, reply: r.reply, offline: r.offline, prevSettings, undone: false });
      if (uiState.agentActions.length > 5) uiState.agentActions.pop();
      renderAgentSheet();
      showToast(r.reply || 'Готово');
    } catch (_) {}
  };
  window.__axiomToast = showToast;
  window.__axiomHandleBack = function () {
    if (uiState.islandExpanded) { uiState.islandExpanded = false; renderIsland(); syncTouchZones(); return true; }
    if (uiState.openSheet) { closeOverlays(); return true; }
    return false;
  };

  /* Bind Toolbar Events */
  $('btnBack').addEventListener('click', () => { if (bridge) bridge.goBack(); });
  $('btnFwd').addEventListener('click', () => { if (bridge) bridge.goForward(); });
  $('btnTabs').addEventListener('click', () => openSheet('tabs'));
  $('btnShield').addEventListener('click', () => openSheet('shield'));
  $('btnMenu').addEventListener('click', () => { uiState.menuSubView = null; openSheet('menu'); });
  $('btnNewTab').addEventListener('click', () => { if (bridge) bridge.newTab('axiom://newtab'); closeOverlays(); });
  $('startAgentBtn').addEventListener('click', () => openSheet('agent'));
  $('overlayBackdrop').addEventListener('click', closeOverlays);
  document.querySelectorAll('[data-close-sheet]').forEach(b => b.addEventListener('click', closeOverlays));
  $('omniboxForm').addEventListener('submit', (e) => {
    e.preventDefault();
    const val = $('omniboxInput').value.trim();
    if (!val) return;
    $('omniboxInput').blur();
    if (bridge) bridge.navigate(val);
    closeOverlays();
  });

  renderShortcuts();
  setupIslandDrag();
  updateClock();
  setInterval(updateClock, 15000);
  renderMainState();
  if (bridge) bridge.requestState();
})();
