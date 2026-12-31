import { mkdir, readdir, rm } from "node:fs/promises";
import { join } from "node:path";
import makeWASocket, {
  Browsers,
  DisconnectReason,
  downloadMediaMessage,
  generateMessageIDV2,
  makeCacheableSignalKeyStore,
  type WAMessage,
  type WASocket,
} from "baileys";
import type { Logger } from "pino";
import { encryptedAuthState } from "./authState.ts";
import { GatewayError, type Attachment, type Gateway, type GatewayEvent, type Media, type SessionState, type SessionStatus } from "./types.ts";

export interface Options {
  dataDir: string;
  key: Buffer;
  gapMs: number;
  maxQueue: number;
  report: (sessionId: string, event: GatewayEvent) => void;
  logger: Logger;
}

interface Session {
  /** Read once, then shared by every reconnect: a reload could miss keys still being written. */
  auth?: Awaited<ReturnType<typeof encryptedAuthState>>;
  saving: Promise<void>;
  socket: WASocket | null;
  state: SessionState;
  qr: string | null;
  phone: string | null;
  queue: { messageId: string; to: string; text: string; document?: Attachment }[];
  draining: boolean;
  /** Recent attachments customers sent, so the API can fetch one (a prescription photo). */
  media: Map<string, WAMessage>;
  /** What we sent lately (a text, or a whole document message), in case the other phone asks for one again. */
  sent: Map<string, string | NonNullable<WAMessage["message"]>>;
  attempts: number;
  closed: boolean;
}

const KEEP = 500;
const DELIVERY = { 2: "SENT", 3: "DELIVERED", 4: "READ", 5: "READ" } as const;

function remember<T>(map: Map<string, T>, key: string, value: T): void {
  map.set(key, value);
  const oldest = map.keys().next().value;
  if (map.size > KEEP && oldest !== undefined) map.delete(oldest);
}

export class Sessions implements Gateway {
  private readonly sessions = new Map<string, Session>();
  private readonly options: Options;

  constructor(options: Options) {
    this.options = options;
  }

  /** After a restart every linked phone reconnects by itself. */
  async restore(): Promise<void> {
    await mkdir(this.options.dataDir, { recursive: true, mode: 0o700 });
    for (const entry of await readdir(this.options.dataDir, { withFileTypes: true })) {
      if (entry.isDirectory()) await this.start(entry.name).catch((e: unknown) => this.options.logger.error({ err: e }, "restore failed"));
    }
  }

  status(id: string): SessionStatus {
    const s = this.sessions.get(id);
    return s ? { state: s.state, qr: s.qr, phone: s.phone } : { state: "DISCONNECTED", qr: null, phone: null };
  }

  async start(id: string): Promise<SessionStatus> {
    const existing = this.sessions.get(id);
    if (existing && !existing.closed) return this.status(id);
    const session: Session = { saving: Promise.resolve(), socket: null, state: "PAIRING", qr: null, phone: null, queue: [], draining: false, media: new Map(), sent: new Map(), attempts: 0, closed: false };
    this.sessions.set(id, session);
    await this.open(id, session);
    return this.status(id);
  }

  async logout(id: string): Promise<void> {
    const session = this.sessions.get(id);
    if (session) {
      session.closed = true;
      await session.socket?.logout().catch(() => undefined);
      session.socket?.end(undefined);
      this.change(id, session, "LOGGED_OUT");
      this.sessions.delete(id);
    }
    await rm(join(this.options.dataDir, id), { recursive: true, force: true });
  }

  async send(id: string, to: string, text: string, document?: Attachment): Promise<{ messageId: string }> {
    const session = this.sessions.get(id);
    if (!session?.socket || session.state !== "CONNECTED") throw new GatewayError(409, "NOT_CONNECTED");
    if (session.queue.length >= this.options.maxQueue) throw new GatewayError(429, "QUEUE_FULL");
    const messageId = generateMessageIDV2(session.socket.user?.id);
    session.queue.push({ messageId, to, text, document });
    void this.drain(id, session);
    return { messageId };
  }

  async media(id: string, messageId: string, maxBytes: number): Promise<Media> {
    const message = this.sessions.get(id)?.media.get(messageId);
    const content = message?.message?.imageMessage ?? message?.message?.documentMessage;
    if (!message || !content) throw new GatewayError(404, "MEDIA_GONE");
    if (Number(content.fileLength ?? 0) > maxBytes) throw new GatewayError(413, "TOO_LARGE");
    const bytes = await downloadMediaMessage(message, "buffer", {});
    if (bytes.length > maxBytes) throw new GatewayError(413, "TOO_LARGE");
    return { contentType: content.mimetype ?? "application/octet-stream", bytes };
  }

