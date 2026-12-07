// 모아 다운로드 페이지 v4
(() => {
  const root = document.documentElement;
  root.classList.add("js");
  const calm = matchMedia("(prefers-reduced-motion: reduce)").matches;

  // 헤더: 스크롤하면 어두운 배경
  const header = document.querySelector("[data-header]");
  const onScroll = () => header.classList.toggle("scrolled", scrollY > 24);

  // 모바일 메뉴
  const toggle = document.querySelector("[data-menu-toggle]");
  const setMenu = (open) => {
    header.classList.toggle("open", open);
    toggle.setAttribute("aria-expanded", String(open));
    toggle.querySelector(".sr-only").textContent = open ? "메뉴 닫기" : "메뉴 열기";
  };
  toggle.addEventListener("click", () => setMenu(!header.classList.contains("open")));
  document.querySelectorAll("#nav-links a").forEach((a) => a.addEventListener("click", () => setMenu(false)));
  addEventListener("keydown", (e) => { if (e.key === "Escape" && header.classList.contains("open")) { setMenu(false); toggle.focus(); } });

  // 스크롤 등장
  const reveals = document.querySelectorAll(".reveal");
  if (calm || !("IntersectionObserver" in window)) {
    reveals.forEach((el) => el.classList.add("in"));
  } else {
    const io = new IntersectionObserver((entries) => {
      entries.forEach((e) => {
        if (e.isIntersecting) { e.target.classList.add("in"); io.unobserve(e.target); }
      });
    }, { rootMargin: "0px 0px -8% 0px", threshold: 0.08 });
    reveals.forEach((el) => io.observe(el));
  }

  // 잇는 선: 스크롤에 맞춰 그리기
  const stage = document.querySelector("[data-connect]");
  const nodes = stage ? [...stage.querySelectorAll(".node")] : [];
  const nodeAt = [0.36, 0.55, 0.74];
  const drawLine = () => {
    if (!stage) return;
    let p = 1;
    if (!calm) {
      const r = stage.getBoundingClientRect();
      const vh = innerHeight;
      p = (vh * 0.95 - r.top) / (vh * 0.55 + r.height * 0.5);
      p = Math.min(1, Math.max(0, p));
    }
    stage.style.setProperty("--draw", String(1 - p));
    nodes.forEach((n, i) => n.classList.toggle("on", p >= nodeAt[i] || calm));
  };

  let ticking = false;
  addEventListener("scroll", () => {
    if (ticking) return;
    ticking = true;
    requestAnimationFrame(() => { onScroll(); drawLine(); ticking = false; });
  }, { passive: true });
  addEventListener("resize", drawLine);
  onScroll();
  drawLine();

  // 탭 쇼케이스
  const showcase = document.querySelector("[data-showcase]");
  if (showcase) {
    const slides = [...showcase.querySelectorAll(".slide")];
    const tabs = [...showcase.querySelectorAll("[data-tab]")];
    const panel = showcase.querySelector('[role="tabpanel"]');
    const dotsBox = showcase.querySelector("[data-dots]");
    let index = 0;
    let timer = null;

    const dots = slides.map((_, i) => {
      const b = document.createElement("button");
      b.type = "button";
      b.setAttribute("aria-label", `${i + 1}번째 화면`);
      b.addEventListener("click", () => { go(i); stop(true); });
      dotsBox.appendChild(b);
      return b;
    });

    function go(i) {
      index = (i + slides.length) % slides.length;
      const group = slides[index].dataset.group;
      slides.forEach((s, k) => { s.hidden = k !== index; s.classList.toggle("is-active", k === index); });
      dots.forEach((d, k) => d.setAttribute("aria-current", String(k === index)));
      tabs.forEach((t) => {
        const on = t.dataset.tab === group;
        t.setAttribute("aria-selected", String(on));
        t.tabIndex = on ? 0 : -1;
        if (on) panel.setAttribute("aria-labelledby", t.id);
      });
    }
    let locked = false;
    function stop(manual) { clearInterval(timer); timer = null; if (manual === true) locked = true; }
    function play() {
      if (calm || timer || locked) return;
      timer = setInterval(() => go(index + 1), 6000);
    }

    tabs.forEach((t, k) => {
      t.addEventListener("click", () => { go(slides.findIndex((s) => s.dataset.group === t.dataset.tab)); stop(true); });
      t.addEventListener("keydown", (e) => {
        if (e.key !== "ArrowRight" && e.key !== "ArrowLeft") return;
        const next = tabs[(k + (e.key === "ArrowRight" ? 1 : -1) + tabs.length) % tabs.length];
        next.focus(); next.click();
      });
    });
    showcase.querySelector("[data-prev]").addEventListener("click", () => { go(index - 1); stop(true); });
    showcase.querySelector("[data-next]").addEventListener("click", () => { go(index + 1); stop(true); });

    // 화면에 보일 때만 자동 넘김, 마우스·포커스가 올라가면 멈춤
    const slider = showcase.querySelector(".slider");
    let hovering = false;
    slider.addEventListener("mouseenter", () => { hovering = true; stop(); });
    slider.addEventListener("mouseleave", () => { hovering = false; play(); });
    slider.addEventListener("focusin", stop);
    if ("IntersectionObserver" in window) {
      new IntersectionObserver(([e]) => { if (e.isIntersecting && !hovering) play(); else stop(); }, { threshold: 0.3 }).observe(slider);
    }
    go(0);
  }
})();
