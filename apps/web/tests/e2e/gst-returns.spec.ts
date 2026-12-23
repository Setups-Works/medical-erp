import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** ACX-09, GST-03/04/05/10 on the MSW mocks. */
const narrow = async (page: import("@playwright/test").Page) => {
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  await page.setViewportSize({ width: 1280, height: 800 });
};

test("summary, returns, credit and reconciliation", async ({ page }) => {
  await signUpThroughForm(page);
  const main = page.getByRole("main");
  await page.goto("/gst/");
  await expect(main).toContainText("Payable in cash");
  await page.getByTestId("filing-form").getByRole("button", { name: "Save filing" }).click();
  await expect(page.getByTestId("filing-form")).toContainText("Choose the filing date.");
  await narrow(page);
  await page.goto("/gst/gstr-1/");
  await expect(page.getByTestId("gst-issues")).toContainText("no HSN code");
  const download = page.waitForEvent("download");
  await page.getByRole("button", { name: "Download JSON" }).click();
  expect((await download).suggestedFilename()).toContain("gstr1-");
  await narrow(page);
  await page.goto("/gst/gstr-3b/");
  await expect(page.getByTestId("cash-payable")).toContainText("payable in cash");
  await narrow(page);
  await page.goto("/gst/itc/");
  await expect(main).toContainText("Acme");
  await narrow(page);
  await page.goto("/gst/reconciliation/");
  await page.getByTestId("gstr2b-file").setInputFiles({ name: "2b.json", mimeType: "application/json", buffer: Buffer.from(JSON.stringify({ data: { docdata: { b2b: [{ ctin: "33ABCDE1234F1Z5", inv: [{ inum: "S-1", txval: 100, cgst: 2.5, sgst: 2.5 }] }] } } })) });
  await expect(main).toContainText("Matched 1");
  await narrow(page);
});
