import { expect, test } from "@playwright/test";

/** License console (LIC-02, LIC-08) on the MSW mocks: staff sign in and reach the console. */
test("staff see the license console", async ({ page }) => {
  await page.goto("/platform/login/");
  await page.getByLabel("Email").fill("admin@meno.test");
  await page.getByLabel("Password", { exact: true }).fill("platform-pass-12");
  await page.getByRole("button", { name: "Sign in" }).click();
  await page.goto("/platform/licenses/");
  await expect(page.getByRole("heading", { level: 1, name: "License console" })).toBeVisible();
  await page.getByTestId("billing-open").click();
  await expect(page.getByTestId("billing-profile")).toBeVisible();
});

test("the issue form's checkboxes can be changed", async ({ page }) => {
  await page.goto("/platform/login/");
  await page.getByLabel("Email").fill("admin@meno.test");
  await page.getByLabel("Password", { exact: true }).fill("platform-pass-12");
  await page.getByRole("button", { name: "Sign in" }).click();
  await page.goto("/platform/licenses/");
  await page.getByTestId("license-add").click();
  const trial = page.getByLabel("Trial license");
  const email = page.getByLabel("Email the key to the buyer");
  await expect(trial).not.toBeChecked();
  await expect(email).toBeChecked();
  await trial.check();
  await email.uncheck();
  await expect(trial).toBeChecked();
  await expect(email).not.toBeChecked();
});
