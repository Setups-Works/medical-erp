import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Cash register (/sales/cash-register, POS-14) on the MSW mocks: the counter's transactions for the open shift. Fake data only. */
test.describe("cash register", () => {
  test("shows the open shift's figures and its bills", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/counter-closing/");
    await page.getByTestId("shift-float").fill("1000");
    await page.getByTestId("shift-open").click();
    await expect(page.getByTestId("shift-expected")).toBeVisible();
    await page.goto("/sales/cash-register/");
    await expect(page.getByRole("heading", { level: 1, name: "Cash register" })).toBeVisible();
    await expect(page.getByTestId("reg-list")).toContainText("INV/26-27/00002");
    await expect(page.getByTestId("reg-list")).toContainText("Cash + UPI");
    await expect(page.getByTestId("shift-figures")).toContainText("Expected cash");
  });
});
