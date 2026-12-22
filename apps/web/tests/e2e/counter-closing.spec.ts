import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Counter closing (/sales/counter-closing, POS-14) on the MSW mocks: open with a float, count the drawer by denomination, the difference needs a note, the frozen report. Fake data only. */
test.describe("counter closing", () => {
  test("opens a shift, counts the cash and closes it with a note for the difference", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/counter-closing/");
    await expect(page.getByRole("heading", { level: 1, name: "Counter closing" })).toBeVisible();
    await page.getByTestId("shift-open").click();
    await expect(page.getByTestId("shift-open-form")).toContainText("Enter the opening cash");
    await page.getByTestId("shift-float").fill("1000");
    await page.getByTestId("shift-open").click();
    await expect(page.getByTestId("shift-expected")).toContainText("1,348.00");
    await page.getByTestId("shift-close").click();
    await page.getByTestId("shift-count").first().fill("0");
    await page.getByTestId("shift-count").nth(1).fill("2");
    await page.getByTestId("shift-count").nth(3).fill("3");
    await page.getByTestId("shift-count").nth(4).fill("1");
    await expect(page.getByTestId("shift-counted")).toContainText("1,350.00");
    await expect(page.getByTestId("shift-diff")).toContainText("2.00");
    await page.getByTestId("shift-close-submit").click();
    await expect(page.getByTestId("shift-close-form")).toContainText("Write a note to explain it");
    await page.getByTestId("shift-note").fill("Two rupees over");
    await page.getByTestId("shift-close-submit").click();
    await page.getByRole("button", { name: "Close the shift" }).last().click();
    await expect(page.getByTestId("shift-report")).toContainText("Closed");
    await expect(page.getByTestId("shift-report-diff")).toContainText("2.00");
  });
});
