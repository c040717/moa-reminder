(() => {
  const root = document.documentElement;
  root.classList.add('js');
  const reduce = window.matchMedia('(prefers-reduced-motion: reduce)').matches;

  /* header state */
  const header = document.querySelector('[data-header]');
  const onScroll = () => header.classList.toggle('is-scrolled', window.scrollY > 40);
  onScroll();
  window.addEventListener('scroll', onScroll, { passive: true });

  /* mobile menu */
  const toggle = document.querySelector('[data-nav-toggle]');
  const links = document.getElementById('nav-links');
  const setMenu = (open) => {
    toggle.setAttribute('aria-expanded', String(open));
    toggle.querySelector('.sr-only').textContent = open ? '메뉴 닫기' : '메뉴 열기';
    links.classList.toggle('is-open', open);
  };
  toggle.addEventListener('click', () => setMenu(toggle.getAttribute('aria-expanded') !== 'true'));
  links.addEventListener('click', (e) => { if (e.target.closest('a')) setMenu(false); });
  document.addEventListener('keydown', (e) => { if (e.key === 'Escape') setMenu(false); });

  /* reveal on scroll */
  const reveals = document.querySelectorAll('.reveal');
  if (reduce || !('IntersectionObserver' in window)) {
    reveals.forEach((el) => el.classList.add('is-in'));
  } else {
    const io = new IntersectionObserver((entries) => {
      entries.forEach((entry) => {
        if (entry.isIntersecting) { entry.target.classList.add('is-in'); io.unobserve(entry.target); }
      });
    }, { rootMargin: '0px 0px -10% 0px', threshold: 0.08 });
    reveals.forEach((el) => io.observe(el));
  }

  /* drag to scroll (mouse) */
  const dragScroll = (el) => {
    let startX = 0, startLeft = 0, down = false, moved = false;
    el.addEventListener('pointerdown', (e) => {
      if (e.pointerType !== 'mouse' || e.button !== 0) return;
      down = true; moved = false; startX = e.clientX; startLeft = el.scrollLeft;
    });
    el.addEventListener('pointermove', (e) => {
      if (!down) return;
      const dx = e.clientX - startX;
      if (!moved && Math.abs(dx) > 4) { moved = true; el.classList.add('is-dragging'); el.setPointerCapture(e.pointerId); }
      if (moved) el.scrollLeft = startLeft - dx;
    });
    const end = () => { down = false; if (moved) el.classList.remove('is-dragging'); };
    el.addEventListener('pointerup', end);
    el.addEventListener('pointercancel', end);
    el.addEventListener('click', (e) => { if (moved) { e.preventDefault(); e.stopPropagation(); moved = false; } }, true);
    el.addEventListener('dragstart', (e) => e.preventDefault());
  };
  document.querySelectorAll('[data-lineup], [data-scroller]').forEach(dragScroll);

  /* news scroller: progress + arrows */
  const scroller = document.querySelector('[data-scroller]');
  if (scroller) {
    const bar = document.querySelector('[data-progress]');
    const prev = document.querySelector('[data-prev]');
    const next = document.querySelector('[data-next]');
    const update = () => {
      const max = scroller.scrollWidth - scroller.clientWidth;
      const visible = scroller.clientWidth / scroller.scrollWidth;
      const pos = max > 0 ? scroller.scrollLeft / max : 0;
      const w = Math.max(visible, 0.15) * 100;
      bar.style.width = w + '%';
      bar.style.left = (pos * (100 - w)) + '%';
      prev.disabled = scroller.scrollLeft <= 2;
      next.disabled = scroller.scrollLeft >= max - 2;
    };
    const step = () => {
      const card = scroller.querySelector('.news-card');
      return card ? card.getBoundingClientRect().width + 20 : 320;
    };
    prev.addEventListener('click', () => scroller.scrollBy({ left: -step(), behavior: reduce ? 'auto' : 'smooth' }));
    next.addEventListener('click', () => scroller.scrollBy({ left: step(), behavior: reduce ? 'auto' : 'smooth' }));
    scroller.addEventListener('scroll', update, { passive: true });
    window.addEventListener('resize', update);
    update();
  }

  /* open update history from cards */
  const history = document.getElementById('history');
  document.querySelectorAll('[data-open-history]').forEach((a) => {
    a.addEventListener('click', () => { if (history) history.open = true; });
  });

  /* screen dialog */
  const dialog = document.querySelector('.shot-dialog');
  if (dialog && typeof dialog.showModal === 'function') {
    const img = dialog.querySelector('.shot-img');
    const title = dialog.querySelector('#shot-title');
    const desc = dialog.querySelector('#shot-desc');
    let opener = null;
    document.querySelectorAll('[data-shot]').forEach((a) => {
      a.addEventListener('click', (e) => {
        e.preventDefault();
        opener = a;
        img.src = a.getAttribute('href');
        img.alt = a.dataset.title + ' 화면';
        title.textContent = a.dataset.title;
        desc.textContent = a.dataset.desc || '';
        dialog.showModal();
      });
    });
    dialog.addEventListener('click', (e) => { if (e.target === dialog) dialog.close(); });
    dialog.addEventListener('close', () => { if (opener) opener.focus(); });
  }
})();
