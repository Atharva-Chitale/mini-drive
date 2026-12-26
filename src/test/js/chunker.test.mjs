import assert from "node:assert";
import test from "node:test";
import { cutAndHash } from "../../main/resources/static/js/chunker.js";

const KB = 1024;
const MB = 1024 * 1024;

// The same "random" bytes on every run, so a failing test can be repeated.
function makeBytes(size) {
  const bytes = new Uint8Array(size);
  let number = 12345;
  for (let i = 0; i < size; i++) {
    number = (Math.imul(number, 1103515245) + 12345) >>> 0;
    bytes[i] = number >>> 24;
  }
  return bytes;
}

function makeCsv(size) {
  const lines = ["id,city,amount\n"];
  let length = lines[0].length;
  for (let id = 1; length < size; id++) {
    const line = `${id},City ${(id * 7919) % 1000},${(id * 104729) % 99991}\n`;
    lines.push(line);
    length += line.length;
  }
  return lines.join("");
}

async function cut(content) {
  const file = new Blob([content]);
  const chunks = [];
  await cutAndHash(file, (chunk) => chunks.push(chunk));
  return { file, chunks };
}

function countNew(oldChunks, newChunks) {
  const oldHashes = new Set(oldChunks.map((chunk) => chunk.hash));
  return newChunks.filter((chunk) => !oldHashes.has(chunk.hash)).length;
}

for (const size of [0, 1, 64 * KB, 64 * KB + 1, 25 * MB]) {
  test(`joined chunks equal the original: ${size} bytes`, async () => {
    const original = makeBytes(size);
    const { file, chunks } = await cut(original);

    const parts = chunks.map((chunk) => file.slice(chunk.start, chunk.start + chunk.size));
    const joined = new Uint8Array(await new Blob(parts).arrayBuffer());
    assert.ok(Buffer.from(joined).equals(Buffer.from(original)));
  });
}

test("every chunk is 64 KB to 1 MB, except a smaller last one", async () => {
  const { chunks } = await cut(makeBytes(25 * MB));
  chunks.forEach((chunk, i) => {
    assert.ok(chunk.size <= MB);
    if (i < chunks.length - 1) {
      assert.ok(chunk.size >= 64 * KB);
    }
  });
});

test("a file of only zeros is cut at 1 MB", async () => {
  const { chunks } = await cut(new Uint8Array(3 * MB));
  assert.deepStrictEqual(chunks.map((chunk) => chunk.size), [MB, MB, MB]);
  assert.strictEqual(new Set(chunks.map((chunk) => chunk.hash)).size, 1);
});

test("a new line at the top changes only 1 or 2 chunks", async () => {
  const csv = makeCsv(25 * MB);
  const before = await cut(csv);
  const after = await cut("0,New city,500\n" + csv);

  const changed = countNew(before.chunks, after.chunks);
  assert.ok(changed >= 1 && changed <= 2, `${changed} chunks changed`);
});

test("the same file gives the same chunks", async () => {
  const csv = makeCsv(5 * MB);
  const first = await cut(csv);
  const second = await cut(csv);
  assert.strictEqual(countNew(first.chunks, second.chunks), 0);
});

// If this fails, someone changed gear.js or the cutting rules.
// Files that are already stored would then be uploaded in full again.
test("the cuts never change", async () => {
  const { chunks } = await cut(makeCsv(2 * MB));
  assert.deepStrictEqual(
    chunks.map((chunk) => chunk.size),
    [84668, 691262, 314113, 77807, 158667, 215831, 154145, 400667],
  );
});
