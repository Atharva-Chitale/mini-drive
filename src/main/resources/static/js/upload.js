import { showAccount } from "./account.js";
import { makeBadge } from "./badge.js";
import { makeBox } from "./box.js";
import { cutFile } from "./cut-file.js";
import { formatSize } from "./format.js";
import { makeSample } from "./sample.js";
import { completeFile, findMissing, sendChunks } from "./send-file.js";

const params = new URLSearchParams(location.search);
const folderId = params.get("folder"); // null at the top
const fileId = params.get("file"); // set when this page saves a new version of one file
const place = document.getElementById("place");
const input = document.getElementById("file");
const drop = document.getElementById("drop");
const boxes = document.getElementById("boxes");
const summary = document.getElementById("summary");
const explanation = document.getElementById("explanation");
const sampleButton = document.getElementById("sample");

const MAX_FILE_BYTES = 25 * 1024 * 1024;
const MESSAGES = {
  FILE_TOO_BIG: "This file is over 25 MB, which is the limit here.",
  STORAGE_FULL: "Your 50 MB of storage is full, so the upload stopped.",
  DAILY_LIMIT: "This free site has reached its data limit for today. Please come back tomorrow.",
};

let savedFiles = [];
let targetFile = null; // the file from fileId
let sampleEdits = 0;

async function loadTargetFile() {
  const response = await fetch("/api/files/" + fileId);
  if (!response.ok) {
    throw new Error("Could not load the file: " + response.status);
  }
  const file = await response.json();
  if (!file.canEdit) {
    throw new Error("This user can only view the file");
  }
  targetFile = file;
  place.textContent = "New version of " + file.name;
}

async function loadSavedFiles() {
  if (fileId) {
    return loadTargetFile();
  }
  const response = await fetch("/api/files" + (folderId ? "?folderId=" + folderId : ""));
  if (!response.ok) {
    throw new Error("Could not load the files: " + response.status);
  }
  const contents = await response.json();
  savedFiles = contents.files;
  if (folderId) {
    place.textContent = "Saving to " + contents.path.map((folder) => folder.name).join(" / ");
  }
}

function drawBoxes(chunks, missingHashes) {
  const missing = new Set(missingHashes);
  boxes.replaceChildren();
  for (const chunk of chunks) {
    const box = makeBox(chunk.size, missing.has(chunk.hash) ? "box waiting" : "box");
    box.dataset.hash = chunk.hash;
    boxes.append(box);
  }
}

function markSent(chunk) {
  for (const box of boxes.querySelectorAll(`[data-hash="${chunk.hash}"]`)) {
    box.className = "box sent";
  }
}

// Says in words what the boxes show.
function explain(chunks, sentCount) {
  if (chunks.length === 0) {
    return "This file is empty, so there is nothing to cut.";
  }
  if (chunks.length === 1) {
    return sentCount === 1
      ? "This file is small, so it is a single piece. Try a file of a few MB to see it cut into many."
      : "This file is a single piece, and it was already stored. Nothing had to be sent.";
  }

  const pieces = `The file was cut into ${chunks.length} pieces. Each box is one piece, and a wider box is a bigger piece. `;
  if (sentCount === 0) {
    return pieces + "All of them were already stored, so nothing had to be sent.";
  }
  if (sentCount === chunks.length) {
    return pieces + "All of them were new, so everything was sent. Now change a little and upload it again.";
  }
  return pieces + `Only ${sentCount} had to be sent. The others were already stored from before.`;
}

async function upload(file) {
  if (file.size > MAX_FILE_BYTES) {
    throw new Error("FILE_TOO_BIG");
  }
  summary.textContent = "Cutting the file into pieces...";
  const chunks = await cutFile(file, () => {});

  const savedFile = targetFile ?? savedFiles.find((saved) => saved.name === file.name);
  let sentBytes = 0;
  let sentCount = 0;
  async function sendMissing() {
    const missingHashes = await findMissing(chunks, savedFile);
    drawBoxes(chunks, missingHashes);
    await sendChunks(file, chunks, missingHashes, (chunk) => {
      sentBytes += chunk.size;
      sentCount++;
      markSent(chunk);
      summary.textContent = `Sending... ${formatSize(sentBytes)} so far.`;
    });
  }

  await sendMissing();
  let result = await completeFile(file, chunks, savedFile, folderId);

  // The server may have cleaned up a chunk in the meantime, so try once more.
  if (result.error === "CHUNKS_MISSING") {
    await sendMissing();
    result = await completeFile(file, chunks, savedFile, folderId);
  }

  if (result.error === "NEWER_VERSION") {
    summary.textContent = "There is a newer version. Choose your file again to save on top of it.";
  } else if (result.error) {
    summary.textContent = "This name is already in your files. Choose it again to save a new version.";
  } else {
    summary.textContent =
      `Saved as version ${result.version}. ` +
      `Sent ${formatSize(sentBytes)} of ${formatSize(file.size)}.`;
    explanation.textContent = explain(chunks, sentCount);
  }
}

async function start(file) {
  if (!file || input.disabled) {
    return;
  }

  input.disabled = true;
  sampleButton.disabled = true;
  boxes.replaceChildren();
  explanation.textContent = "";
  document.getElementById("hint").hidden = true;
  document.getElementById("result").hidden = false;
  document.getElementById("file-name").textContent = file.name;
  document.getElementById("badge").replaceChildren(makeBadge(file.name));
  try {
    await upload(file);
    await loadSavedFiles();
  } catch (error) {
    console.error(error);
    summary.textContent =
      MESSAGES[error.message] ?? "The upload stopped. Choose the file again and it will continue.";
  }
  input.disabled = false;
  sampleButton.disabled = false;
  input.value = ""; // so the same file can be chosen again
}

input.addEventListener("change", () => start(input.files[0]));

// The first click uploads the sample file. Every later click changes one more line first.
sampleButton.addEventListener("click", async () => {
  await start(makeSample(sampleEdits));
  sampleEdits++;
  sampleButton.textContent = "Change one line and upload again";
});

drop.addEventListener("dragover", (event) => {
  event.preventDefault(); // without this the browser opens the file itself
  drop.classList.add("over");
});
drop.addEventListener("dragleave", () => drop.classList.remove("over"));
drop.addEventListener("drop", (event) => {
  event.preventDefault();
  drop.classList.remove("over");
  start(event.dataTransfer.files[0]);
});

document.getElementById("sample-panel").hidden = fileId !== null;
input.disabled = true; // until we know which files are already saved
await showAccount();
try {
  await loadSavedFiles();
  input.disabled = false;
  sampleButton.disabled = false;
} catch (error) {
  drop.querySelector("strong").textContent = "You cannot upload right now. Please reload the page.";
}
