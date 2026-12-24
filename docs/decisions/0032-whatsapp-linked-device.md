# ADR-0032: A business may send WhatsApp through its own linked phone

**Status:** Accepted (owner request, 24-12-2026)

## Context
The Meta Cloud API needs a business account, approved templates and a fee per message. Some shops want to use the WhatsApp number they already have.

## Decision
- Each business chooses: **Cloud API** (official, default) or **linked phone** (linked like WhatsApp Web by scanning a QR code).
- The linked phone runs in `apps/whatsapp-gateway`, a small Node service using Baileys (MIT). Baileys has no Java equivalent we would trust, and an unofficial protocol library should not live inside `marunthagam-api`.
- The gateway is a transport only: no business rules and no database. `marunthagam-api` keeps the choice, consent, limits and history.
- API to gateway: bearer secret. Gateway to API: HMAC-signed reports. The phone's keys are AES-256-GCM encrypted on the gateway's disk.
- **Off by default**: a server must configure the gateway, and each business must accept the risk.

## Consequences
- Using an unofficial client is against WhatsApp's terms. The number can be banned, most likely for bulk or unwanted messages. Sends are paced (3–6 s apart) and capped per day; consent rules are the same as for the Cloud API.
- WhatsApp changes its protocol without notice; the library must be kept up to date.
- One gateway process only (sessions are on its disk and its queue is in memory). A restart loses queued messages; they stay "accepted" and never show as delivered.
- The gateway is a second deployable and needs a persistent disk. On Azure it is its own app on the API's App Service plan: `infrastructure/azure/setup-whatsapp-gateway.sh`, then the same script with `secrets`.

## Running it
`docker compose --profile api --profile whatsapp up -d` with `MENO_WHATSAPP_GATEWAY_URL=http://whatsapp-gateway:8090`, `MENO_WHATSAPP_GATEWAY_SECRET` and `MENO_WHATSAPP_SESSION_KEY` in `.env`. The gateway also reads `MENO_API_URL`, `MENO_WHATSAPP_SEND_GAP_MS` (3000) and `MENO_WHATSAPP_MAX_QUEUE` (1000).
