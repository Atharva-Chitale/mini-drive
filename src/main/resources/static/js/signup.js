import { login, sendJson } from "./api.js";

const form = document.getElementById("signup-form");
const error = document.getElementById("error");

form.addEventListener("submit", async (event) => {
  event.preventDefault();
  error.textContent = "";

  const email = form.email.value;
  const password = form.password.value;

  const response = await sendJson("POST", "/api/signup", { email, password });
  if (response.ok) {
    await login(email, password);
    location.href = "/files.html";
  } else if (response.status === 409) {
    error.textContent = "This email already has an account.";
  } else if (response.status === 400) {
    error.textContent = "Please check the email, and use a password of 8 to 72 characters.";
  } else if (response.status === 429) {
    error.textContent = "Too many new accounts from your network. Please try again in an hour.";
  } else {
    error.textContent = "Something went wrong. Please try again.";
  }
});
