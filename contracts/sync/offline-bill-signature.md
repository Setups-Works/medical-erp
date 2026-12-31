# Offline bill signature (SEC-02, ADR-0016), version 1

A counter PC signs each bill it makes without the server.

- Key: Ed25519, one per device. The private key stays on the computer, encrypted by the OS keystore. The public key is
  sent as base64 X.509 (SPKI DER) with `PUT /api/v1/sync/devices/{id}/key`.
- Signed bytes (UTF-8), five parts joined by one `\n`:

```
meno-offline-bill/v1
<device id>
<bill key (UUID, also its Idempotency-Key)>
<issued at, exactly as sent (ISO-8601 UTC)>
<payload: the POS bill request as the exact JSON text that is sent>
```

- The payload is signed and sent as the same string, so no canonical JSON step is needed.
- The payload may hold `"offline": {"priced": true|false, "total": "224.00", "docNo": "D1/26-27/00001", "lines": […]}`: whether the counter priced it from its offline copy, what the customer paid, the number the computer printed, and the lines as sold (for returns on the same computer; the server ignores them). It is inside the signed bytes.
- A sales return is signed the same way. Its payload has `"kind": "RETURN"`, `branchId`, `invoiceId` or `billKey`, `reasonCode`, `returnLines: [{lineNo, qty, saleable}]` and `offline: {total, docNo}`.
- Signature: base64. Sent with `POST /api/v1/pos/offline-bills`.

`offline-bill-vector.json` is checked by the server (`OfflineSignatureTest`) and the desktop app (`signing.test.ts`).
Never change it silently; a new format is a new version line.
