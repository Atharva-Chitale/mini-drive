const KINDS = {
  document: ["pdf", "doc", "docx", "ppt", "pptx", "txt", "md"],
  picture: ["png", "jpg", "jpeg", "webp", "gif", "svg"],
  archive: ["zip", "rar", "7z", "gz"],
};

// The small colored square with the file type, like "CSV".
export function makeBadge(fileName) {
  const dot = fileName.lastIndexOf(".");
  const type = dot > 0 ? fileName.slice(dot + 1).toLowerCase() : "";

  const badge = document.createElement("span");
  badge.className = "badge";
  badge.textContent = type.slice(0, 4).toUpperCase() || "FILE";
  for (const kind in KINDS) {
    if (KINDS[kind].includes(type)) {
      badge.classList.add(kind);
    }
  }
  return badge;
}
