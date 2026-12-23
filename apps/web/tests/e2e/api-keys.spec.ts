import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** API keys (/admin/api-keys, ADM-12) on the MSW mocks. Fake data only. */
test("makes a key, shows the secret once, changes and revokes it", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/admin/api-keys/");
  await expect(page.getByRole("heading", { level: 1, name: "API keys" })).toBeVisible();
  await page.getByRole("button", { name: "New key" }).click();
  const form = page.getByTestId("api-key-form");
  await form.getByRole("button", { name: "Make the key" }).click();
  await expect(form).toContainText("Give the key a name.");
  await expect(form).toContainText("Choose at least one thing the key may do.");
  await form.getByLabel(/^Name/).fill("Stock screen");
  await form.getByRole("checkbox", { name: /Read stock/ }).check();
  await form.getByLabel("Only from these addresses").fill("shop.example");
  await form.getByRole("button", { name: "Make the key" }).click();
  await expect(form).toContainText("Enter IP addresses like");
  await form.getByLabel("Only from these addresses").fill("203.0.113.0/24");
  await form.getByRole("button", { name: "Make the key" }).click();
  await expect(page.getByTestId("api-key-secret")).toContainText("msk_");
  await page.getByRole("button", { name: "I have saved it" }).click();
  await expect(page.getByTestId("api-key-secret")).toHaveCount(0);

  await page.getByRole("row", { name: /Stock screen/ }).press("Enter");
  await expect(page.getByTestId("api-key-details")).toContainText("grant_type=client_credentials");
  await page.getByRole("button", { name: "Change" }).click();
  await page.getByTestId("api-key-form").getByLabel(/^Calls a minute/).fill("120");
  await page.getByRole("button", { name: "Save" }).click();
  await page.getByRole("row", { name: /Stock screen/ }).press("Enter");
  await expect(page.getByTestId("api-key-details")).toContainText("120");
  await page.getByRole("button", { name: "Revoke" }).click();
  await page.getByRole("button", { name: "Revoke" }).last().click();
  await expect(page.getByRole("row", { name: /Stock screen/ })).toContainText("Revoked");
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
