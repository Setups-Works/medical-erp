import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** ENG-01 /admin/integrations/whatsapp on the MSW mocks. */
test("says when WhatsApp is not connected and cannot send", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/admin/integrations/whatsapp/");
  await expect(page.getByTestId("whatsapp-state")).toContainText("not connected");
  await expect(page.getByTestId("campaign-form").getByRole("button", { name: "Send campaign" })).toBeDisabled();
  await expect(page.getByTestId("connection-state")).toContainText("Not set up");
  const form = page.getByTestId("connection-form");
  await form.getByRole("button", { name: "Save connection" }).click();
  await expect(form).toContainText("Enter the access token.");
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
