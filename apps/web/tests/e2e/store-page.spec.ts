import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Store page (/store/, OMN-01) on the MSW mocks. Fake data only. */
test("anyone sees a published shop page", async ({ page }) => {
  await page.goto("/store/?s=sample-medicals");
  await expect(page.getByTestId("store-page")).toContainText("Open now");
  await expect(page.getByText("Sunday").locator("..")).toContainText("Closed");
  await page.getByRole("button", { name: "Open WhatsApp" }).click();
  await expect(page.getByText("Write what you need.")).toBeVisible();
});

test("the owner sets up a page", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/admin/branches/");
  await page.getByRole("button", { name: /^Store page of/ }).first().click();
  const form = page.getByTestId("store-page-form");
  await form.getByLabel(/^Page address/).fill("taken");
  await form.getByLabel("Monday", { exact: true }).fill("9 to 5");
  await form.getByRole("button", { name: "Save" }).click();
  await expect(form).toContainText("Write it like 09:00-13:00");
  await form.getByLabel("Monday", { exact: true }).fill("09:00-21:00");
  await form.getByRole("button", { name: "Use Monday for every day" }).click();
  await form.getByRole("button", { name: "Save" }).click();
  await expect(form).toContainText("Another shop uses this page address.");
  await form.getByLabel(/^Page address/).fill("sample-medicals");
  await form.getByRole("button", { name: "Save" }).click();
  await expect(form).toBeHidden();
});
