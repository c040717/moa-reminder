(() => {
  const calm = matchMedia("(prefers-reduced-motion: reduce)").matches;

  // 헤더 그림자
  const header = document.querySelector(".site-header");
  const onScroll = () => header.classList.toggle("scrolled", scrollY > 10);
  addEventListener("scroll", onScroll, { passive: true });
  onScroll();

  // 모바일 메뉴
  const menuBtn = document.querySelector(".menu-btn");
  const nav = document.getElementById("site-nav");
  const closeMenu = () => {
    nav.classList.remove("open");
    menuBtn.setAttribute("aria-expanded", "false");
    menuBtn.setAttribute("aria-label", "메뉴 열기");
  };
  menuBtn.addEventListener("click", () => {
    const open = !nav.classList.contains("open");
    nav.classList.toggle("open", open);
    menuBtn.setAttribute("aria-expanded", String(open));
    menuBtn.setAttribute("aria-label", open ? "메뉴 닫기" : "메뉴 열기");
  });
  nav.querySelectorAll("a").forEach((a) => a.addEventListener("click", closeMenu));
  addEventListener("keydown", (e) => { if (e.key === "Escape") closeMenu(); });

  // 메뉴: 지금 보고 있는 구역 표시
  const spyLinks = [...document.querySelectorAll("[data-spy]")];
  // 화면 가운데 띠에 걸친 장만 표시 (위쪽 히어로나 맨 아래에서는 모두 끔)
  const inView = new Set();
  const spy = new IntersectionObserver((entries) => {
    entries.forEach((e) => { if (e.isIntersecting) inView.add(e.target.id); else inView.delete(e.target.id); });
    const cur = [...inView].pop();
    spyLinks.forEach((a) => a.classList.toggle("on", cur !== undefined && a.hash === "#" + cur));
  }, { rootMargin: "-40% 0px -55% 0px" });
  spyLinks.forEach((a) => { const s = document.querySelector(a.hash); if (s) spy.observe(s); });

  // 스크롤 등장 (단계 카드 부채꼴, 마스코트 얼굴 떠오르기 포함)
  const targets = document.querySelectorAll(".reveal, [data-fan], .bigblue-face");
  if (calm || !("IntersectionObserver" in window)) {
    targets.forEach((el) => el.classList.add("in"));
  } else {
    const io = new IntersectionObserver((entries) => {
      entries.forEach((e) => {
        if (e.isIntersecting) { e.target.classList.add("in"); io.unobserve(e.target); }
      });
    }, { threshold: 0.18, rootMargin: "0px 0px -6% 0px" });
    targets.forEach((el) => io.observe(el));
  }

  // 앱 화면 캐러셀
  const track = document.querySelector(".car-track");
  document.querySelectorAll("[data-car]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const item = track.querySelector(".car-item");
      const gap = parseFloat(getComputedStyle(track).columnGap) || 24;
      const step = (item.getBoundingClientRect().width + gap) * Number(btn.dataset.car);
      const max = track.scrollWidth - track.clientWidth;
      if (step > 0 && track.scrollLeft >= max - 4) track.scrollTo({ left: 0 });
      else if (step < 0 && track.scrollLeft <= 4) track.scrollTo({ left: max });
      else track.scrollBy({ left: step });
    });
  });

  // 기능 탭
  const feats = {
    chat: {
      img: "../../img/moa-ui/chat.png",
      h: "그룹마다 <span class=\"tx-hl\">공지와 채팅</span>이 따로 있어요.",
      p1: "팀플, 동아리, 알바 그룹마다 채팅방이 있어요. 팀원과 이야기를 나누고 참고 사진이나 파일을 바로 보내세요.",
      p2: "주고받은 사진, 파일, 링크는 <span class=\"tx-hl\">채팅방 서랍</span>에서 종류별로 다시 찾을 수 있어요.",
    },
    lms: {
      img: "../../img/moa-ui/lms-home.png",
      h: "<span class=\"tx-hl\">LMS 과제·강의 마감</span>을 내 목록에서.",
      p1: "지원되는 학교 LMS를 연결하면 과제와 강의 영상 마감이 과목명과 함께 표시돼요.",
      p2: "가져온 일정은 <span class=\"tx-hl\">나만 볼 수 있어요.</span> 팀원에게 공유되지 않아요.",
    },
    act: {
      img: "../../img/moa-ui/activities.png",
      h: "관심 있는 <span class=\"tx-hl\">대외활동 공고</span>를 찾아보세요.",
      p1: "공모전, 서포터즈 등 관심 분야별로 모집 공고와 남은 기간을 살펴볼 수 있어요.",
      p2: "참여하고 싶은 활동을 골라 <span class=\"tx-hl\">마감일을 내 일정에</span> 추가해 두세요.",
    },
    dark: {
      img: "../../img/moa-ui/home-dark.png",
      h: "<span class=\"tx-hl\">다크 모드</span>도 지원해요.",
      p1: "모아의 그룹 → 설정 → 화면 모드에서 라이트나 다크를 고를 수 있어요.",
      p2: "<span class=\"tx-hl\">기기 설정에 따라</span> 자동으로 바뀌게 할 수도 있어요.",
    },
  };
  const tabs = [...document.querySelectorAll(".feat-tab")];
  const panel = document.getElementById("feat-panel");
  const featImg = document.getElementById("feat-img");
  const copy = panel.querySelector(".feat-copy");
  // 미리 불러 두기
  Object.values(feats).forEach((f) => { const i = new Image(); i.src = f.img; });

  const select = (tab, focus) => {
    const f = feats[tab.dataset.feat];
    tabs.forEach((t) => {
      const on = t === tab;
      t.setAttribute("aria-selected", String(on));
      t.tabIndex = on ? 0 : -1;
    });
    panel.setAttribute("aria-labelledby", tab.id);
    if (focus) tab.focus();
    const apply = () => {
      featImg.src = f.img;
      copy.querySelector("#feat-h").innerHTML = f.h;
      copy.querySelector("#feat-p1").textContent = f.p1;
      copy.querySelector("#feat-p2").innerHTML = f.p2;
      featImg.classList.remove("swap");
      copy.classList.remove("swap");
    };
    if (calm) { apply(); return; }
    featImg.classList.add("swap");
    copy.classList.add("swap");
    setTimeout(apply, 280);
  };
  tabs.forEach((tab, i) => {
    tab.addEventListener("click", () => { if (tab.getAttribute("aria-selected") !== "true") select(tab); });
    tab.addEventListener("keydown", (e) => {
      let n = null;
      if (e.key === "ArrowDown" || e.key === "ArrowRight") n = (i + 1) % tabs.length;
      if (e.key === "ArrowUp" || e.key === "ArrowLeft") n = (i - 1 + tabs.length) % tabs.length;
      if (e.key === "Home") n = 0;
      if (e.key === "End") n = tabs.length - 1;
      if (n !== null) { e.preventDefault(); select(tabs[n], true); }
    });
  });

  // 배포 주소에서만: 방문 기록과 다운로드 링크 표시(기존 페이지와 같은 방식)
  if (location.hostname === "team-reminder-95157.web.app") {
    const siteEndpoint = "https://hmsgclgjmbtwsuruqakt.supabase.co/functions/v1/site";
    let visitor = "anon";
    try {
      visitor = localStorage.getItem("moa-visitor") || crypto.randomUUID();
      localStorage.setItem("moa-visitor", visitor);
    } catch { visitor = "anon"; }
    fetch(siteEndpoint, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ action: "visit", visitor, page: "redesign-v1", ref: document.referrer }),
      keepalive: true,
    }).catch(() => {});
    document.querySelectorAll("[data-android-download]").forEach((link) => {
      const target = new URL(link.href);
      target.searchParams.set("v", visitor);
      link.href = target.href;
    });
  }
})();

// 방문 기록과 안드로이드 다운로드 링크의 방문자 표시 (실제 사이트에서만)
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
    body: JSON.stringify({ action: "visit", visitor, page: "download-d", ref: document.referrer }),
    keepalive: true,
  }).catch(() => {});

  document.querySelectorAll("[data-android-download]").forEach((link) => {
    const target = new URL(link.href);
    target.searchParams.set("v", visitor);
    link.href = target.href;
  });
}
