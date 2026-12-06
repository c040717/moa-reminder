const screenDialog = document.querySelector(".screen-dialog");

if (typeof screenDialog.showModal === "function") {
  const title = screenDialog.querySelector("#screen-dialog-title");
  const description = screenDialog.querySelector("#screen-dialog-description");
  const image = screenDialog.querySelector(".screen-dialog-image");

  document.querySelectorAll("[data-mockup]").forEach((link) => {
    link.addEventListener("click", (event) => {
      if (event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
      event.preventDefault();

      const sample = link.querySelector("img");
      const caption = link.nextElementSibling;
      title.textContent = caption.firstElementChild.textContent;
      description.textContent = caption.querySelector("p").textContent;
      image.src = sample.src;
      image.alt = sample.alt;
      image.width = sample.width;
      image.height = sample.height;
      screenDialog.showModal();
    });
  });
}

if (location.hostname === "team-reminder-95157.web.app") {
  const siteEndpoint = "https://hmsgclgjmbtwsuruqakt.supabase.co/functions/v1/site";
  let visitor = "anon";
  try {
    visitor = localStorage.getItem("moa-visitor") || crypto.randomUUID();
    localStorage.setItem("moa-visitor", visitor);
  } catch {
    visitor = "anon";
  }

  fetch(siteEndpoint, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ action: "visit", visitor, page: "download-c", ref: document.referrer }),
    keepalive: true,
  }).catch(() => {});

  document.querySelectorAll("[data-android-download]").forEach((link) => {
    const target = new URL(link.href);
    target.searchParams.set("v", visitor);
    link.href = target.href;
  });
}

// ───────── 모션: 움직임 줄이기 설정이면 화면 바뀜 자동 재생·스크롤 등장·기울기를 모두 끈다 ─────────
(() => {
  const calm = matchMedia("(prefers-reduced-motion: reduce)").matches;
  const finePointer = matchMedia("(hover: hover) and (pointer: fine)").matches;

  // 헤더: 스크롤하면 그림자
  const header = document.querySelector(".site-header");
  const onScroll = () => header.classList.toggle("scrolled", scrollY > 8);
  addEventListener("scroll", onScroll, { passive: true });
  onScroll();

  // 화면 주제 버튼: 지금 보고 있는 장 표시
  const chapterLinks = [...document.querySelectorAll(".chapter-nav a")];
  const chapterObserver = new IntersectionObserver((entries) => {
    entries.forEach((e) => {
      if (!e.isIntersecting) return;
      chapterLinks.forEach((a) => a.classList.toggle("on", a.hash === "#" + e.target.id));
    });
  }, { rootMargin: "-45% 0px -50% 0px" });
  chapterLinks.forEach((a) => { const s = document.querySelector(a.hash); if (s) chapterObserver.observe(s); });

  // 첫 화면 가운데 폰: 홈 → 팀 공지 → LMS 마감 → 채팅 차례로 보여 주기
  const phone = document.querySelector(".phone-center");
  const art = document.querySelector(".hero-art");
  if (phone && art) {
    const slides = [
      ["img/moa-ui/home.png", "오늘·내일 마감을 먼저"],
      ["img/moa-ui/team-notice.png", "팀원 4명 중 3명 완료"],
      ["img/moa-ui/lms-home.png", "LMS 과제 마감 자동 정리"],
      ["img/moa-ui/chat.png", "그룹 채팅과 파일 공유"],
    ];
    const base = phone.querySelector("img");
    const imgs = slides.map(([src], i) => {
      if (i === 0) return base;
      const img = new Image(412, 892);
      img.src = src; img.alt = ""; img.className = "cycle"; img.decoding = "async"; img.loading = "lazy";
      phone.append(img);
      return img;
    });
    const caption = document.createElement("p");
    caption.className = "hero-caption"; caption.setAttribute("aria-live", "polite");
    const dots = document.createElement("div");
    dots.className = "hero-dots";
    slides.forEach(([, label], i) => {
      const b = document.createElement("button");
      b.type = "button"; b.setAttribute("aria-label", label);
      b.addEventListener("click", () => { show(i); restart(); });
      dots.append(b);
    });
    art.append(caption, dots);
    let cur = 0, timer = null;
    function show(i) {
      cur = i;
      imgs.forEach((img, k) => { if (k) img.classList.toggle("show", k === i); });
      [...dots.children].forEach((b, k) => b.classList.toggle("on", k === i));
      caption.textContent = slides[i][1];
    }
    function restart() {
      clearInterval(timer);
      if (!calm) timer = setInterval(() => { if (!document.hidden) show((cur + 1) % slides.length); }, 3200);
    }
    show(0); restart();

    // 마우스를 따라 폰이 살짝 움직임 (깊이감)
    if (!calm && finePointer) {
      const hero = document.querySelector(".hero");
      let tx = 0, ty = 0, x = 0, y = 0, raf = 0;
      const tick = () => {
        x += (tx - x) * 0.08; y += (ty - y) * 0.08;
        art.style.setProperty("--px", x.toFixed(3)); art.style.setProperty("--py", y.toFixed(3));
        raf = Math.abs(tx - x) + Math.abs(ty - y) > 0.002 ? requestAnimationFrame(tick) : 0;
      };
      hero.addEventListener("pointermove", (e) => {
        const r = hero.getBoundingClientRect();
        tx = ((e.clientX - r.left) / r.width - 0.5) * 2; ty = ((e.clientY - r.top) / r.height - 0.5) * 2;
        if (!raf) raf = requestAnimationFrame(tick);
      });
      hero.addEventListener("pointerleave", () => { tx = 0; ty = 0; if (!raf) raf = requestAnimationFrame(tick); });
    }
  }

  if (calm) return;

  // 스크롤 등장: 지금 화면 아래에 있는 것만 숨겼다가 보일 때 나타나게 (처음 보이는 부분은 그대로)
  const targets = document.querySelectorAll(
    ".section-intro, .chapter-intro, .chapter-nav, .screen, .platform, .release > *, .mode-screen figcaption"
  );
  const io = new IntersectionObserver((entries) => {
    entries.forEach((e) => { if (e.isIntersecting) { e.target.classList.add("in"); io.unobserve(e.target); } });
  }, { rootMargin: "0px 0px -8% 0px", threshold: 0.12 });
  targets.forEach((el) => {
    if (el.getBoundingClientRect().top < innerHeight) return;
    const siblings = [...el.parentElement.children].filter((c) => c.matches(".screen, .platform, .release > *"));
    const i = siblings.indexOf(el);
    if (i > 0 && innerWidth > 576) el.style.setProperty("--delay", i * 0.12 + "s");
    el.classList.add("reveal");
    io.observe(el);
  });

  // 폰 화면 카드: 마우스 위치에 따라 3D로 기울기
  if (finePointer) {
    document.querySelectorAll(".screen-device").forEach((d) => {
      d.addEventListener("pointermove", (e) => {
        const r = d.getBoundingClientRect();
        const rx = ((e.clientY - r.top) / r.height - 0.5) * -10, ry = ((e.clientX - r.left) / r.width - 0.5) * 12;
        d.classList.add("tilt");
        d.style.transform = `perspective(900px) translateY(-.35rem) rotateX(${rx.toFixed(2)}deg) rotateY(${ry.toFixed(2)}deg)`;
      });
      d.addEventListener("pointerleave", () => { d.classList.remove("tilt"); d.style.transform = ""; });
    });
  }
})();
