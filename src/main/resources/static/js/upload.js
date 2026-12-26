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
  FILE_TOO_BIG: "This file is too big. The limit is 25 MB.",
  STORAGE_FULL: "Your 50 MB of space is full. Delete some files forever in the trash to free space.",
  DAILY_LIMIT: "This free site has used all its data for today. Please try again tomorrow.",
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
  place.textContent = "Saving a new version of " + file.name;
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

// Draws every piece, and counts how much is new and how much is already stored.
function showPieces(chunks, missingHashes) {
  const missing = new Set(missingHashes);
  let newCount = 0;
  let newBytes = 0;
  let storedBytes = 0;

  boxes.replaceChildren();
  chunks.forEach((chunk, i) => {
    // A file can repeat a piece. It is uploaded once, so only the first one counts as new.
    const isNew = missing.delete(chunk.hash);
    if (isNew) {
      newCount++;
      newBytes += chunk.size;
    } else {
      storedBytes += chunk.size;
    }
    const box = makeBox(i + 1, chunk.size, isNew ? "box waiting" : "box");
    box.dataset.hash = chunk.hash;
    boxes.append(box);
  });

  showText("new-size", formatSize(newBytes));
  showText("new-count", countPieces(newCount) + " to upload");
  showText("stored-size", formatSize(storedBytes));
  showText("stored-count", countPieces(chunks.length - newCount) + " already stored");
  document.getElementById("new-bar").style.width = (100 * newBytes) / (newBytes + storedBytes) + "%";
  document.getElementById("pieces").hidden = chunks.length === 0;
}

function showText(id, text) {
  document.getElementById(id).textContent = text;
}

function countPieces(count) {
  return count === 1 ? "1 piece" : count + " pieces";
}

function markSent(chunk) {
  boxes.querySelector(`.waiting[data-hash="${chunk.hash}"]`).className = "box sent";
}

// Says in words what the picture shows.
function explain(chunks, sentCount) {
  if (chunks.length === 1) {
    return "This file is small, so it is a single piece. Files of a few MB are split into many pieces.";
  }
  if (sentCount === 0) {
    return "Every piece was already stored, so nothing was uploaded.";
  }
  if (sentCount === chunks.length) {
    return "This is the first upload, so every piece is new. Edit the file and upload it again to see the difference.";
  }
  return "Only the new pieces were uploaded. The rest were already stored.";
}

function describeResult(result, savedFile, sentBytes, file) {
  if (savedFile && result.version === savedFile.latestVersion) {
    return `Nothing changed. This file is already saved as version ${result.version}.`;
  }
  if (sentBytes === 0) {
    return `Saved as version ${result.version}. Nothing had to be uploaded.`;
  }
  return `Saved as version ${result.version}. Uploaded ${formatSize(sentBytes)} of ${formatSize(file.size)}.`;
}

async function upload(file) {
  if (file.size > MAX_FILE_BYTES) {
    throw new Error("FILE_TOO_BIG");
  }
  summary.textContent = "Splitting the file into pieces...";
  const chunks = await cutFile(file, () => {});

  const savedFile = targetFile ?? savedFiles.find((saved) => saved.name === file.name);
  let sentBytes = 0;
  let sentCount = 0;
  async function sendMissing() {
    const missingHashes = await findMissing(chunks, savedFile);
    showPieces(chunks, missingHashes);
    await sendChunks(file, chunks, missingHashes, (chunk) => {
      sentBytes += chunk.size;
      sentCount++;
      markSent(chunk);
      summary.textContent = `Uploading... ${formatSize(sentBytes)} so far.`;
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
    summary.textContent = "Someone saved a newer version while this page was open. Choose your file again to save yours on top.";
  } else if (result.error) {
    summary.textContent = "You already have a file with this name. Choose your file again to save it as a new version.";
  } else {
    summary.textContent = describeResult(result, savedFile, sentBytes, file);
    showText("new-count", countPieces(sentCount) + " uploaded");
    explanation.textContent = explain(chunks, sentCount);
    document.getElementById("result").scrollIntoView({ behavior: "smooth" });
  }
}

async function start(file) {
  if (!file || input.disabled) {
    return;
  }

  input.disabled = true;
  sampleButton.disabled = true;
  document.getElementById("pieces").hidden = true;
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
      MESSAGES[error.message] ?? "The upload stopped. Choose the file again to continue.";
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
  sampleButton.textContent = "Change one line and upload it again";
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
  drop.querySelector("strong").textContent = "You can't upload here right now. Please reload the page.";
}
