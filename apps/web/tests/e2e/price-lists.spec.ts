import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Price lists (/wholesale/price-lists, PRC-02) and a customer group's type and price list (PTY-12), on the MSW mocks. */
test.describe("price lists", () => {
  test("owner adds a list, is refused the same name, and a customer group takes it as its default", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/price-lists/");
    await expect(page.getByText("No price lists yet.")).toBeVisible();
    await page.getByTestId("price-list-add").click();
    await page.getByTestId("price-list-save").click();
    await expect(page.getByText("Enter a name.")).toBeVisible();
    await page.getByTestId("price-list-name").fill("Hospital rate");
    await page.getByTestId("price-list-save").click();
    await expect(page.getByTestId("price-list-row")).toContainText("Hospital rate");
    await page.getByRole("button", { name: "Rates of Hospital rate" }).click();
    await expect(page.getByTestId("price-rates")).toContainText("No rates on this list yet.");
    await page.getByTestId("price-list-add").click();
    await page.getByTestId("price-list-name").fill("hospital rate");
    await page.getByTestId("price-list-save").click();
    await expect(page.getByText("You already have a price list with this name.")).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)).toBeLessThanOrEqual(1);

    await page.goto("/masters/customer-groups/");
    await page.getByTestId("group-add").click();
    await page.getByTestId("group-name").fill("Wards");
    await page.getByTestId("group-type").click();
    await page.getByRole("option", { name: "Hospital" }).click();
    await page.getByTestId("group-price-list").click();
    await page.getByRole("option", { name: "Hospital rate" }).click();
    await page.getByTestId("group-save").click();
    await expect(page.getByTestId("group-row")).toContainText("Hospital");
    await expect(page.getByTestId("group-row")).toContainText("price list Hospital rate");
  });
});
