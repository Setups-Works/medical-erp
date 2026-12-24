import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** /help (ADM-11) on the MSW mocks. */
test("searches help and opens a ticket", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/help/");
  await expect(page.getByRole("heading", { level: 1, name: "Help & support" })).toBeVisible();
  await expect(page.getByText("Correct a posted bill")).toBeVisible();
  await page.getByLabel("Search help").fill("zzz");
  await expect(page.getByText("No article matches.")).toBeVisible();
  const form = page.getByTestId("new-ticket");
  await form.getByLabel("Subject").fill("Printer does not print");
  await form.getByLabel("Priority").click();
  await page.getByRole("option", { name: "High" }).click();
  await form.getByLabel("What happened").fill("Nothing comes out.");
  await form.getByRole("button", { name: "Send to Marunthagam" }).click();
  await expect(page.getByTestId("ticket-row")).toContainText("Printer does not print");
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
