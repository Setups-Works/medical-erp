import type { Vault } from "./vault";

/**
 * The latest time the server told this computer (LIC-07). A computer clock set back to stretch an offline licence shows
 * up as "now" being earlier than this.
 */
const NAME = "server-time";
const SAVE_EVERY_MS = 60_000;

export class ServerClock {
  private last: number | null = null;
  private saved = 0;

  constructor(private readonly vault: Vault) {}

  /** `header` is the HTTP Date of an API answer; anything unreadable is ignored and time never moves back. */
  note(header: string | null): void {
    const t = header ? Date.parse(header) : NaN;
    if (!Number.isFinite(t) || t <= (this.read() ?? 0)) return;
    this.last = t;
    if (t - this.saved >= SAVE_EVERY_MS && this.vault.writeSecret(NAME, String(t))) this.saved = t;
  }

  read(): number | null {
    if (this.last === null) {
      const stored = Number(this.vault.readSecret(NAME));
      this.last = Number.isFinite(stored) && stored > 0 ? stored : null;
    }
    return this.last;
  }
}
