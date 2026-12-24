import pino from "pino";
import { apiReporter } from "./reporter.ts";
import { gatewayServer } from "./server.ts";
import { Sessions } from "./sessions.ts";

function required(name: string): string {
  const value = process.env[name]?.trim();
  if (!value) throw new Error(`Set ${name}.`);
  return value;
}

const logger = pino({ level: process.env.LOG_LEVEL ?? "info" });
const secret = required("MENO_WHATSAPP_GATEWAY_SECRET");
if (secret.length < 32) throw new Error("MENO_WHATSAPP_GATEWAY_SECRET must be at least 32 characters.");
const key = Buffer.from(required("MENO_WHATSAPP_SESSION_KEY"), "base64");

const sessions = new Sessions({
  dataDir: process.env.MENO_WHATSAPP_DATA_DIR ?? "./data",
  key,
  gapMs: Number(process.env.MENO_WHATSAPP_SEND_GAP_MS ?? 3000),
  maxQueue: Number(process.env.MENO_WHATSAPP_MAX_QUEUE ?? 1000),
  report: apiReporter(required("MENO_API_URL").replace(/\/$/, ""), secret, (message) => logger.warn(message)),
  logger,
});

const port = Number(process.env.PORT ?? 8090);
gatewayServer(sessions, secret, (e) => logger.error({ err: e }, "request failed")).listen(port, () => logger.info({ port }, "WhatsApp gateway listening"));
void sessions.restore();
