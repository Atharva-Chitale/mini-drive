import { login } from "./api.js";

const form = document.getElementById("login-form");
const error = document.getElementById("error");

form.addEventListener("submit", async (event) => {
  event.preventDefault();
  error.textContent = "";

  const response = await login(form.email.value, form.password.value);
  if (response.ok) {
    location.href = "/files.html";
  } else if (response.status === 401) {
    error.textContent = "Wrong email or password.";
  } else {
    error.textContent = "Something went wrong. Please try again.";
  }
});
