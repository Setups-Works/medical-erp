import { paise } from "./payment";

/** The widest picture that is read: plenty for a QR on a poster, and quick on a counter PC. */
const WIDEST = 1200;

/** The text when it is a UPI payment of exactly this amount, else null: a QR for anything else is never redrawn. */
export function upiFor(text: string | undefined, amount: string): string | null {
  if (!text?.startsWith("upi://pay?")) return null;
  const am = new URLSearchParams(text.slice(text.indexOf("?") + 1)).get("am");
  return am && /^\d+(\.\d{1,2})?$/.test(am) && paise(am) === paise(amount) ? text : null;
}

/** Reads the UPI text out of Razorpay's poster (a data URI), so the screen can show only the QR. Null when it can't. */
export async function upiFromPicture(picture: string, amount: string): Promise<string | null> {
  try {
    const { default: jsQR } = await import("jsqr");
    const image = new Image();
    image.src = picture;
    await image.decode();
    const scale = Math.min(1, WIDEST / image.naturalWidth);
    const canvas = document.createElement("canvas");
    canvas.width = Math.round(image.naturalWidth * scale);
    canvas.height = Math.round(image.naturalHeight * scale);
    const pen = canvas.getContext("2d");
    if (!pen) return null;
    pen.drawImage(image, 0, 0, canvas.width, canvas.height);
    const { data } = pen.getImageData(0, 0, canvas.width, canvas.height);
    return upiFor(jsQR(data, canvas.width, canvas.height)?.data, amount);
  } catch {
    return null;
  }
}
