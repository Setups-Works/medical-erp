import { ApiError, createApiClient } from "@marunthagam/api-client";
import { counterBill } from "@marunthagam/billing-engine";
import { loginRequest } from "@marunthagam/validation";

/** A broken workspace link must fail here, not when a screen first needs the package. */
test("billing-engine works out a bill in exact decimals", () => {
  const bill = counterBill({
    mode: "MRP_INCLUSIVE",
    intraState: true,
    roundToRupee: false,
    lines: [{ packRate: "112.00", packMrp: "112.00", qty: "1", gstRate: "12" }],
  });
  expect(bill).toMatchObject({ totals: { taxable: "100.00", cgst: "6.00", sgst: "6.00", grandTotal: "112.00" } });
});

test("validation refuses an empty sign-in", () => {
  expect(loginRequest.safeParse({}).success).toBe(false);
});

test("api-client turns a lost connection into a typed error, also without DOMException", async () => {
  const before = Object.getOwnPropertyDescriptor(globalThis, "DOMException");
  Reflect.deleteProperty(globalThis, "DOMException");
  try {
    const api = createApiClient({
      baseUrl: "https://api.example.com",
      getAccessToken: () => null,
      onSession: () => undefined,
      fetch: () => Promise.reject(new TypeError("Network request failed")),
    });
    const error = await api.get("/api/v1/auth/signup/options").catch((e: unknown) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ status: 0, code: "NETWORK_ERROR" });
  } finally {
    if (before) Object.defineProperty(globalThis, "DOMException", before);
  }
});
