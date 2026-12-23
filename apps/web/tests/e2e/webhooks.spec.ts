import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Webhooks (/admin/webhooks, ADM-12) on the MSW mocks. Fake data only. */
test("adds a webhook, shows the secret once, tests, resends, switches off and removes it", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/admin/webhooks/");
  await expect(page.getByRole("heading", { level: 1, name: "Webhooks" })).toBeVisible();
  await page.getByRole("button", { name: "New webhook" }).click();
  const form = page.getByTestId("webhook-form");
  await form.getByRole("button", { name: "Add the webhook" }).click();
  await expect(form).toContainText("Give the webhook a name.");
  await expect(form).toContainText("Choose at least one thing to send.");
  await form.getByLabel(/^Name/).fill("Web shop");
  await form.getByLabel(/^Address/).fill("http://shop.example.com/hooks");
  await form.getByRole("checkbox", { name: /A sales bill was saved/ }).check();
  await form.getByRole("button", { name: "Add the webhook" }).click();
  await expect(form).toContainText("Use an https address.");
  await form.getByLabel(/^Address/).fill("https://shop.example.com/hooks");
  await form.getByRole("button", { name: "Add the webhook" }).click();
  await expect(page.getByTestId("webhook-secret")).toContainText("whsec_");
  await page.getByRole("button", { name: "I have saved it" }).click();
  await expect(page.getByTestId("webhook-secret")).toHaveCount(0);

  const row = page.getByRole("row", { name: /Web shop/ });
  await row.press("Enter");
  const messages = page.getByTestId("webhook-messages");
  await expect(messages).toContainText("The program answered 500.");
  await messages.getByRole("button", { name: "Send again" }).click();
  await expect(messages).not.toContainText("The program answered 500.");
  await page.getByRole("button", { name: "Send a test" }).click();
  await expect(messages).toContainText("Test message");
  await expect(messages.getByText("Received")).toHaveCount(2, { timeout: 15_000 });

  await page.getByRole("button", { name: "Change" }).click();
  await page.getByRole("checkbox", { name: "Switched on" }).uncheck();
  await page.getByRole("button", { name: "Save" }).click();
  await expect(row).toContainText("Off");
  await row.press("Enter");
  await expect(page.getByRole("button", { name: "Send a test" })).toBeDisabled();
  await page.getByRole("button", { name: "Remove" }).click();
  await page.getByRole("button", { name: "Remove" }).last().click();
  await expect(page.getByText("No webhooks yet.")).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
