// Cuts a file in a background worker and returns the list of chunks in order.
export function cutFile(file, onChunk) {
  return new Promise((resolve, reject) => {
    const worker = new Worker("/js/chunk-worker.js", { type: "module" });
    const chunks = [];

    worker.onmessage = (event) => {
      const message = event.data;
      if (message.type === "chunk") {
        chunks.push(message.chunk);
        onChunk(message.chunk);
        return;
      }

      worker.terminate();
      if (message.type === "done") {
        resolve(chunks);
      } else {
        reject(new Error(message.message));
      }
    };

    worker.onerror = () => {
      worker.terminate();
      reject(new Error("The background worker could not start"));
    };

    worker.postMessage(file);
  });
}
