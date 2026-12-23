import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** CMP-10 and ADM-01 on the MSW mocks. */
const narrow = async (page: import("@playwright/test").Page) => {
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  await page.setViewportSize({ width: 1280, height: 800 });
};

test("controlled stock register and payment link keys", async ({ page }) => {
  await signUpThroughForm(page);
  const main = page.getByRole("main");
  await page.goto("/compliance/controlled-stock/");
  await expect(main).toContainText("Alpraz 0.5");
  const download = page.waitForEvent("download");
  await page.getByRole("button", { name: "Download CSV" }).click();
  expect((await download).suggestedFilename()).toBe("controlled-stock.csv");
  await narrow(page);
  await page.goto("/admin/integrations/");
  await page.getByRole("button", { name: "Save keys" }).click();
  await expect(main).toContainText("Enter the key secret.");
  await page.getByLabel("Key id").fill("rzp_test_abc123456");
  await page.getByLabel("Key secret").fill("secret");
  await page.getByRole("button", { name: "Save keys" }).click();
  await page.getByRole("button", { name: "Test payment keys" }).click();
  await expect(main).toContainText("Last worked");
  await narrow(page);
});
