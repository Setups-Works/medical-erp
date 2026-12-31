/**
 * New alerts while no window is open (NTF-01). Plain logic with the network handed in, so it is tested without Electron.
 * It reads the signed-in person's own unread notifications with the app's sign-in cookie and announces what is new, by
 * title only: a notice can be read by anyone at the screen.
 */
export type Answer = { status: number; body: unknown };
export type Call = (method: "GET" | "POST", path: string, token: string | null) => Promise<Answer>;

type Item = { id: string; title: string };

const items = (body: unknown): Item[] => {
  const list = (body as { items?: unknown } | null)?.items;
  return (Array.isArray(list) ? list : []).filter((i): i is Item => typeof (i as Item)?.id === "string" && typeof (i as Item)?.title === "string");
};

export class AlertWatch {
  private token: string | null = null;
  private seen: Set<string> | null = null;
  private pass: Promise<void> | null = null;
  private timer: NodeJS.Timeout | null = null;

  constructor(
    private readonly call: Call,
    private readonly announce: (text: string) => void,
    private readonly signedOut: () => void = () => undefined,
    private readonly everyMs = 60_000,
    private readonly firstMs = 5_000,
  ) {}

  get running(): boolean {
    return this.timer !== null;
  }

  start(): void {
    if (this.timer) return;
    this.seen = null;
    this.next(this.firstMs);
  }

  /**
   * Waits for a look that is under way. The sign-in cookie changes each time it is used, and an old one presented again
   * ends the session, so a window may load only after this.
   */
  async stop(): Promise<void> {
    if (this.timer) clearTimeout(this.timer);
    this.timer = null;
    await this.pass;
    this.token = null;
  }

  private next(ms: number): void {
    this.timer = setTimeout(() => {
      this.pass = this.look()
        .then((signedIn) => {
          this.pass = null;
          if (!this.timer) return;
          if (signedIn) this.next(this.everyMs);
          else {
            this.timer = null;
            this.signedOut();
          }
        })
        .catch(() => {
          // No answer: the connection may come back.
          this.pass = null;
          if (this.timer) this.next(this.everyMs);
        });
    }, ms);
  }

  /** False once nobody is signed in any more. */
  async look(): Promise<boolean> {
    const read = () => this.call("GET", "/api/v1/notifications?unread=true&page=0&size=25", this.token);
    let res = this.token ? await read() : null;
    if (!res || res.status === 401) {
      const session = await this.call("POST", "/api/v1/auth/refresh", null);
      if (session.status === 401 || session.status === 403) return false;
      const token = (session.body as { accessToken?: unknown } | null)?.accessToken;
      if (session.status !== 200 || typeof token !== "string") return true;
      this.token = token;
      res = await read();
    }
    if (res.status !== 200) return res.status !== 401 && res.status !== 403;
    const now = items(res.body);
    const fresh = this.seen ? now.filter((i) => !this.seen!.has(i.id)) : [];
    this.seen = new Set([...(this.seen ?? []), ...now.map((i) => i.id)]);
    if (fresh.length === 1) this.announce(fresh[0]!.title.slice(0, 200));
    else if (fresh.length > 1) this.announce(`${fresh.length} new alerts`);
    return true;
  }
}
