import type { Tint } from "@marunthagam/ui";

export const KEY_STATUS: Record<string, { label: string; tint: Tint; note?: string }> = {
  ACTIVE: { label: "Working", tint: "green" },
  EXPIRED: { label: "Expired", tint: "amber", note: "Give it a later expiry date to use it again." },
  OWNER_LEFT: { label: "Stopped", tint: "amber", note: "The person who made this key was deactivated. Make a new key." },
  REVOKED: { label: "Revoked", tint: "slate" },
};

/** The two calls a developer needs first. The secret stays a placeholder so nobody pastes a real one from here. */
export const tokenExample = (origin: string, clientId: string, path: string) =>
  `curl -u "${clientId}:YOUR_SECRET" -d grant_type=client_credentials \\\n  ${origin}/api/v1/oauth/token\n\ncurl -H "Authorization: Bearer ACCESS_TOKEN" \\\n  ${origin}${path}`;

export const MESSAGE_STATUS: Record<string, { label: string; tint: "green" | "amber" | "red" }> = {
  WAITING: { label: "Waiting", tint: "amber" },
  DELIVERED: { label: "Received", tint: "green" },
  FAILED: { label: "Failed", tint: "red" },
};

/** What the receiving program gets, so its builder can check the signature. */
export const messageExample = (event: string, path: string) =>
  [
    `X-Meno-Event: ${event}`,
    "X-Meno-Signature: t=1767000000,v1=<signature>",
    "",
    JSON.stringify({ id: "<message id>", type: event, occurredAt: "2026-01-01T10:00:00Z", recordId: "<record id>", path: path.replace("{id}", "<record id>") }, null, 2),
  ].join("\n");
