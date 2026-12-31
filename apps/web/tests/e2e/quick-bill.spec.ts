import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Quick billing on a phone (MOB-06) on the MSW mocks. The Bluetooth printer is a stand-in for Web Bluetooth and "no
 * connection" is every /api/ call failing while the flag is set. Synthetic medicines only.
 */
const noSideScroll = () => document.documentElement.scrollWidth - document.documentElement.clientWidth;

async function phoneDevices(page: Page, bluetooth: boolean) {
  await page.addInitScript((withPrinter) => {
    const printed: number[] = [];
    Object.assign(window, { e2ePrinted: printed });
    const characteristic = { properties: { write: true }, writeValueWithResponse: async (v: Uint8Array) => void printed.push(...v), writeValueWithoutResponse: async () => {} };
    const server = { connected: true, getPrimaryService: async () => ({ getCharacteristic: async () => characteristic }) };
    Object.defineProperty(Navigator.prototype, "bluetooth", { get: () => (withPrinter ? { requestDevice: async () => ({ name: "Pocket printer", gatt: { connected: false, connect: async () => server } }) } : undefined), configurable: true });
    const real = window.fetch.bind(window);
    window.fetch = (input, init) => {
      const url = input instanceof Request ? input.url : String(input);
      return localStorage.getItem("e2e.cut") && url.includes("/api/") ? Promise.reject(new TypeError("Failed to fetch")) : real(input, init);
    };
  }, bluetooth);
}

async function open(page: Page) {
  await signUpThroughForm(page);
  await page.goto("/sales/quick-bill/");
  await expect(page.getByTestId("quick-search")).toBeVisible();
}

async function addByBarcode(page: Page) {
  await page.getByTestId("quick-search").fill("8901234567890");
  await page.getByTestId("quick-search").press("Enter");
  await expect(page.getByTestId("quick-line")).toHaveCount(1);
}

test.describe("Quick billing on a phone", () => {
  test.beforeEach(({ page }) => {
    // Sign-up and two cold routes on a dev server.
    test.slow();
    void page;
  });

  test("scan, pay by cash and print on the Bluetooth printer, by keyboard", async ({ page }, info) => {
    if (info.project.name === "phone") await page.setViewportSize({ width: 375, height: 740 });
    await phoneDevices(page, true);
    await open(page);
    await addByBarcode(page);
    await page.getByTestId("quick-qty").fill("2");
    await expect(page.getByTestId("quick-total")).toHaveText(/224\.00/);
    await page.getByTestId("quick-received").fill("300");
    expect(await page.evaluate(noSideScroll)).toBeLessThanOrEqual(0);
    await page.keyboard.press("F10");

    await expect(page.getByTestId("quick-done")).toContainText("76.00");
    await page.getByTestId("quick-bluetooth").click();
    await expect(page.getByTestId("quick-print-status")).toContainText("Pocket printer");
    const sent = await page.evaluate(() => String.fromCharCode(...(window as unknown as { e2ePrinted: number[] }).e2ePrinted));
    expect(sent.startsWith("\x1b@")).toBe(true);
    expect(sent).toContain("TAX INVOICE");
    await page.getByTestId("quick-new-bill").press("Enter");
    await expect(page.getByTestId("quick-empty")).toBeVisible();
    await expect(page.getByTestId("quick-search")).toBeFocused();
  });

  test("UPI through Razorpay: Save opens the QR and the bill saves itself once paid", async ({ page }) => {
    await phoneDevices(page, false);
    await open(page);
    await page.evaluate(() => fetch("/api/v1/payment-gateway", { method: "PUT", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ keyId: "rzp_test_synthetic1", keySecret: "synthetic", enabled: true }) }));
    await addByBarcode(page);
    await page.getByRole("button", { name: "UPI", exact: true }).click();
    await expect(page.getByTestId("pos-razorpay-ask")).toBeEnabled();
    const posted = page.waitForRequest((r) => r.url().endsWith("/api/v1/pos/bills") && r.method() === "POST");
    await page.getByTestId("quick-save").click();
    await expect(page.getByTestId("pos-razorpay-qr")).toBeInViewport({ ratio: 1 });
    expect(await page.evaluate(noSideScroll)).toBeLessThanOrEqual(0);
    expect((await posted).postDataJSON().payments).toEqual([{ tender: "UPI", amount: "112.00", reference: "pay_synthetic0001" }]);
    await expect(page.getByTestId("quick-done")).toBeVisible();
  });

  test("without Bluetooth it says so and offers print and share; dark mode fits", async ({ page }) => {
    await page.emulateMedia({ colorScheme: "dark" });
    await phoneDevices(page, false);
    await open(page);
    await page.getByTestId("quick-search").fill("acme");
    await page.getByTestId("quick-result").first().click();
    await expect(page.getByTestId("quick-total")).toHaveText(/112\.00/);
    await page.getByTestId("quick-save").click();
    await expect(page.getByTestId("quick-no-bluetooth")).toBeVisible();
    await expect(page.getByTestId("quick-phone-print")).toBeVisible();
    await expect(page.getByTestId("quick-share")).toBeVisible();
    expect(await page.evaluate(noSideScroll)).toBeLessThanOrEqual(0);
  });

  test("a priced bill that can't be sent is kept on the phone and saved when the connection returns", async ({ page }) => {
    await phoneDevices(page, false);
    await open(page);
    await addByBarcode(page);
    await expect(page.getByTestId("quick-total")).toHaveText(/112\.00/);
    await page.evaluate(() => localStorage.setItem("e2e.cut", "1"));
    await page.getByTestId("quick-save").click();
    await expect(page.getByTestId("quick-kept")).toContainText("112.00");
    await expect(page.getByTestId("quick-waiting-bill")).toHaveCount(1);
    const stored = await page.evaluate(() => localStorage.getItem("meno.quickbill.queue"));
    expect(stored).toContain("a1000000-0000-4000-8000-000000000001");
    expect(stored).not.toContain("customerName");

    await page.evaluate(() => localStorage.removeItem("e2e.cut"));
    await page.evaluate(() => window.dispatchEvent(new Event("online")));
    await expect(page.getByTestId("quick-waiting")).toHaveCount(0, { timeout: 20_000 });
    expect(await page.evaluate(() => localStorage.getItem("meno.quickbill.queue"))).toBeNull();
  });
});
