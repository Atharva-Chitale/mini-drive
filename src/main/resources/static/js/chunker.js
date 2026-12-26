import { GEAR } from "./gear.js";

const MIN_SIZE = 64 * 1024;
const MAX_SIZE = 1024 * 1024;
const WINDOW = 32; // the rolling hash depends only on the last 32 bytes
const TOP_18_BITS = 0xffffc000;

// Returns how many bytes belong to the first chunk.
export function findCut(bytes) {
  const end = Math.min(bytes.length, MAX_SIZE);

  let hash = 0;
  for (let i = MIN_SIZE - WINDOW; i < end; i++) {
    hash = ((hash << 1) + GEAR[bytes[i]]) | 0; // "| 0" keeps it to 32 bits
    const size = i + 1;
    if (size >= MIN_SIZE && (hash & TOP_18_BITS) === 0) {
      return size;
    }
  }
  return end;
}

async function sha256(bytes) {
  const digest = await crypto.subtle.digest("SHA-256", bytes);
  let hex = "";
  for (const byte of new Uint8Array(digest)) {
    hex += byte.toString(16).padStart(2, "0");
  }
  return hex;
}

// Cuts the file and calls onChunk for each piece.
// It reads at most 1 MB at a time, never the whole file.
export async function cutAndHash(file, onChunk) {
  let start = 0;
  while (start < file.size) {
    const buffer = await file.slice(start, start + MAX_SIZE).arrayBuffer();
    const bytes = new Uint8Array(buffer);
    const size = findCut(bytes);
    const hash = await sha256(bytes.subarray(0, size));
    onChunk({ hash, start, size });
    start += size;
  }
}
