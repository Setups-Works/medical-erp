import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Screen language (PLT-18): a person switches to Tamil in the account menu and back, on the MSW mocks. Fake data only. */
test("switches the screens to Tamil and back to English", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/admin/company/");
  await expect(page.getByRole("heading", { level: 1, name: "Company profile" })).toBeVisible();
  await page.getByTestId("user-menu").click();
  await page.getByTestId("language-picker").getByRole("combobox").click();
  await page.getByRole("option", { name: /Tamil/ }).click();
  await expect(page.getByRole("heading", { level: 1, name: "நிறுவன விவரம்" })).toBeVisible();
  await expect(page.locator("html")).toHaveAttribute("lang", "ta");
  await expect(page.getByRole("button", { name: "சேமி" })).toBeVisible();
  await page.getByTestId("user-menu").click();
  await page.getByTestId("language-picker").getByRole("combobox").click();
  await page.getByRole("option", { name: "English" }).click();
  await expect(page.getByRole("heading", { level: 1, name: "Company profile" })).toBeVisible();
  await expect(page.locator("html")).toHaveAttribute("lang", "en");
});
