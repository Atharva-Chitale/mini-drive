import { showAccount } from "./account.js";
import { readErrorCode, send, sendJson } from "./api.js";
import { makeBadge } from "./badge.js";
import { formatDate, formatSize } from "./format.js";

const fileId = new URLSearchParams(location.search).get("id");
const message = document.getElementById("message");
const trash = document.getElementById("trash");
const list = document.getElementById("versions");
const newVersion = document.getElementById("new-version");
const shareForm = document.getElementById("share-form");
const shareMessage = document.getElementById("share-message");

const SHARE_ERRORS = {
  NO_SUCH_USER: "Nobody here uses this email. Ask them to sign up first.",
  OWN_EMAIL: "This is your own email.",
};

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
  newVersion.href = "/upload.html?file=" + fileId;
  newVersion.hidden = !file.canEdit;
  trash.hidden = !file.owned;
  if (file.owned) {
    document.getElementById("sharing").hidden = false;
    await showPeople();
  } else {
    const access = file.canEdit ? "You can view and change it." : "You can only view it.";
    document.getElementById("access").textContent = `Shared by ${file.ownerEmail}. ${access}`;
  }
}

function makeRow(version, file) {
  const isLatest = version.version === file.latestVersion;

  const title = document.createElement("strong");
  title.textContent = `Version ${version.version}` + (isLatest ? " (latest)" : "");
  const details = document.createElement("span");
  details.textContent = `${formatDate(version.createdAt)}, ${formatSize(version.sizeBytes)}`;
  if (version.savedBy) {
    details.textContent += `, by ${version.savedBy}`;
  }
  const main = document.createElement("div");
  main.className = "main";
  main.append(title, details);

  const row = document.createElement("li");
  row.append(makeBadge(file.name), main);

  if (!isLatest && file.canEdit) {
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

async function showPeople() {
  const response = await fetch(`/api/files/${fileId}/shares`);
  if (!response.ok) {
    shareMessage.textContent = "Could not load who can see this file.";
    return;
  }
  const people = await response.json();
  document.getElementById("people").replaceChildren(...people.map(makePerson));
}

function makePerson(person) {
  const email = document.createElement("strong");
  email.textContent = person.email;
  const access = document.createElement("span");
  access.textContent = person.canEdit ? "Can edit" : "Can view";
  const main = document.createElement("div");
  main.className = "main";
  main.append(email, access);

  const button = document.createElement("button");
  button.className = "danger small";
  button.textContent = "Stop sharing";
  button.addEventListener("click", () => stopSharing(person));

  const row = document.createElement("li");
  row.append(main, button);
  return row;
}

async function stopSharing(person) {
  const response = await send("DELETE", `/api/files/${fileId}/shares/${person.userId}`);
  shareMessage.textContent = response.ok
    ? `${person.email} cannot open this file any more.`
    : "Could not stop sharing. Please try again.";
  await showPeople();
}

shareForm.addEventListener("submit", async (event) => {
  event.preventDefault();
  const email = shareForm.email.value.trim();
  const canEdit = shareForm.access.value === "edit";
  const response = await sendJson("POST", `/api/files/${fileId}/shares`, { email, canEdit });
  if (response.ok) {
    shareMessage.textContent = `Shared with ${email}.`;
    shareForm.reset();
    await showPeople();
  } else {
    const code = await readErrorCode(response);
    shareMessage.textContent = SHARE_ERRORS[code] ?? "Could not share. Please check the email.";
  }
});

trash.addEventListener("click", async () => {
  if (!confirm("Move this file to the trash? You can bring it back from there.")) {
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
