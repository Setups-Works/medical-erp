import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** /admin/sandbox (PLT-38) on the MSW mocks. */
test("creates the practice copy", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/admin/sandbox/");
  const form = page.getByTestId("sandbox-form");
  await form.getByRole("button", { name: "Create practice copy" }).click();
  await expect(form).toContainText("Enter an email address.");
  await form.getByLabel("Email for the practice copy").fill("practice@example.test");
  await form.getByLabel("Mobile number").fill("9000012345");
  await form.getByLabel("Password").fill("practice-mock-1234");
  await form.getByRole("checkbox").check();
  await form.getByRole("button", { name: "Create practice copy" }).click();
  await expect(page.getByTestId("sandbox-exists")).toContainText("practice@example.test");
  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
