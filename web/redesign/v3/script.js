// 모아 다운로드 페이지 v3
document.documentElement.classList.add("js");

const calm = matchMedia("(prefers-reduced-motion: reduce)").matches;

// 헤더: 스크롤하면 그림자
(() => {
  const header = document.querySelector(".site-header");
  const onScroll = () => header.classList.toggle("scrolled", scrollY > 8);
  addEventListener("scroll", onScroll, { passive: true });
  onScroll();
})();

// 히어로 폰: 화면 3장을 차례로 바꿔 보여 준다
(() => {
  const imgs = [...document.querySelectorAll("[data-crossfade] img")];
  if (calm || imgs.length < 2) return;
  let i = 0;
  setInterval(() => {
    if (document.hidden) return;
    imgs[i].classList.remove("is-on");
    i = (i + 1) % imgs.length;
    imgs[i].classList.add("is-on");
  }, 3800);
})();

// 스크롤 등장
(() => {
  const items = document.querySelectorAll(".reveal");
  if (calm || !("IntersectionObserver" in window)) {
    items.forEach((el) => el.classList.add("in"));
    return;
  }
  const io = new IntersectionObserver((entries) => {
    entries.forEach((e) => {
      if (!e.isIntersecting) return;
      e.target.classList.add("in");
      io.unobserve(e.target);
    });
  }, { rootMargin: "0px 0px -10% 0px", threshold: 0.12 });
  items.forEach((el) => io.observe(el));
})();

// 화면 캐러셀: 가운데 화면을 크게, 양옆은 작고 흐리게
(() => {
  const stage = document.querySelector("[data-stage]");
  if (!stage) return;
  const slides = [...stage.querySelectorAll(".shot")];
  const n = slides.length;
  const dotsBox = document.querySelector("[data-dots]");
  const sub = document.querySelector(".screens-sub");
  const subTitle = document.querySelector("[data-sub-title]");
  const subDesc = document.querySelector("[data-sub-desc]");
  let active = 0;

  const dots = slides.map((s, i) => {
    const b = document.createElement("button");
    b.type = "button";
    b.setAttribute("aria-label", `${i + 1}번째 화면: ${s.dataset.name}`);
    b.addEventListener("click", () => go(i));
    dotsBox.appendChild(b);
    return b;
  });

  function render() {
    slides.forEach((s, i) => {
      let off = (i - active + n) % n;
      if (off > n / 2) off -= n;
      const d = Math.abs(off);
      const style = s.style;
      style.setProperty("--off", off);
      style.setProperty("--sc", d === 0 ? 1 : d === 1 ? 0.74 : 0.6);
      style.setProperty("--op", d === 0 ? 1 : d === 1 ? 0.5 : d === 2 ? 0.18 : 0);
      style.setProperty("--z", 10 - d);
      s.classList.toggle("is-active", d === 0);
      s.setAttribute("aria-hidden", d === 0 ? "false" : "true");
      s.style.pointerEvents = d <= 1 ? "auto" : "none";
    });
    dots.forEach((b, i) => b.setAttribute("aria-current", i === active ? "true" : "false"));
    const s = slides[active];
    subTitle.textContent = s.dataset.name;
    subDesc.textContent = s.dataset.desc;
    sub.classList.remove("swap");
    void sub.offsetWidth; // 애니메이션 다시 시작
    sub.classList.add("swap");
  }

  function go(i) {
    active = (i + n) % n;
    render();
  }

  document.querySelector("[data-prev]").addEventListener("click", () => go(active - 1));
  document.querySelector("[data-next]").addEventListener("click", () => go(active + 1));

  slides.forEach((s, i) => s.addEventListener("click", () => { if (i !== active) go(i); }));

  stage.addEventListener("keydown", (e) => {
    if (e.key === "ArrowLeft") { e.preventDefault(); go(active - 1); }
    else if (e.key === "ArrowRight") { e.preventDefault(); go(active + 1); }
    else if (e.key === "Home") { e.preventDefault(); go(0); }
    else if (e.key === "End") { e.preventDefault(); go(n - 1); }
  });

  // 밀어서 넘기기
  let startX = null, startY = 0, moved = false;
  stage.addEventListener("pointerdown", (e) => { startX = e.clientX; startY = e.clientY; moved = false; });
  stage.addEventListener("pointerup", (e) => {
    if (startX === null) return;
    const dx = e.clientX - startX, dy = e.clientY - startY;
    startX = null;
    if (Math.abs(dx) > 40 && Math.abs(dx) > Math.abs(dy)) {
      moved = true;
      go(active + (dx < 0 ? 1 : -1));
    }
  });
  stage.addEventListener("pointercancel", () => { startX = null; });
  // 밀어서 넘긴 직후의 click은 무시
  stage.addEventListener("click", (e) => { if (moved) { e.stopPropagation(); moved = false; } }, true);
  stage.addEventListener("dragstart", (e) => e.preventDefault());

  render();
})();
