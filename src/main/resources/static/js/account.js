import { send } from "./api.js";

// Shows the email in the menu. Sends a logged-out visitor to the login page.
export async function showAccount() {
  const response = await fetch("/api/me");
  if (response.status === 401) {
    location.href = "/login.html";
    return;
  }
  const user = await response.json();
  document.getElementById("email").textContent = user.email;
}

document.getElementById("logout").addEventListener("click", async () => {
  await send("POST", "/api/logout");
  location.href = "/login.html";
});
