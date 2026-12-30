import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** ADM-01 /admin/integrations on the MSW mocks. */
test("shows each connection and what is not available", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/admin/integrations/");
  await expect(page.getByTestId("integration-WhatsApp Business")).toContainText("Not set up");
  await expect(page.getByTestId("integration-Payment links")).toContainText("The Razorpay QR opens");
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});

test("keeps the GST provider's extra headers without showing their values", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/admin/integrations/");
  const card = page.getByTestId("integration-gsp");
  await page.getByTestId("gsp-einvoiceUrl").fill("https://gsp.example.com/invoice");
  await page.getByTestId("gsp-authHeader").fill("x-auth-token");
  await page.getByTestId("gsp-key").fill("not-a-real-key");
  await page.getByTestId("gsp-header-add").click();
  await page.getByTestId("gsp-header-name").fill("gstin");
  await page.getByTestId("gsp-save").click();
  await expect(card).toContainText("Enter the value.");
  await page.getByTestId("gsp-header-value").fill("33ABCDE1234F1Z7");
  await page.getByTestId("gsp-save").click();
  await expect(card).toContainText("leave empty to keep");
  await expect(page.getByTestId("gsp-header-name")).toHaveValue("gstin");
  await expect(page.getByTestId("gsp-header-value")).toHaveValue("");
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
