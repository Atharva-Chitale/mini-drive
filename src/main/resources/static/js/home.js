import { makeBox } from "./box.js";

// Real chunk sizes in KB, from cutting a 25 MB test file.
const SIZES = [
  83, 675, 307, 76, 155, 211, 151, 395, 309, 152, 455, 197, 156, 316, 295,
  317, 640, 83, 110, 274, 501, 240, 237, 114, 882, 121, 96, 130, 86, 398,
  1024, 320, 339, 200, 494, 478, 242, 392, 657, 137, 136, 456, 131, 262, 125,
  1024, 513, 259, 176, 900, 77, 274, 105, 487, 116, 126, 75, 211, 799, 152,
  259, 294, 153, 151, 198, 161, 1024, 1024, 650, 491, 199, 423, 93, 751, 882,
];

const boxes = document.getElementById("boxes");
SIZES.forEach((size, i) => {
  boxes.append(makeBox(size * 1024, i === 0 ? "box sent" : "box"));
});
