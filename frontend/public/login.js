(() => {
  const form = document.getElementById("login");
  const error = document.getElementById("error");
  const button = document.getElementById("submit");
  const show = (text) => { error.textContent = text; error.classList.toggle("on", !!text); };
  const enter = () => location.replace("/");

  // already signed in, or no login on this server: straight to the playground
  fetch("/api/playground/session", { credentials: "same-origin" })
    .then((r) => { if (r.ok) enter(); })
    .catch(() => {});

  form.addEventListener("submit", async (e) => {
    e.preventDefault();
    const username = document.getElementById("username").value.trim();
    const password = document.getElementById("password").value;
    if (!username || !password) { show("Enter the user and the password."); return; }
    button.disabled = true; button.textContent = "Signing in…"; show("");
    try {
      const r = await fetch("/api/playground/login", {
        method: "POST",
        credentials: "same-origin",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ username, password }),
      });
      if (r.ok) { enter(); return; }
      let message = "";
      try { message = (await r.json()).error.message; } catch (_) { /* not JSON */ }
      show(message || `The server answered HTTP ${r.status}. Is the backend running?`);
      document.getElementById("password").select();
    } catch (_) {
      show("The server could not be reached. Is it running?");
    } finally {
      button.disabled = false; button.textContent = "Sign in";
    }
  });
})();
