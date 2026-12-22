import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Drug licence management (/compliance/licences, CMP-05, PTY-04) on the MSW mocks: own licences with expired / expiring notices and filters, parties' licences with search. Fake data only. */
test.describe("drug licence register", () => {
  test("shows own and party licences with their expiry status", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/compliance/licences/");
    await expect(page.getByRole("heading", { level: 1, name: "Drug licences" })).toBeVisible();
    await expect(page.getByTestId("licences-own-expired")).toContainText("1 of your licences has expired");
    await expect(page.getByTestId("licences-own-expiring")).toContainText("within 30 days");
    await expect(page.getByTestId("licences-own-list")).toContainText("DL-R-MAIN");
    await page.getByRole("radio", { name: "Expired" }).click();
    await expect(page.getByTestId("licences-own-list")).not.toContainText("DL-W-1");
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);

    await page.getByRole("tab", { name: "Suppliers and customers" }).click();
    await expect(page.getByTestId("licences-party-list")).toContainText("Gamma Medicals");
    await page.getByTestId("licences-search").fill("delta");
    await expect(page.getByTestId("licences-party-list")).toContainText("DL-D-1");
    await expect(page.getByTestId("licences-party-list")).not.toContainText("DL-G-1");
  });
});
