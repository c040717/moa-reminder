(() => {
  "use strict";
  const root = document.documentElement;
  root.classList.add("js");
  const reduce = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
  const UI = "../../img/moa-ui/";
  const PH = "../assets/";

  /* Header: scrolled state + mobile menu + floating chip */
  const header = document.querySelector(".header");
  const chip = document.querySelector(".float-chip");
  const hero = document.querySelector(".hero");
  const final = document.querySelector(".final");
  const onScroll = () => {
    header.classList.toggle("is-scrolled", window.scrollY > 8);
    if (chip && hero) {
      const heroBottom = hero.getBoundingClientRect().bottom;
      const finalTop = final ? final.getBoundingClientRect().top : Infinity;
      chip.classList.toggle("is-hidden", heroBottom > window.innerHeight * 0.6 || finalTop < window.innerHeight * 0.8);
    }
  };
  window.addEventListener("scroll", onScroll, { passive: true });
  onScroll();

  const toggle = document.querySelector(".menu-toggle");
  const menu = document.getElementById("menu");
  if (toggle && menu) {
    const setOpen = (open) => {
      toggle.setAttribute("aria-expanded", String(open));
      toggle.querySelector(".sr-only").textContent = open ? "메뉴 닫기" : "메뉴 열기";
      menu.classList.toggle("is-open", open);
    };
    toggle.addEventListener("click", () => setOpen(toggle.getAttribute("aria-expanded") !== "true"));
    menu.addEventListener("click", (e) => { if (e.target.closest("a")) setOpen(false); });
    document.addEventListener("keydown", (e) => { if (e.key === "Escape") setOpen(false); });
  }

  /* Reveal on scroll */
  const reveals = document.querySelectorAll(".reveal");
  if (reduce || !("IntersectionObserver" in window)) {
    reveals.forEach((el) => el.classList.add("is-in"));
  } else {
    const io = new IntersectionObserver((entries) => {
      entries.forEach((entry) => {
        if (entry.isIntersecting) {
          entry.target.classList.add("is-in");
          io.unobserve(entry.target);
        }
      });
    }, { rootMargin: "0px 0px -8% 0px", threshold: 0.08 });
    reveals.forEach((el, i) => {
      el.style.transitionDelay = (el.parentElement && el.parentElement.querySelectorAll(":scope > .reveal").length > 1)
        ? `${Array.prototype.indexOf.call(el.parentElement.querySelectorAll(":scope > .reveal"), el) * 80}ms` : "0ms";
      io.observe(el);
    });
  }

  /* Clone pill tracks for seamless loop */
  document.querySelectorAll(".pill-track").forEach((track) => {
    Array.from(track.children).forEach((item) => {
      const clone = item.cloneNode(true);
      clone.setAttribute("aria-hidden", "true");
      clone.setAttribute("data-clone", "");
      clone.querySelectorAll("img").forEach((img) => { img.alt = ""; });
      track.appendChild(clone);
    });
  });

  /* Search demo */
  const queries = [
    {
      q: "팀플 발표 자료",
      chips: ["이번 주 마감", "팀 공지", "팀원 확인", "채팅 서랍", "발표 준비"],
      tiles: [
        [UI + "team-notice.png", "50% 10%", 1], [PH + "photo-team-cafe.jpg", "50% 50%", 0],
        [UI + "chat-files.png", "50% 20%", 1], [UI + "chat.png", "50% 40%", 1],
        [PH + "photo-hands-phone.jpg", "50% 50%", 0], [UI + "team-notice.png", "50% 55%", 1],
        [UI + "home.png", "50% 15%", 1], [PH + "photo-desk.jpg", "50% 50%", 0],
        [UI + "calendar.png", "50% 20%", 1], [UI + "add-task.png", "50% 30%", 1]
      ]
    },
    {
      q: "이번 주 과제 마감",
      chips: ["LMS 과제", "강의 영상", "오늘·내일", "월간 달력", "알림"],
      tiles: [
        [UI + "lms-home.png", "50% 40%", 1], [PH + "photo-library.jpg", "50% 40%", 0],
        [UI + "calendar.png", "50% 10%", 1], [UI + "home.png", "50% 45%", 1],
        [PH + "photo-desk.jpg", "50% 50%", 0], [UI + "lms-home.png", "50% 70%", 1],
        [UI + "add-task.png", "50% 15%", 1], [PH + "photo-campus-phone.jpg", "50% 50%", 0],
        [UI + "home-dark.png", "50% 30%", 1], [UI + "calendar.png", "50% 70%", 1]
      ]
    },
    {
      q: "대외활동 공모전",
      chips: ["대외활동", "관심 분야", "모집 마감", "내 일정에 추가", "서포터즈"],
      tiles: [
        [UI + "activities.png", "50% 15%", 1], [PH + "photo-campus-phone.jpg", "50% 50%", 0],
        [UI + "activity-add.png", "50% 30%", 1], [UI + "activities.png", "50% 60%", 1],
        [PH + "photo-hands-phone.jpg", "50% 50%", 0], [UI + "activity-add.png", "50% 75%", 1],
        [UI + "home.png", "50% 60%", 1], [PH + "photo-team-cafe.jpg", "50% 50%", 0],
        [UI + "calendar.png", "50% 40%", 1], [UI + "activities.png", "50% 90%", 1]
      ]
    }
  ];
  const heights = [["h1", "h4"], ["h2", "h3"], ["h3", "h2"], ["h4", "h1"], ["h1", "h4"]];
  const masonry = document.querySelector("[data-masonry]");
  const typed = document.querySelector("[data-typed]");
  const chipList = document.querySelector("[data-chips]");
  let tileEls = [];

  if (masonry) {
    for (let c = 0; c < 5; c += 1) {
      const col = document.createElement("div");
      col.className = "m-col";
      for (let r = 0; r < 2; r += 1) {
        const tile = document.createElement("div");
        tile.className = "m-tile " + heights[c][r];
        const img = document.createElement("img");
        img.alt = "";
        img.loading = "lazy";
        img.decoding = "async";
        tile.appendChild(img);
        col.appendChild(tile);
        tileEls.push(tile);
      }
      masonry.appendChild(col);
    }
  }

  const paintTiles = (set, animate) => {
    tileEls.forEach((tile, i) => {
      const [src, pos, isApp] = set.tiles[i];
      const apply = () => {
        const img = tile.firstChild;
        img.src = src;
        img.style.objectPosition = pos;
        tile.classList.toggle("app", Boolean(isApp));
        tile.classList.remove("is-swap");
      };
      if (!animate) { apply(); return; }
      setTimeout(() => {
        tile.classList.add("is-swap");
        setTimeout(apply, 420);
      }, i * 60);
    });
  };
  const paintChips = (set) => {
    chipList.innerHTML = "";
    set.chips.forEach((t) => {
      const li = document.createElement("li");
      li.textContent = t;
      chipList.appendChild(li);
    });
  };

  if (masonry && typed && chipList) {
    paintTiles(queries[0], false);
    if (!reduce) {
      let idx = 0;
      let running = false;
      let timer = null;
      const wait = (ms) => new Promise((res) => { timer = setTimeout(res, ms); });
      const finder = document.querySelector(".finder");
      let visible = false;
      const cycle = async () => {
        if (running) return;
        running = true;
        while (visible) {
          await wait(3200);
          if (!visible) break;
          const cur = queries[idx].q;
          for (let i = cur.length; i >= 0; i -= 1) { typed.textContent = cur.slice(0, i); await wait(45); }
          idx = (idx + 1) % queries.length;
          const next = queries[idx];
          chipList.innerHTML = "";
          await wait(250);
          for (let i = 1; i <= next.q.length; i += 1) { typed.textContent = next.q.slice(0, i); await wait(110); }
          paintChips(next);
          paintTiles(next, true);
        }
        running = false;
      };
      new IntersectionObserver((entries) => {
        visible = entries[0].isIntersecting;
        if (visible) cycle();
      }, { threshold: 0.25 }).observe(finder);
    }
  }

  /* Service tabs */
  const tabs = Array.from(document.querySelectorAll('[role="tab"]'));
  const stage = document.querySelector("[data-stage]");
  let current = 0;
  const showTab = (i, focus) => {
    current = (i + tabs.length) % tabs.length;
    tabs.forEach((tab, k) => {
      const on = k === current;
      tab.setAttribute("aria-selected", String(on));
      tab.tabIndex = on ? 0 : -1;
      document.getElementById(tab.getAttribute("aria-controls")).hidden = !on;
    });
    if (focus) tabs[current].focus();
    const panel = document.getElementById(tabs[current].getAttribute("aria-controls"));
    const shots = panel.querySelector("[data-shots]").getAttribute("data-shots").split(",");
    stage.innerHTML = "";
    stage.classList.toggle("n3", shots.length > 2);
    shots.forEach((s) => {
      const [src, alt] = s.split("|");
      const phone = document.createElement("div");
      phone.className = "phone";
      const img = document.createElement("img");
      img.src = src;
      img.alt = alt;
      img.width = 412;
      img.height = 892;
      img.decoding = "async";
      phone.appendChild(img);
      stage.appendChild(phone);
    });
  };
  if (tabs.length && stage) {
    tabs.forEach((tab, i) => {
      tab.addEventListener("click", () => showTab(i));
      tab.addEventListener("keydown", (e) => {
        if (e.key === "ArrowRight") { e.preventDefault(); showTab(current + 1, true); }
        if (e.key === "ArrowLeft") { e.preventDefault(); showTab(current - 1, true); }
        if (e.key === "Home") { e.preventDefault(); showTab(0, true); }
        if (e.key === "End") { e.preventDefault(); showTab(tabs.length - 1, true); }
      });
    });
    document.querySelector("[data-tab-prev]").addEventListener("click", () => showTab(current - 1));
    document.querySelector("[data-tab-next]").addEventListener("click", () => showTab(current + 1));
    showTab(0);
  }

  /* Case carousel */
  const track = document.querySelector("[data-case-track]");
  if (track) {
    const cards = Array.from(track.children);
    const count = document.querySelector("[data-case-count]");
    const viewport = track.parentElement;
    let ci = 0;
    const pad = (n) => String(n).padStart(2, "0");
    const layout = () => {
      const w = cards[0].offsetWidth;
      const gap = parseFloat(getComputedStyle(track).columnGap || getComputedStyle(track).gap) || 0;
      const offset = (viewport.clientWidth - w) / 2 - ci * (w + gap);
      track.style.transform = `translateX(${offset}px)`;
      cards.forEach((c, k) => {
        const on = k === ci;
        c.classList.toggle("is-active", on);
        c.setAttribute("aria-hidden", String(!on));
        if ("inert" in c) c.inert = !on;
      });
      count.textContent = `${pad(ci + 1)} / ${pad(cards.length)}`;
    };
    const go = (d) => { ci = (ci + d + cards.length) % cards.length; layout(); };
    document.querySelector("[data-case-prev]").addEventListener("click", () => go(-1));
    document.querySelector("[data-case-next]").addEventListener("click", () => go(1));
    let sx = null;
    viewport.addEventListener("touchstart", (e) => { sx = e.touches[0].clientX; }, { passive: true });
    viewport.addEventListener("touchend", (e) => {
      if (sx === null) return;
      const dx = e.changedTouches[0].clientX - sx;
      if (Math.abs(dx) > 40) go(dx < 0 ? 1 : -1);
      sx = null;
    });
    window.addEventListener("resize", layout);
    layout();
  }
})();
