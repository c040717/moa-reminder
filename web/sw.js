// 앱 껍데기(화면 파일)만 저장해 두어 다음에 더 빨리 열리게 한다.
// 일정·채팅 데이터는 Firebase가 따로 관리하므로 여기서 건드리지 않는다.
const CACHE = "moa-v44";
const SHELL = ["./", "index.html", "styles.css", "app.js", "routine.js", "config.js", "moa.png", "icon-192.png", "icon-512.png", "icon-maskable-512.png", "manifest.webmanifest"];

self.addEventListener("install", (e) => {
  e.waitUntil(caches.open(CACHE).then((c) => c.addAll(SHELL)).then(() => self.skipWaiting()));
});

self.addEventListener("activate", (e) => {
  e.waitUntil(
    caches.keys().then((keys) => Promise.all(keys.filter((k) => k !== CACHE).map((k) => caches.delete(k))))
      .then(() => self.clients.claim()),
  );
});

// 웹 푸시: 앱이 꺼져 있어도 서버(push 함수)가 보낸 알림을 띄운다
self.addEventListener("push", (e) => {
  let d = {};
  try { d = e.data ? e.data.json() : {}; } catch { d = { title: "모아", body: e.data?.text() || "" }; }
  e.waitUntil(self.registration.showNotification(d.title || "모아", {
    body: d.body || "", icon: "icon-192.png", badge: "icon-192.png", tag: d.tag, data: { tab: d.tab || "list" },
  }));
});

// 알림을 누르면 모아를 열고 해당 탭(채팅·목록)으로
self.addEventListener("notificationclick", (e) => {
  e.notification.close();
  const url = new URL(`./?tab=${e.notification.data?.tab || "list"}`, self.registration.scope).href;
  e.waitUntil((async () => {
    const wins = await self.clients.matchAll({ type: "window", includeUncontrolled: true });
    for (const w of wins) { if ("focus" in w) { await w.navigate(url).catch(() => {}); return w.focus(); } }
    return self.clients.openWindow(url);
  })());
});

// 같은 사이트의 화면 파일: 인터넷에서 새로 받고, 안 되면 저장해 둔 것을 쓴다
self.addEventListener("fetch", (e) => {
  const url = new URL(e.request.url);
  if (e.request.method !== "GET" || url.origin !== location.origin || url.pathname === "/connect") return; // AI 연결 요청 주소는 저장하지 않는다
  e.respondWith(
    fetch(e.request).then((res) => {
      const copy = res.clone();
      caches.open(CACHE).then((c) => c.put(e.request, copy));
      return res;
    }).catch(() => caches.match(e.request)),
  );
});
