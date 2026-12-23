/** Same minimum as the desktop app, which checks again (apps/desktop devices/backup.ts). */
export const MIN_PASSPHRASE = 10;

export function passphraseProblem(passphrase: string, again: string): string | null {
  if (passphrase.length < MIN_PASSPHRASE) return `Use at least ${MIN_PASSPHRASE} characters.`;
  return passphrase === again ? null : "The two don't match.";
}