  /** One message at a time with a pause between: bursts are what gets a number banned. */
  private async drain(id: string, session: Session): Promise<void> {
    if (session.draining) return;
    session.draining = true;
    try {
      while (session.queue.length && session.state === "CONNECTED" && session.socket) {
        await new Promise((r) => setTimeout(r, this.options.gapMs * (1 + Math.random())));
        const next = session.queue.shift();
        if (!next || !session.socket) break;
        try {
          const found = (await session.socket.onWhatsApp(next.to))?.[0];
          if (!found?.exists) throw new Error("not on WhatsApp");
          remember(session.sent, next.messageId, next.text);
          const content = next.document
            ? { document: next.document.bytes, mimetype: "application/pdf", fileName: next.document.fileName, caption: next.text }
            : { text: next.text };
          const sent = await session.socket.sendMessage(found.jid, content, { messageId: next.messageId });
          if (next.document && sent?.message) remember(session.sent, next.messageId, sent.message);
          this.options.report(id, { type: "DELIVERY", messageId: next.messageId, status: "SENT" });
        } catch {
          this.options.report(id, { type: "DELIVERY", messageId: next.messageId, status: "FAILED" });
        }
      }
    } finally {
      session.draining = false;
    }
  }

  private change(id: string, session: Session, state: SessionState): void {
    if (session.state === state) return;
    session.state = state;
    this.options.report(id, { type: "STATE", state, phone: session.phone });
  }

  private async open(id: string, session: Session): Promise<void> {
    session.auth ??= await encryptedAuthState(join(this.options.dataDir, id), this.options.key);
    const { state, saveCreds } = session.auth;
    const logger = this.options.logger.child({ session: id }, { level: "warn" });
    const socket = makeWASocket({
      auth: { creds: state.creds, keys: makeCacheableSignalKeyStore(state.keys, logger) },
      logger,
      browser: Browsers.appropriate("Marunthagam"),
      markOnlineOnConnect: false,
      syncFullHistory: false,
      getMessage: async (key) => {
        const text = session.sent.get(key.id ?? "");
        return typeof text === "string" ? { conversation: text } : text;
      },
    });
    session.socket = socket;
    socket.ev.on("creds.update", () => {
      session.saving = session.saving.then(saveCreds).catch((e: unknown) => this.options.logger.error({ err: e }, "keys not saved"));
    });

    socket.ev.on("connection.update", ({ connection, lastDisconnect, qr }) => {
      if (session.closed) return;
      if (qr) {
        session.qr = qr;
        this.change(id, session, "PAIRING");
      }
      if (connection === "open") {
        session.qr = null;
        session.attempts = 0;
        session.phone = socket.user?.id.split(/[:@]/)[0] ?? null;
        this.change(id, session, "CONNECTED");
        void this.drain(id, session);
      }
      if (connection === "close") {
        const code = (lastDisconnect?.error as { output?: { statusCode?: number } } | undefined)?.output?.statusCode;
        session.socket = null;
        session.qr = null;
        if (code === DisconnectReason.loggedOut) {
          void this.logout(id);
          return;
        }
        // An unscanned QR code expires: stop asking until the person presses Connect again.
        if (!state.creds.me && code !== DisconnectReason.restartRequired) {
          session.closed = true;
          this.change(id, session, "DISCONNECTED");
          return;
        }
        this.change(id, session, "DISCONNECTED");
        const wait = code === DisconnectReason.restartRequired ? 0 : Math.min(60_000, 2_000 * 2 ** session.attempts++);
        setTimeout(() => {
          if (!session.closed) void this.open(id, session).catch((e: unknown) => this.options.logger.error({ err: e }, "reconnect failed"));
        }, wait);
      }
    });

    socket.ev.on("messages.update", (updates) => {
      for (const { key, update } of updates) {
        const status = DELIVERY[update.status as keyof typeof DELIVERY];
        if (key.fromMe && key.id && status) this.options.report(id, { type: "DELIVERY", messageId: key.id, status });
      }
    });

    socket.ev.on("messages.upsert", ({ messages, type }) => {
      if (type !== "notify") return;
      for (const message of messages) this.received(id, session, message);
    });
  }

  /** Only a person writing to the business directly: no groups, statuses or channels. */
  private received(id: string, session: Session, message: WAMessage): void {
    const { key } = message;
    const jid = [key.remoteJid, key.remoteJidAlt].find((j) => j?.endsWith("@s.whatsapp.net"));
    if (key.fromMe || !key.id || !jid) return;
    const content = message.message;
    const attachment = content?.imageMessage ?? content?.documentMessage;
    const text = content?.conversation ?? content?.extendedTextMessage?.text ?? attachment?.caption ?? "";
    if (!text.trim() && !attachment) return;
    if (attachment) remember(session.media, key.id, message);
    this.options.report(id, {
      type: "MESSAGE",
      messageId: key.id,
      from: jid.split(/[:@]/)[0] ?? "",
      name: message.pushName ?? "",
      text: text.slice(0, 4096),
      mediaId: attachment ? key.id : null,
    });
  }
}
