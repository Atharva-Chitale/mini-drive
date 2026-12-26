import { showAccount } from "./account.js";
import { send } from "./api.js";
import { makeBadge } from "./badge.js";
import { formatDate, formatSize } from "./format.js";

const fileId = new URLSearchParams(location.search).get("id");
const message = document.getElementById("message");
const trash = document.getElementById("trash");
const list = document.getElementById("versions");

async function showFile() {
  const response = await fetch("/api/files/" + fileId);
  if (!response.ok) {
    message.textContent = "File not found.";
    return;
  }

  const file = await response.json();
  document.getElementById("name").textContent = file.name;
  list.replaceChildren(...file.versions.map((version) => makeRow(version, file)));
  list.hidden = false;
  trash.hidden = false;
}

function makeRow(version, file) {
  const isLatest = version.version === file.latestVersion;

  const title = document.createElement("strong");
  title.textContent = `Version ${version.version}` + (isLatest ? " (latest)" : "");
  const details = document.createElement("span");
  details.textContent = `${formatDate(version.createdAt)}, ${formatSize(version.sizeBytes)}`;
  const main = document.createElement("div");
  main.className = "main";
  main.append(title, details);

  const row = document.createElement("li");
  row.append(makeBadge(file.name), main);

  if (!isLatest) {
    const button = document.createElement("button");
    button.className = "soft small";
    button.textContent = "Restore";
    button.addEventListener("click", () => restore(version.version, button));
    row.append(button);
  }

  const download = document.createElement("a");
  download.className = "button small";
  download.href = `/api/files/${fileId}/versions/${version.version}/download`;
  download.textContent = "Download";
  row.append(download);
  return row;
}

async function restore(version, button) {
  button.disabled = true;
  const response = await send("POST", `/api/files/${fileId}/versions/${version}/restore`);
  if (response.ok) {
    const saved = await response.json();
    message.textContent = `Version ${version} is back. The latest version is now ${saved.version}.`;
    await showFile();
  } else {
    message.textContent = "Could not restore. Please try again.";
    button.disabled = false;
  }
}

trash.addEventListener("click", async () => {
  if (!confirm("Move this file to the trash? You cannot get it back from this website yet.")) {
    return;
  }
  const response = await send("DELETE", "/api/files/" + fileId);
  if (response.ok) {
    location.href = "/files.html";
  } else {
    message.textContent = "Could not move it to the trash. Please try again.";
  }
});

await showAccount();
await showFile();
