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
