import qrcode from "qrcode-generator";

/** A made-up poster like Razorpay's (banner, small QR with a logo in the middle), as the data URI our API returns. */
export function upiPoster(text: string): string {
  const qr = qrcode(0, "H");
  qr.addData(text);
  qr.make();
  const cell = 5;
  const side = qr.getModuleCount() * cell;
  const canvas = document.createElement("canvas");
  canvas.width = side * 2;
  canvas.height = side * 4;
  const pen = canvas.getContext("2d")!;
  const box = (colour: string, x: number, y: number, w: number, h: number) => { pen.fillStyle = colour; pen.fillRect(x, y, w, h); };
  box("royalblue", 0, 0, canvas.width, canvas.height);
  box("white", side / 2 - 20, side - 20, side + 40, side + 40);
  for (let r = 0; r < qr.getModuleCount(); r++) for (let c = 0; c < qr.getModuleCount(); c++) if (qr.isDark(r, c)) box("black", side / 2 + c * cell, side + r * cell, cell, cell);
  box("royalblue", side - side / 12, side * 1.5 - side / 12, side / 6, side / 6);
  return canvas.toDataURL("image/png");
}
