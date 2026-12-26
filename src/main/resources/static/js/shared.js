import { showAccount } from "./account.js";
import { makeBadge } from "./badge.js";
import { formatDate, formatSize } from "./format.js";

const list = document.getElementById("files");
const error = document.getElementById("error");

async function showSharedFiles() {
  const response = await fetch("/api/shared");
  if (!response.ok) {
    error.textContent = "Could not load the files. Please reload the page.";
    error.hidden = false;
    return;
  }
  const files = await response.json();
  list.replaceChildren(...files.map(makeRow));
  list.hidden = files.length === 0;
  document.getElementById("empty").hidden = files.length > 0;
}

function makeRow(file) {
  const name = document.createElement("a");
  name.href = "/file.html?id=" + file.id;
  name.textContent = file.name;
  const details = document.createElement("span");
  const access = file.canEdit ? "you can edit" : "you can view";
  details.textContent = `From ${file.ownerEmail}, ${access}, saved ${formatDate(file.savedAt)}`;
  const main = document.createElement("div");
  main.className = "main";
  main.append(name, details);

  const size = document.createElement("span");
  size.className = "muted";
  size.textContent = formatSize(file.sizeBytes);

  const download = document.createElement("a");
  download.className = "button soft small";
  download.href = `/api/files/${file.id}/versions/${file.latestVersion}/download`;
  download.textContent = "Download";

  const row = document.createElement("li");
  row.append(makeBadge(file.name), main, size, download);
  return row;
}

await showAccount();
await showSharedFiles();
