import { cutAndHash } from "./chunker.js";

// Runs in the background, so the page does not freeze.
self.onmessage = async (event) => {
  const file = event.data;
  try {
    await cutAndHash(file, (chunk) => self.postMessage({ type: "chunk", chunk }));
    self.postMessage({ type: "done" });
  } catch (error) {
    self.postMessage({ type: "error", message: error.message });
  }
};
