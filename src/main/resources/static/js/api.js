function readCookie(name) {
  for (const cookie of document.cookie.split("; ")) {
    if (cookie.startsWith(name + "=")) {
      return cookie.slice(name.length + 1);
    }
  }
  return null;
}

// Every request that changes something must carry the CSRF token.
export async function send(method, url, body, headers = {}) {
  if (!readCookie("XSRF-TOKEN")) {
    await fetch("/api/csrf");
  }
  headers["X-XSRF-TOKEN"] = readCookie("XSRF-TOKEN");
  return fetch(url, { method, headers, body });
}

export function sendJson(method, url, data) {
  return send(method, url, JSON.stringify(data), { "Content-Type": "application/json" });
}

// The server sends a short code with some errors, like "STORAGE_FULL".
export async function readErrorCode(response) {
  try {
    const answer = await response.json();
    return String(answer.error);
  } catch {
    return "HTTP " + response.status;
  }
}

export function login(email, password) {
  return send("POST", "/api/login", new URLSearchParams({ email, password }));
}
