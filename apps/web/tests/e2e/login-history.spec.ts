import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** /admin/login-history (ADM-05) on the MSW mocks: own sessions, sign the others out, the sign-in history and its filter. */
test("shows sign-ins and signs other sessions out", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/admin/login-history/");
  await expect(page.getByRole("heading", { level: 1, name: "Login history" })).toBeVisible();
  await expect(page.getByTestId("session-row")).toHaveCount(2);
  await page.getByRole("button", { name: "Sign out all other sessions" }).click();
  await expect(page.getByTestId("session-row")).toHaveCount(1);

  const history = page.getByTestId("login-history");
  await expect(history.getByTestId("login-row").first()).toBeVisible();
  await history.getByRole("radio", { name: "Signed out everywhere" }).click();
  await expect(history).toContainText("Nothing in this period.");

  await page.setViewportSize({ width: 375, height: 812 });
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
});
