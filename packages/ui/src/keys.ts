/**
 * Key names the way the person's computer writes them. The registry and the documents say "Ctrl+S"; a Mac shows "⌘S" and
 * "⌥G", Windows and Linux keep the words. Display only: matching already treats ⌘ as Ctrl.
 */
export function formatKeys(text: string, mac: boolean): string {
  if (!mac) return text;
  return (
    text
      // A Mac laptop has no Delete-forward key: it is Fn with Backspace.
      .replace(/\b(Ctrl\+)(Delete|Del)\b/g, "⌘ Fn ⌫")
      .replace(/\bCtrl(\+| (?=[A-Z0-9↓↑←→]\b))/g, "⌘")
      .replace(/\bAlt(\+| (?=[A-Z0-9]\b))/g, "⌥")
      .replace(/\bShift\+/g, "⇧")
      .replace(/\bCtrl\b/g, "⌘")
      .replace(/\bAlt\b/g, "⌥")
  );
}

// `window` too: Node also has a `navigator`, and a test run on a Mac must read like the server.
export const isMac = (): boolean => typeof window !== "undefined" && /Mac|iPhone|iPad/.test(navigator.platform || navigator.userAgent);
