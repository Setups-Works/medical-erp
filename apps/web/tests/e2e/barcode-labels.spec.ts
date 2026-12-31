import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Barcode label printing (INV-15) on the MSW mocks: pick a medicine, a batch and a barcode, see the preview, print.
 * The print window itself is the browser's and is not driven: the spec checks what is sent to it (the hidden print
 * frame) and the screen around it. Synthetic medicines only.
 */
test.describe("print barcode labels", () => {
  test("owner previews and prints labels for a medicine with a batch", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/barcodes/");
    await page.getByRole("tab", { name: "Print labels" }).click();
    await expect(page.getByTestId("print-labels")).toBeVisible();
    await expect(page.getByText("needs the Marunthagam desktop app")).toBeVisible();

    // Nothing to preview until a medicine is chosen.
    await expect(page.getByTestId("label-preview-empty")).toBeVisible();
    await page.getByTestId("label-item-search").fill("Paracetamol 650");
    await expect(page.getByTestId("label-item-results")).toBeVisible();
    await page.getByTestId("label-item-search").press("Enter");
    await expect(page.getByTestId("label-item-name")).toContainText("Paracetamol 650 Tablet");

    // Its barcode and one batch with stock are offered; the preview shows the label.
    await expect(page.getByRole("combobox", { name: /^Barcode/ })).toContainText("8901234567890");
    await page.getByRole("combobox", { name: /^Batch/ }).click();
    await page.getByRole("option", { name: /PCM-A1/ }).click();
    const label = page.getByTestId("label-preview-item").first();
    await expect(label).toContainText("Paracetamol 650 Tablet");
    await expect(label).toContainText("Batch PCM-A1");
    await expect(label).toContainText("MRP ₹2.50");
    await expect(label.locator("svg[data-symbol='EAN13']")).toBeVisible();

    // The count is checked against the job limit from the API.
    await page.getByTestId("label-count").fill("500");
    await page.getByTestId("label-print").click();
    await expect(page.getByText("Enter a whole number of labels from 1 to 200.")).toBeVisible();
    await expect(page.getByTestId("label-sent")).toHaveCount(0);

    // At least one field must stay on.
    await page.getByTestId("label-count").fill("8");
    await expect(page.getByTestId("label-preview-item")).toHaveCount(6);
    await expect(page.getByText("Showing 6 of 8 labels")).toBeVisible();
    for (const f of ["NAME", "PACK", "BATCH", "EXPIRY", "MRP", "BARCODE_TEXT"]) await page.getByTestId(`label-field-${f}`).uncheck();
    await expect(page.getByTestId("label-preview-empty")).toContainText("Choose what to show");
    await page.getByTestId("label-print").click();
    await expect(page.getByText("Choose at least one thing to show on the label.")).toBeVisible();
    await page.getByTestId("label-field-NAME").check();
    await page.getByTestId("label-field-BARCODE_TEXT").check();

    // The size is from the API list; the first one is chosen until another is picked.
    await expect(page.getByRole("combobox", { name: /^Label size/ })).toContainText("38 x 25 mm");
    await page.getByRole("combobox", { name: /^Label size/ }).click();
    await page.getByRole("option", { name: /50 x 25 mm/ }).click();

    // The screen removes the frame when printing ends, which a headless browser can report at once: keep the print
    // dialog from running so the frame stays to be checked.
    await page.evaluate(() => {
      const own = Object.getOwnPropertyDescriptor(HTMLIFrameElement.prototype, "contentWindow")!;
      Object.defineProperty(HTMLIFrameElement.prototype, "contentWindow", {
        configurable: true,
        get() {
          const win = own.get!.call(this) as Window | null;
          if (win) win.print = () => {};
          return win;
        },
      });
    });
    // Print: a hidden frame holds only the 8 labels, with the page the size of one label.
    await page.getByTestId("label-print").click();
    await expect(page.getByTestId("label-sent")).toBeVisible();
    const frame = page.frames().find((f) => f !== page.mainFrame() && f.url() === "about:blank");
    expect(frame).toBeDefined();
    await expect(frame!.locator("svg[data-symbol='EAN13']")).toHaveCount(8);
    await expect(frame!.locator("body")).toContainText("Paracetamol 650 Tablet");
    expect(await frame!.evaluate(() => document.querySelector("style")?.textContent ?? "")).toContain("size:50mm 25mm");

    // No sideways scroll on the page itself.
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth)).toBe(true);
  });

  test("a QR label, straight to the label printer in the desktop app", async ({ page }) => {
    // The desktop app's bridge, recording what would go to the printer.
    await page.addInitScript(() => {
      const w = window as unknown as { meno: unknown; __jobs: unknown[]; __printerOk: boolean };
      w.__jobs = [];
      w.__printerOk = false;
      w.meno = {
        hardware: {
          get: async () => ({ drawer: { kind: "off" }, display: { kind: "off" }, label: { kind: "network", host: "192.168.1.60", dotsPerMm: 8, paper: "gap" } }),
          set: async (c: unknown) => c,
          openDrawer: async () => ({ ok: true }),
          display: async () => ({ ok: true }),
          printLabels: async (job: { width: number; height: number; bits: Uint8Array; count: number }) => {
            w.__jobs.push({ width: job.width, height: job.height, bytes: job.bits.length, count: job.count, black: job.bits.reduce((n, b) => n + b.toString(2).replaceAll("0", "").length, 0) });
            return { ok: w.__printerOk };
          },
        },
      };
    });
    await signUpThroughForm(page);
    await page.goto("/masters/barcodes/");
    await page.getByRole("tab", { name: "Print labels" }).click();
    await expect(page.getByTestId("label-how")).toContainText("straight to the label printer");
    await page.getByTestId("label-item-search").fill("Paracetamol 650");
    await expect(page.getByTestId("label-item-results")).toBeVisible();
    await page.getByTestId("label-item-search").press("Enter");
    await page.getByRole("combobox", { name: /^Print the code as/ }).click();
    await page.getByRole("option", { name: "QR code" }).click();
    await expect(page.getByTestId("label-preview-item").first().locator("svg[data-symbol='QR']")).toBeVisible();
    await page.getByTestId("label-count").fill("3");

    // The printer does not answer: say so, and nothing claims to be printed.
    await page.getByTestId("label-print").click();
    await expect(page.getByTestId("label-direct-error")).toContainText("didn't answer");
    await expect(page.getByTestId("label-sent")).toHaveCount(0);
    await page.evaluate(() => ((window as unknown as { __printerOk: boolean }).__printerOk = true));
    await page.getByTestId("label-print").click();
    await expect(page.getByTestId("label-sent")).toHaveText("Sent to the printer.");
    await expect(page.getByTestId("label-direct-error")).toHaveCount(0);

    // 38 x 25 mm at 8 dots per mm, with ink on it.
    const jobs = await page.evaluate(() => (window as unknown as { __jobs: { width: number; height: number; bytes: number; count: number; black: number }[] }).__jobs);
    expect(jobs).toHaveLength(2);
    expect(jobs[1]).toMatchObject({ width: 304, height: 200, bytes: 38 * 200, count: 3 });
    expect(jobs[1]!.black).toBeGreaterThan(1000);
    expect(jobs[1]!.black).toBeLessThan(304 * 200 / 2);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth)).toBe(true);
  });

  test("a medicine with no barcode can get an own-label one, drawn as Code 128 or EAN-13", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/barcodes/");
    await page.getByRole("tab", { name: "Print labels" }).click();
    await page.getByTestId("label-item-search").fill("Cetirizine");
    await expect(page.getByTestId("label-item-results")).toBeVisible();
    await page.getByTestId("label-item-search").press("Enter");
    await expect(page.getByTestId("label-no-barcode")).toBeVisible();
    await page.getByTestId("label-make-barcode").click();
    await expect(page.getByRole("combobox", { name: /^Barcode/ })).toContainText("(Own label)");
    await expect(page.getByTestId("label-preview-item").first().locator("svg[data-symbol='EAN13']")).toBeVisible();
    // No batch chosen: the label has no batch, expiry or MRP and says so.
    await expect(page.getByText("Pick a batch to fill in the batch no, expiry and MRP.")).toBeVisible();
  });

  test("the label options can't be loaded", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.labels", "error"));
    await page.goto("/masters/barcodes/");
    await page.getByRole("tab", { name: "Print labels" }).click();
    await expect(page.getByText("Something went wrong on our side")).toBeVisible();
    await expect(page.getByRole("button", { name: "Try again" })).toBeVisible();
  });
});
