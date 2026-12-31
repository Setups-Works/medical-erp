import type { HeldBillHoldRequest, OfflineCatalogue, OfflineExtras } from "@marunthagam/api-client";

/** What the computer keeps: the counter's copy and, from a server that sends them, numbers, customers and recent bills (ADR-0034). */
export type OfflineCopy = OfflineCatalogue & { extras?: OfflineExtras };

/** A document waiting to be sent. */
export type WaitingBill = { key: string; payload: string; issuedAt?: string };

/** A bill put on hold without a connection; it goes to the held bills when the connection returns. */
export type LocalHeld = { key: string; tenantId: string; heldAt: string; request: HeldBillHoldRequest; customer: { id: string; name: string; phone?: string } };
