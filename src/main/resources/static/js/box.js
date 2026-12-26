// Draws one chunk. A bigger chunk gets a wider box.
export function makeBox(sizeBytes, className) {
  const kb = Math.ceil(sizeBytes / 1024);
  const box = document.createElement("i");
  box.className = className;
  box.style.width = 8 + kb / 16 + "px";
  box.title = kb + " KB";
  return box;
}
