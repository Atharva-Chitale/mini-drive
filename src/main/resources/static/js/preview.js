// Result of a real test: a 25 MB file was cut into 75 pieces.
// After adding one line at the top, only the first piece was uploaded again.
const PIECES = 75;

function drawSquares(id, uploadedCount) {
  const squares = document.getElementById(id);
  for (let i = 0; i < PIECES; i++) {
    const square = document.createElement("i");
    square.className = i < uploadedCount ? "box sent" : "box";
    squares.append(square);
  }
}

drawSquares("first-upload", PIECES);
drawSquares("second-upload", 1);
