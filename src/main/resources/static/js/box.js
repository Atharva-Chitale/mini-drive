import { formatSize } from "./format.js";

// Draws one piece of the file: its number and its size.
export function makeBox(number, sizeBytes, className) {
  const title = document.createElement("strong");
  title.textContent = number;
  const size = document.createElement("span");
  size.textContent = formatSize(sizeBytes);

  const box = document.createElement("div");
  box.className = className;
  box.append(title, size);
  return box;
}
