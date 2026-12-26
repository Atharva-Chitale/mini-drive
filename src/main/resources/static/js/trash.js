import { showAccount } from "./account.js";
import { send } from "./api.js";
import { makeBadge } from "./badge.js";
import { formatDate, formatSize } from "./format.js";

const message = document.getElementById("message");
const list = document.getElementById("files");

async function showTrash() {
  const response = await fetch("/api/trash");
  if (!response.ok) {
    message.textContent = "Could not open the trash. Please reload the page.";
    return;
  }
  const files = await response.json();
  list.replaceChildren(...files.map(makeRow));
  list.hidden = files.length === 0;
  document.getElementById("empty").hidden = files.length > 0;
}

function makeRow(file) {
  const name = document.createElement("strong");
  name.textContent = file.name;
  const details = document.createElement("span");
  const versions = file.versions === 1 ? "1 version" : file.versions + " versions";
  details.textContent = `Deleted ${formatDate(file.trashedAt)}, ${versions}, ${formatSize(file.sizeBytes)}`;
  const main = document.createElement("div");
  main.className = "main";
  main.append(name, details);

  const row = document.createElement("li");
  row.append(
    makeBadge(file.name),
    main,
    makeButton("Restore", "soft small", () => restore(file)),
    makeButton("Delete forever", "danger small", () => deleteForever(file)),
  );
  return row;
}

function makeButton(text, className, onClick) {
  const button = document.createElement("button");
  button.className = className;
  button.textContent = text;
  button.addEventListener("click", onClick);
  return button;
}

async function restore(file) {
  const response = await send("POST", `/api/trash/${file.id}/restore`);
  if (response.ok) {
    message.textContent = `${file.name} is back in My files.`;
  } else if (response.status === 409) {
    message.textContent = `You already have a file called ${file.name} in that place. Move that one to the trash first.`;
  } else {
    message.textContent = "Could not restore it. Please try again.";
  }
  await showTrash();
}

async function deleteForever(file) {
  if (!confirm(`Delete ${file.name} and all its versions forever? This can't be undone.`)) {
    return;
  }
  const response = await send("DELETE", "/api/trash/" + file.id);
  message.textContent = response.ok
    ? `${file.name} was deleted forever.`
    : "Could not delete it. Please try again.";
  await showTrash();
}

await showAccount();
await showTrash();
