import { showAccount } from "./account.js";
import { sendJson } from "./api.js";
import { makeBadge } from "./badge.js";
import { formatDate, formatSize } from "./format.js";

const folderId = new URLSearchParams(location.search).get("folder"); // null at the top
const search = document.getElementById("search");
const error = document.getElementById("error");
const dialog = document.getElementById("folder-dialog");
const folderForm = document.getElementById("folder-form");
const folderError = document.getElementById("folder-error");

let lastRequest = 0;

async function showContents() {
  const text = search.value.trim();
  const params = new URLSearchParams();
  if (text) {
    params.set("q", text);
  } else if (folderId) {
    params.set("folderId", folderId);
  }

  // While typing, an old answer can arrive after a newer one. Ignore the old one.
  const request = ++lastRequest;
  const response = await fetch("/api/files?" + params);
  if (request !== lastRequest) {
    return;
  }
  error.hidden = response.ok;
  if (!response.ok) {
    error.textContent = "This folder could not be opened.";
    return;
  }

  const contents = await response.json();
  if (!text) {
    showTitle(contents.path);
  }
  document.getElementById("folders").replaceChildren(...contents.folders.map(makeFolder));

  const list = document.getElementById("files");
  list.replaceChildren(...contents.files.map((file) => makeFileRow(file, text)));
  list.hidden = contents.files.length === 0;
  showEmptyMessage(contents, text);
}

function showTitle(path) {
  if (path.length === 0) {
    return;
  }
  const title = document.getElementById("title");
  title.replaceChildren(makeLink("My files", "/files.html"));
  path.forEach((folder, i) => {
    const isLast = i === path.length - 1;
    title.append(" / ", isLast ? folder.name : makeLink(folder.name, "/files.html?folder=" + folder.id));
  });
}

function makeLink(text, href) {
  const link = document.createElement("a");
  link.href = href;
  link.textContent = text;
  return link;
}

function makeFolder(folder) {
  const link = makeLink(folder.name, "/files.html?folder=" + folder.id);
  link.className = "folder";
  return link;
}

function makeFileRow(file, searchText) {
  const details = document.createElement("span");
  details.textContent = `Version ${file.latestVersion}, saved ${formatDate(file.savedAt)}`;
  if (searchText && file.folderName) {
    details.textContent += `, in ${file.folderName}`;
  }

  const main = document.createElement("div");
  main.className = "main";
  main.append(makeLink(file.name, "/file.html?id=" + file.id), details);

  const size = document.createElement("span");
  size.className = "muted";
  size.textContent = formatSize(file.sizeBytes);

  const download = makeLink("Download", `/api/files/${file.id}/versions/${file.latestVersion}/download`);
  download.className = "button soft small";

  const row = document.createElement("li");
  row.append(makeBadge(file.name), main, size, download);
  return row;
}

function showEmptyMessage(contents, text) {
  const isEmpty = contents.files.length === 0 && contents.folders.length === 0;
  document.getElementById("empty").hidden = !isEmpty;
  document.getElementById("empty-title").textContent = text ? "Nothing found" : "Nothing here yet";
  document.getElementById("empty-text").textContent = text
    ? `No file name contains "${text}".`
    : "Upload a file, or make a folder first.";
}

search.addEventListener("input", showContents);

document.getElementById("new-folder").addEventListener("click", () => {
  folderForm.reset();
  folderError.textContent = "";
  dialog.showModal();
});
document.getElementById("cancel").addEventListener("click", () => dialog.close());

folderForm.addEventListener("submit", async (event) => {
  event.preventDefault();
  const name = folderForm.folderName.value.trim();
  const response = await sendJson("POST", "/api/folders", { parentId: folderId, name });
  if (response.ok) {
    dialog.close();
    search.value = "";
    await showContents();
  } else if (response.status === 409) {
    folderError.textContent = "A folder with this name is already here.";
  } else if (response.status === 400) {
    folderError.textContent = "Please use a name without slashes.";
  } else {
    folderError.textContent = "Something went wrong. Please try again.";
  }
});

if (folderId) {
  document.getElementById("upload-link").href = "/upload.html?folder=" + folderId;
}
await showAccount();
await showContents();
