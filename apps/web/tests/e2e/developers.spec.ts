import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Developer portal (/developers, INT-16) on the MSW mocks. Fake data only. */
test("shows the first steps, the calls, the messages and the practice copy", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/developers/");
  await page.getByTestId("tile-link-webhooks").click();
  await page.getByRole("button", { name: "New webhook" }).click();
  await page.getByLabel(/^Name/).fill("Web shop");
  await page.getByLabel(/^Address/).fill("https://shop.example.com/hooks");
  await page.getByRole("checkbox", { name: /A sales bill was saved/ }).check();
  await page.getByRole("button", { name: "Add the webhook" }).click();
  await expect(page.getByTestId("webhook-secret")).toBeVisible();

  await page.goBack();
  await expect(page.getByRole("heading", { level: 1, name: "Developer portal" })).toBeVisible();
  await expect(page.getByLabel("Example calls")).toContainText("grant_type=client_credentials");
  await expect(page.getByTestId("tile-webhooks")).toContainText("1");

  await page.getByRole("tab", { name: "Calls" }).click();
  await page.getByLabel("Search calls").fill("add medicine");
  await page.getByRole("button", { name: /POST.*Add a medicine/ }).click();
  await expect(page.getByTestId("call-details")).toContainText("Idempotency-Key");
  await expect(page.getByTestId("call-details")).toContainText("CATALOG_ITEM_DUPLICATE");
  await page.keyboard.press("Escape");
  const download = page.waitForEvent("download");
  await page.getByRole("button", { name: "Download OpenAPI file" }).click();
  expect((await download).suggestedFilename()).toBe("marunthagam-api-v1.json");

  await page.getByRole("tab", { name: "Webhook messages" }).click();
  const messages = page.getByTestId("portal-messages");
  await expect(messages).toContainText("The program answered 500.");
  await messages.getByRole("button", { name: "Send again" }).click();
  await expect(messages).toContainText("Received", { timeout: 15_000 });

  await page.getByRole("tab", { name: "Practice copy" }).click();
  await expect(page.getByTestId("portal-practice")).toContainText("Make the practice copy");
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
