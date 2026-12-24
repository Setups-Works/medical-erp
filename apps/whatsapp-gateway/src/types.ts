export type SessionState = "DISCONNECTED" | "PAIRING" | "CONNECTED" | "LOGGED_OUT";

export interface SessionStatus {
  state: SessionState;
  qr: string | null;
  phone: string | null;
}

export type GatewayEvent =
  | { type: "STATE"; state: SessionState; phone: string | null }
  | { type: "DELIVERY"; messageId: string; status: "SENT" | "DELIVERED" | "READ" | "FAILED" }
  | { type: "MESSAGE"; messageId: string; from: string; name: string; text: string; mediaId: string | null };

export interface Media {
  contentType: string;
  bytes: Buffer;
}

/** A PDF sent with the message text as its caption. */
export interface Attachment {
  fileName: string;
  bytes: Buffer;
}

export class GatewayError extends Error {
  readonly status: number;
  readonly code: string;

  constructor(status: number, code: string) {
    super(code);
    this.status = status;
    this.code = code;
  }
}

/** What the HTTP server needs; the Baileys implementation is in sessions.ts. */
export interface Gateway {
  start(id: string): Promise<SessionStatus>;
  status(id: string): SessionStatus;
  logout(id: string): Promise<void>;
  send(id: string, to: string, text: string, document?: Attachment): Promise<{ messageId: string }>;
  media(id: string, messageId: string, maxBytes: number): Promise<Media>;
}
