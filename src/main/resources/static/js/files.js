import { showAccount } from "./account.js";
import { send, sendJson } from "./api.js";
import { makeBadge } from "./badge.js";
import { formatDate, formatSize } from "./format.js";

const folderId = new URLSearchParams(location.search).get("folder"); // null at the top
const search = document.getElementById("search");
const error = document.getElementById("error");
const dialog = document.getElementById("folder-dialog");
const folderForm = document.getElementById("folder-form");
const folderError = document.getElementById("folder-error");

let lastRequest = 0;
let folderToRename = null; // null while making a new folder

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
    error.textContent = "Could not open this folder.";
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

  const menu = document.createElement("details");
  menu.className = "folder-menu";
  const dots = document.createElement("summary");
  dots.textContent = "\u22ef"; // three dots
  dots.setAttribute("aria-label", "Actions for " + folder.name);
  const items = document.createElement("div");
  items.append(
    makeButton("Rename", "menu-item", () => openFolderDialog(folder)),
    makeButton("Delete", "menu-item danger", () => deleteFolder(folder)),
  );
  menu.append(dots, items);

  const card = document.createElement("div");
  card.className = "folder-card";
  card.append(link, menu);
  return card;
}

function makeButton(text, className, onClick) {
  const button = document.createElement("button");
  button.className = className;
  button.textContent = text;
  button.addEventListener("click", onClick);
  return button;
}

function makeFileRow(file, searchText) {
  const details = document.createElement("span");
  details.textContent = `Version ${file.latestVersion}, saved ${formatDate(file.savedAt)}`;
  if (searchText && file.folderName) {
    details.textContent += `, in ${file.folderName}`;
  }

  if (file.sharedWith > 0) {
    details.textContent += `, shared with ${file.sharedWith === 1 ? "1 person" : file.sharedWith + " people"}`;
  }

  const main = document.createElement("div");
  main.className = "main";
  main.append(makeLink(file.name, "/file.html?id=" + file.id), details);

  const size = document.createElement("span");
  size.className = "muted";
  size.textContent = formatSize(file.sizeBytes);

  const download = makeLink("Download", `/api/files/${file.id}/versions/${file.latestVersion}/download`);
  download.className = "button soft small";

  const share = makeLink("Share", "/file.html?id=" + file.id);
  share.className = "button soft small";
  const remove = makeButton("Move to trash", "danger small", () => moveToTrash(file));

  const row = document.createElement("li");
  row.append(makeBadge(file.name), main, size, share, download, remove);
  return row;
}

function showEmptyMessage(contents, text) {
  const isEmpty = contents.files.length === 0 && contents.folders.length === 0;
  document.getElementById("empty").hidden = !isEmpty;
  document.getElementById("empty-title").textContent = text ? "Nothing found" : "Nothing here yet";
  document.getElementById("empty-text").textContent = text
    ? `No file has "${text}" in its name.`
    : "Upload your first file, or create a folder.";
}

search.addEventListener("input", showContents);

// A click anywhere closes the open folder menus, except the one that was just clicked.
document.addEventListener("click", (event) => {
  for (const menu of document.querySelectorAll(".folder-menu[open]")) {
    if (!menu.contains(event.target) || event.target.closest(".menu-item")) {
      menu.open = false;
    }
  }
});

async function moveToTrash(file) {
  const response = await send("DELETE", "/api/files/" + file.id);
  await showContents();
  if (response.ok) {
    showNotice(`${file.name} is in the trash.`, makeButton("Undo", "soft small", () => undoTrash(file)));
  } else {
    showNotice("Could not move the file. Please try again.");
  }
}

async function undoTrash(file) {
  const response = await send("POST", `/api/trash/${file.id}/restore`);
  await showContents();
  showNotice(response.ok ? `${file.name} is back.` : "Could not undo. Please look in the trash.");
}

async function deleteFolder(folder) {
  if (!confirm(`Delete the folder "${folder.name}"? The files inside will move to the trash.`)) {
    return;
  }
  const response = await send("DELETE", "/api/folders/" + folder.id);
  await showContents();
  if (response.ok) {
    showNotice(`The folder "${folder.name}" was deleted. Its files are in the trash.`, makeLink("Open trash", "/trash.html"));
  } else {
    showNotice("Could not delete the folder. Please try again.");
  }
}

function showNotice(text, ...actions) {
  const notice = document.getElementById("notice");
  notice.replaceChildren(text, ...actions);
  notice.hidden = false;
}

function openFolderDialog(folder) {
  folderToRename = folder;
  folderForm.folderName.value = folder ? folder.name : "";
  document.getElementById("folder-dialog-title").textContent = folder ? "Rename folder" : "New folder";
  folderError.textContent = "";
  dialog.showModal();
}

document.getElementById("new-folder").addEventListener("click", () => openFolderDialog(null));
document.getElementById("cancel").addEventListener("click", () => dialog.close());

folderForm.addEventListener("submit", async (event) => {
  event.preventDefault();
  const name = folderForm.folderName.value.trim();
  const response = folderToRename
    ? await sendJson("PATCH", "/api/folders/" + folderToRename.id, { name })
    : await sendJson("POST", "/api/folders", { parentId: folderId, name });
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
