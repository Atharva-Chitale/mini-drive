import { login, send } from "./api.js";

const button = document.getElementById("try-demo");
const error = document.getElementById("error");

button.addEventListener("click", async () => {
  button.disabled = true;
  error.textContent = "";

  const response = await send("POST", "/api/demo");
  if (response.ok) {
    const account = await response.json();
    await login(account.email, account.password);
    location.href = "/upload.html";
    return;
  }

  error.textContent =
    response.status === 429
      ? "Too many demo accounts from your network. Please try again in an hour."
      : "Something went wrong. Please try again.";
  button.disabled = false;
});
