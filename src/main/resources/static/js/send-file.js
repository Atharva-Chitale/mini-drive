import { readErrorCode, send, sendJson } from "./api.js";

const SENDERS = 3; // how many chunks travel at the same time

export async function findMissing(chunks, savedFile) {
  const hashes = chunks.map((chunk) => chunk.hash);
  const response = await sendJson("POST", "/api/chunks/check", {
    fileId: savedFile ? savedFile.id : null,
    hashes,
  });
  if (!response.ok) {
    throw new Error(await readErrorCode(response));
  }
  const answer = await response.json();
  return answer.missing;
}

async function sendChunk(file, chunk) {
  const bytes = file.slice(chunk.start, chunk.start + chunk.size);
  const response = await send("PUT", "/api/chunks/" + chunk.hash, bytes, {
    "Content-Type": "application/octet-stream",
  });
  if (!response.ok) {
    throw new Error(await readErrorCode(response));
  }
}

export async function sendChunks(file, chunks, missingHashes, onSent) {
  const chunkByHash = new Map();
  for (const chunk of chunks) {
    chunkByHash.set(chunk.hash, chunk);
  }
  const waiting = missingHashes.map((hash) => chunkByHash.get(hash));

  // Each sender takes the next waiting chunk until none are left.
  async function runSender() {
    while (waiting.length > 0) {
      const chunk = waiting.shift();
      try {
        await sendChunk(file, chunk);
      } catch (error) {
        waiting.length = 0; // tell the other senders to stop too
        throw error;
      }
      onSent(chunk);
    }
  }

  const senders = [];
  for (let i = 0; i < SENDERS; i++) {
    senders.push(runSender());
  }

  // Wait for all senders, even if one failed. Otherwise some would still run after the error.
  const results = await Promise.allSettled(senders);
  for (const result of results) {
    if (result.status === "rejected") {
      throw result.reason;
    }
  }
}

// savedFile is the file that gets a new version. It is undefined for a new file.
// Returns { version } or { error }.
export async function completeFile(file, chunks, savedFile, folderId) {
  const response = await sendJson("POST", "/api/files/complete", {
    fileId: savedFile ? savedFile.id : null,
    folderId,
    baseVersion: savedFile ? savedFile.latestVersion : 0,
    name: file.name,
    hashes: chunks.map((chunk) => chunk.hash),
  });
  if (response.ok || response.status === 409) {
    return response.json();
  }
  throw new Error(await readErrorCode(response));
}
