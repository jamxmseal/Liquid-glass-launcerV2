const B = window.AndroidBridge;
const S = {
  apps: [], layout: { pages: [{ items: [] }], dock: [] },
  settings: { gridCols: 4, iconSize: 56, showLabels: true },
  currentPage: 0
};

const $ = s => document.querySelector(s);
const iconUrl = pkg => `https://launcher.local/icon/${pkg}`;

function init() {
  loadApps();
  bindGestures();
}

function loadApps() {
  const raw = B ? B.getApps() : '[]';
  try { S.apps = JSON.parse(raw); } catch (_) { S.apps = []; }
  S.apps.sort((a, b) => a.label.localeCompare(b.label));
  
  if (S.layout.dock.length === 0 && S.apps.length > 0) {
    S.layout.dock = S.apps.slice(0, 5).map(a => a.pkg);
    S.layout.pages[0].items = S.apps.slice(5, 20).map(a => ({ type: 'app', pkg: a.pkg }));
  }
  renderAll();
}

function onIconsReady() { renderAll(); }
window.onIconsReady = onIconsReady;

function renderAll() {
  const c = $('#pages-container');
  c.innerHTML = '';
  
  S.layout.pages.forEach((page, pIdx) => {
    const p = document.createElement('div');
    p.className = 'home-page';
    
    // Clock (hanya halaman 0)
    if (pIdx === 0) {
      const clock = document.createElement('div');
      clock.className = 'clock glass';
      clock.style.cssText = 'text-align:center;padding:20px;margin-bottom:20px;';
      clock.innerHTML = `<div style="font-size:48px;font-weight:300;">${new Date().toLocaleTimeString('id-ID', {hour:'2-digit', minute:'2-digit'})}</div>`;
      p.appendChild(clock);
    }

    const grid = document.createElement('div');
    grid.className = 'apps-grid';
    page.items.forEach(it => {
      const a = S.apps.find(x => x.pkg === it.pkg);
      if (!a) return;
      const el = document.createElement('div');
      el.className = 'app-item';
      el.innerHTML = `<img class="app-icon" src="${iconUrl(a.pkg)}" loading="lazy">`;
      if (S.settings.showLabels) el.innerHTML += `<div class="app-label">${a.label}</div>`;
      el.onclick = () => B && B.launchApp(a.pkg);
      
      // Long Press
      let timer;
      el.onpointerdown = () => { timer = setTimeout(() => { B && B.uninstallApp(a.pkg); }, 600); }; // Contoh: long press uninstall
      el.onpointerup = el.onpointerleave = () => clearTimeout(timer);
      
      grid.appendChild(el);
    });
    p.appendChild(grid);
    c.appendChild(p);
  });

  // Render Dock
  const dock = $('#dock');
  dock.innerHTML = '';
  S.layout.dock.forEach(pkg => {
    const a = S.apps.find(x => x.pkg === pkg);
    if (!a) return;
    const el = document.createElement('div');
    el.className = 'app-item';
    el.innerHTML = `<img class="app-icon" src="${iconUrl(a.pkg)}">`;
    el.onclick = () => B && B.launchApp(a.pkg);
    dock.appendChild(el);
  });

  // Render iPhone Bar dynamically ensures it's on top
  if (!$('#iphone-bar')) {
    const bar = document.createElement('div');
    bar.id = 'iphone-bar-container';
    bar.innerHTML = '<div id="iphone-bar"></div>';
    $('#home').appendChild(bar);
  }
}

function bindGestures() {
  // Horizontal Swipe
  const home = $('#home');
  let sx = 0;
  home.addEventListener('touchstart', e => { if(!e.target.closest('.app-item')) sx = e.touches[0].clientX; }, {passive:true});
  home.addEventListener('touchend', e => {
    const dx = e.changedTouches[0].clientX - sx;
    if (dx < -60 && S.currentPage < S.layout.pages.length - 1) { S.currentPage++; $('#pages-container').style.transform = `translateX(-${S.currentPage*100}vw)`; }
    else if (dx > 60 && S.currentPage > 0) { S.currentPage--; $('#pages-container').style.transform = `translateX(-${S.currentPage*100}vw)`; }
  }, {passive:true});
  
  // Drawer
  let sy = 0;
  $('#dock').addEventListener('touchstart', e => sy = e.touches[0].clientY, {passive:true});
  $('#dock').addEventListener('touchend', e => {
    if (sy - e.changedTouches[0].clientY > 50) { $('#drawer').classList.remove('hidden'); }
  }, {passive:true});
}

init();
