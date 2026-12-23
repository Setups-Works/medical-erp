import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** /onboarding/books (ACX-11, ACX-15) on the MSW mocks: the chart can be renamed, banks, GST and openings are on the page. */
test.describe("books setup", () => {
  test.beforeEach(async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/onboarding/books/");
  });

  test("shows the chart of accounts and renames a ledger from the keyboard", async ({ page }) => {
    await page.getByTestId("chart").getByText("Cash-in-hand", { exact: true }).click();
    await page.getByRole("button", { name: "Rename Petty Cash" }).focus();
    await page.keyboard.press("Enter");
    await page.getByRole("dialog").getByRole("textbox", { name: "Name" }).fill("");
    await page.getByRole("dialog").getByRole("button", { name: "Save" }).click();
    await expect(page.getByText("Enter a name.")).toBeVisible();
    await page.getByRole("dialog").getByRole("textbox", { name: "Name" }).fill("Cash");
    await page.keyboard.press("Enter");
    await expect(page.getByText("There is already one with this name.")).toBeVisible();
    await page.getByRole("dialog").getByRole("textbox", { name: "Name" }).fill("Counter change");
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("chart-ledger").filter({ hasText: "Counter change" })).toBeVisible();
  });

  test("has bank accounts, GST registration and opening balances, and fits a phone", async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 812 });
    await expect(page.getByTestId("bank-accounts")).toBeVisible();
    await expect(page.getByTestId("books-gst")).toBeVisible();
    await expect(page.getByRole("link", { name: "Import opening balances" })).toBeVisible();
    await expect(page.getByTestId("chart")).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
