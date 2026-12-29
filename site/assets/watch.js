const player = document.querySelector("#video");
const start = new URLSearchParams(window.location.search).get("t");
if (start && /^\d+$/.test(start)) {
  const seek = () => { player.currentTime = Math.min(Number(start), player.duration); };
  if (player.readyState >= 1) seek();
  else player.addEventListener("loadedmetadata", seek, { once: true });
}

document.querySelectorAll(".watch-chapters a").forEach((chapter) => {
  chapter.addEventListener("click", (event) => {
    if (event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
    event.preventDefault();
    player.currentTime = Number(chapter.dataset.start);
    window.history.replaceState(null, "", chapter.href);
    player.scrollIntoView({ block: "nearest" });
    player.play().catch(() => {});
  });
});
