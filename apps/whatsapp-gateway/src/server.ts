import { createServer, type IncomingMessage, type Server, type ServerResponse } from "node:http";
import { sameSecret } from "./signature.ts";
import { GatewayError, type Attachment, type Gateway } from "./types.ts";

const SESSION = /^\/sessions\/([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})(\/messages|\/media\/([A-Za-z0-9_-]{1,100}))?$/;
// A message may carry one PDF as base64.
const MAX_BODY = 4 * 1024 * 1024;

async function body(req: IncomingMessage): Promise<Record<string, unknown>> {
  const chunks: Buffer[] = [];
  let size = 0;
  for await (const chunk of req) {
    size += (chunk as Buffer).length;
    if (size > MAX_BODY) throw new GatewayError(413, "TOO_LARGE");
    chunks.push(chunk as Buffer);
  }
  try {
    return JSON.parse(Buffer.concat(chunks).toString("utf8")) as Record<string, unknown>;
  } catch {
    throw new GatewayError(400, "BAD_JSON");
  }
}

function json(res: ServerResponse, status: number, value: unknown): void {
  res.writeHead(status, { "content-type": "application/json" });
  res.end(JSON.stringify(value));
}

function attachment(value: unknown): Attachment {
  const { fileName, data } = (value ?? {}) as { fileName?: unknown; data?: unknown };
  if (typeof fileName !== "string" || !/^[A-Za-z0-9 ._-]{1,120}\.pdf$/.test(fileName) || typeof data !== "string") {
    throw new GatewayError(400, "BAD_DOCUMENT");
  }
  const bytes = Buffer.from(data, "base64");
  if (bytes.subarray(0, 5).toString("latin1") !== "%PDF-") throw new GatewayError(400, "BAD_DOCUMENT");
  return { fileName, bytes };
}

async function handle(gateway: Gateway, secret: string, req: IncomingMessage, res: ServerResponse): Promise<void> {
  if (req.method === "GET" && req.url === "/health") return json(res, 200, { status: "UP" });
  if (!sameSecret(req.headers.authorization ?? "", `Bearer ${secret}`)) throw new GatewayError(401, "UNAUTHORIZED");
  const url = new URL(req.url ?? "/", "http://gateway");
  const match = SESSION.exec(url.pathname);
  if (!match) throw new GatewayError(404, "NOT_FOUND");
  const [, id = "", rest, mediaId] = match;

  if (!rest) {
    if (req.method === "POST") return json(res, 200, await gateway.start(id));
    if (req.method === "GET") return json(res, 200, gateway.status(id));
    if (req.method === "DELETE") {
      await gateway.logout(id);
      return json(res, 200, gateway.status(id));
    }
  } else if (rest === "/messages" && req.method === "POST") {
    const { to, text, document } = await body(req);
    if (typeof to !== "string" || !/^[0-9]{8,15}$/.test(to) || typeof text !== "string" || !text.trim() || text.length > 4096) {
      throw new GatewayError(400, "BAD_MESSAGE");
    }
    return json(res, 202, await gateway.send(id, to, text, document === undefined ? undefined : attachment(document)));
  } else if (mediaId && req.method === "GET") {
    const media = await gateway.media(id, mediaId, Number(url.searchParams.get("maxBytes")) || 0);
    res.writeHead(200, { "content-type": media.contentType });
    res.end(media.bytes);
    return;
  }
  throw new GatewayError(405, "METHOD_NOT_ALLOWED");
}

export function gatewayServer(gateway: Gateway, secret: string, onError: (e: unknown) => void): Server {
  return createServer((req, res) => {
    handle(gateway, secret, req, res).catch((e: unknown) => {
      if (e instanceof GatewayError) return json(res, e.status, { code: e.code });
      onError(e);
      json(res, 500, { code: "FAILED" });
    });
  });
}
