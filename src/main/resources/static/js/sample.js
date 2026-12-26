const SAMPLE_SIZE = 10 * 1024 * 1024;
const CITIES = ["Pune", "Mumbai", "Delhi", "Chennai", "Kolkata", "Jaipur"];

// Makes a 10 MB sales.csv. The numbers come from the row id, so the file is always the same.
// "edits" adds a note to the first rows, like a person who changed them.
export function makeSample(edits) {
  const lines = ["id,city,amount,note"];
  let size = lines[0].length + 1;
  for (let id = 1; size < SAMPLE_SIZE; id++) {
    const city = CITIES[(id * 7919) % CITIES.length];
    const amount = (id * 104729) % 99991;
    const line = `${id},${city},${amount},`;
    lines.push(line);
    size += line.length + 1;
  }

  for (let i = 1; i <= edits; i++) {
    lines[i] += "changed";
  }
  return new File([lines.join("\n") + "\n"], "sales.csv", { type: "text/csv" });
}
