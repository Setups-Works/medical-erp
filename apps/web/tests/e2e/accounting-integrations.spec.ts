import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** ACC-10 / INT-15 /admin/integrations/accounting on the MSW mocks. */
test("downloads Tally ledgers and validates the Zoho form", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/admin/integrations/accounting/");
  await expect(page.getByTestId("zoho-state")).toContainText("Not connected");
  const download = page.waitForEvent("download");
  await page.getByRole("button", { name: "Download ledgers" }).click();
  expect((await download).suggestedFilename()).toBe("tally-ledgers.xml");
  const form = page.getByTestId("zoho-form");
  await form.getByRole("button", { name: "Save connection" }).click();
  await expect(form).toContainText("Enter the client ID.");
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
