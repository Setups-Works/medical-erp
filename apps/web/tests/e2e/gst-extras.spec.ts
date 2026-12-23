import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** GST-12/13/14 and CMP-02 on the MSW mocks. */
const narrow = async (page: import("@playwright/test").Page) => {
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  await page.setViewportSize({ width: 1280, height: 800 });
};

test("reverse charge, IMS, annual summary and Schedule X", async ({ page }) => {
  await signUpThroughForm(page);
  const main = page.getByRole("main");
  await page.goto("/gst/rcm/");
  await page.getByRole("button", { name: "Post self-invoice" }).click();
  await expect(page.getByTestId("rcm-form")).toContainText("Enter the supplier.");
  await narrow(page);
  await page.goto("/gst/ims/");
  await expect(main).toContainText("Acme");
  await narrow(page);
  await page.goto("/gst/gstr-9/");
  await expect(main).toContainText("Supplies to consumers");
  const download = page.waitForEvent("download");
  await page.getByRole("button", { name: "Download CSV" }).click();
  expect((await download).suggestedFilename()).toContain("gstr9-");
  await narrow(page);
  await page.goto("/compliance/registers/x/");
  await expect(page.getByTestId("schedule-x")).toContainText("RX-9");
  await narrow(page);
});
