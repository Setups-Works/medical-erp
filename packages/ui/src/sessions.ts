/** What the phone app calls itself (apps/mobile/src/api/client.ts): "MarunthagamApp (iPhone; iOS)". */
const APP = /^MarunthagamApp \(([^;)]+);/;
/** The first match wins: Edge and Opera also say Chrome, and Chrome also says Safari. */
const BROWSERS = [[/\bElectron\//, "Desktop app"], [/\bEdg(e|A|iOS)?\//, "Edge"], [/\b(OPR|Opera)\//, "Opera"], [/\b(Firefox|FxiOS)\//, "Firefox"], [/\b(Chrome|CriOS)\//, "Chrome"], [/\bSafari\//, "Safari"]] as const;
const SYSTEMS = [[/\biPhone\b/, "iPhone"], [/\biPad\b/, "iPad"], [/\bAndroid\b/, "Android"], [/\bWindows\b/, "Windows"], [/\bMac OS X\b|\bMacintosh\b/, "Mac"], [/\bLinux\b|\bCrOS\b/, "Linux"]] as const;
const first = (list: readonly (readonly [RegExp, string])[], text: string) => list.find(([pattern]) => pattern.test(text))?.[1];

/** "Chrome on Windows" from what a browser or the app says about itself; the same words when it says nothing we know. */
export function deviceName(device: string | null | undefined): string {
  const text = device?.trim();
  if (!text) return "Unknown browser";
  const phone = APP.exec(text)?.[1];
  if (phone) return `Marunthagam app on ${phone}`;
  const browser = first(BROWSERS, text);
  if (!browser) return text;
  const system = first(SYSTEMS, text);
  return system ? `${browser} on ${system}` : browser;
}

/** A phone or tablet, not a computer: for the picture beside it. */
export const isPhone = (device: string | null | undefined) => /MarunthagamApp|iPhone|iPad|Android/.test(device ?? "");
