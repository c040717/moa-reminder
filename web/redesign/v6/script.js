// 모아 다운로드 페이지 v6
(() => {
  const calm = matchMedia("(prefers-reduced-motion: reduce)").matches;

  // ───────── 헤더: 스크롤하면 배경 ─────────
  const header = document.querySelector("[data-header]");
  const onScrollHeader = () => header.classList.toggle("is-scrolled", scrollY > 12);
  addEventListener("scroll", onScrollHeader, { passive: true });
  onScrollHeader();

  // ───────── 모바일 메뉴 ─────────
  const toggle = document.querySelector("[data-menu]");
  const nav = document.querySelector("[data-nav]");
  const setMenu = (open) => {
    nav.classList.toggle("is-open", open);
    toggle.setAttribute("aria-expanded", String(open));
  };
  toggle.addEventListener("click", () => setMenu(!nav.classList.contains("is-open")));
  nav.addEventListener("click", (e) => { if (e.target.closest("a")) setMenu(false); });
  addEventListener("keydown", (e) => {
    if (e.key === "Escape" && nav.classList.contains("is-open")) { setMenu(false); toggle.focus(); }
  });

  // ───────── 스크롤 등장: 지금 화면 아래에 있는 요소만 숨겼다가 보여 준다 (첫 화면 깜빡임 없음) ─────────
  const reveals = [...document.querySelectorAll(".reveal")];
  if (!calm && "IntersectionObserver" in window) {
    const io = new IntersectionObserver((entries) => {
      entries.forEach((e) => {
        if (!e.isIntersecting) return;
        const el = e.target;
        // 같은 줄에 있는 형제 요소는 살짝 순서대로
        const siblings = [...el.parentElement.children].filter((c) => c.classList.contains("reveal"));
        const i = Math.max(0, siblings.indexOf(el));
        el.style.transitionDelay = Math.min(i, 5) * 90 + "ms";
        el.classList.remove("is-pending");
        el.addEventListener("transitionend", () => { el.style.transitionDelay = ""; }, { once: true });
        io.unobserve(el);
      });
    }, { rootMargin: "0px 0px -8% 0px", threshold: 0.12 });
    const vh = innerHeight;
    reveals.forEach((el) => {
      if (el.getBoundingClientRect().top > vh * 0.92) {
        el.classList.add("is-pending");
        io.observe(el);
      }
    });
    // 메뉴 링크로 건너뛰어 지나친 요소도 숨은 채 남지 않게
    let sweeping = false;
    const sweep = () => {
      sweeping = false;
      document.querySelectorAll(".reveal.is-pending").forEach((el) => {
        if (el.getBoundingClientRect().top < innerHeight) { el.classList.remove("is-pending"); io.unobserve(el); }
      });
    };
    addEventListener("scroll", () => {
      if (!sweeping) { sweeping = true; setTimeout(() => requestAnimationFrame(sweep), 250); }
    }, { passive: true });
  }

  // ───────── 색 카드 두 줄: 스크롤에 따라 서로 반대로 천천히 흐름 ─────────
  const rowsWrap = document.querySelector("[data-rows]");
  const rows = [...document.querySelectorAll("[data-row]")];
  if (!calm && rowsWrap && rows.length) {
    let ticking = false;
    let visible = false;
    const update = () => {
      ticking = false;
      const r = rowsWrap.getBoundingClientRect();
      // 화면 아래에서 들어와 위로 나갈 때까지 0 → 1
      const p = Math.min(1, Math.max(0, (innerHeight - r.top) / (innerHeight + r.height)));
      const range = Math.min(260, innerWidth * 0.28);
      rows.forEach((row) => {
        const dir = Number(row.dataset.row);
        row.style.setProperty("--shift", ((p - 0.5) * -range * dir).toFixed(1) + "px");
      });
    };
    const request = () => { if (visible && !ticking) { ticking = true; requestAnimationFrame(update); } };
    new IntersectionObserver(([e]) => { visible = e.isIntersecting; request(); }).observe(rowsWrap);
    addEventListener("scroll", request, { passive: true });
    addEventListener("resize", request);
    update();
  }

  // ───────── 화면 둘러보기: 지금 읽는 단계의 화면으로 바꾸기 ─────────
  const steps = [...document.querySelectorAll(".tstep")];
  const shots = [...document.querySelectorAll("[data-shot]")];
  const num = document.querySelector("[data-tour-num]");
  if (steps.length && shots.length && "IntersectionObserver" in window) {
    const activate = (idx) => {
      steps.forEach((s, i) => s.classList.toggle("is-on", i === idx));
      shots.forEach((img, i) => img.classList.toggle("is-on", i === idx));
      if (num) num.textContent = String(idx + 1).padStart(2, "0");
    };
    const so = new IntersectionObserver((entries) => {
      entries.forEach((e) => { if (e.isIntersecting) activate(Number(e.target.dataset.step)); });
    }, { rootMargin: "-45% 0px -45% 0px" });
    steps.forEach((s) => so.observe(s));
  }
})();
