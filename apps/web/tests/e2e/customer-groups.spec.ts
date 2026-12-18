import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Customer groups (/masters/customer-groups, PTY-12) on the MSW mocks. Runs on the counter-pc and phone projects. */
test.describe("customer groups", () => {
  test("owner adds a group, sees it listed and cannot reuse the name", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customer-groups/");
    await expect(page.getByText("No customer groups yet.")).toBeVisible();
    await page.getByTestId("group-add").click();
    await page.getByTestId("group-name").fill("Hospitals");
    await page.getByTestId("group-discount").fill("101");
    await page.getByTestId("group-max-discount").fill("101");
    await page.getByTestId("group-save").click();
    await expect(page.getByText("Enter a discount from 0 to 100, with up to 2 decimals.")).toBeVisible();
    await expect(page.getByText("Enter a maximum discount from 0 to 100, with up to 2 decimals.")).toBeVisible();
    await page.getByTestId("group-discount").fill("5");
    await page.getByTestId("group-max-discount").fill("8.5");
    await page.getByTestId("group-save").click();
    await expect(page.getByTestId("group-row")).toContainText("5.00% discount");
    await expect(page.getByTestId("group-row")).toContainText("8.50% max");

    await page.getByTestId("group-add").click();
    await page.getByTestId("group-name").fill("hospitals");
    await page.getByTestId("group-save").click();
    await expect(page.getByText("You already have a group with this name.")).toBeVisible();
  });

  test("owner sets a customer's default discounts, within 0 to 100", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await page.getByRole("link", { name: "Example Medicals" }).click();
    const terms = page.getByTestId("party-terms");
    await terms.getByTestId("discount-discountPct").fill("101");
    await terms.getByTestId("discount-maxDiscountPct").fill("101");
    await terms.getByTestId("discounts-save").click();
    await expect(terms.getByText("Enter a percentage from 0 to 100, with up to 2 decimals.")).toHaveCount(2);
    await terms.getByTestId("discount-discountPct").fill("12.5");
    await terms.getByTestId("discount-cashDiscountPct").fill("2");
    await terms.getByTestId("discount-maxDiscountPct").fill("9.5");
    await terms.getByTestId("discounts-save").click();
    await expect(terms.getByTestId("discount-discountPct")).toHaveValue("12.50");
    await expect(terms.getByTestId("discount-cashDiscountPct")).toHaveValue("2.00");
    await expect(terms.getByTestId("discount-maxDiscountPct")).toHaveValue("9.50");
  });

  test("owner sets a customer's opening balance and must choose a side", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await page.getByRole("link", { name: "Example Medicals" }).click();
    const terms = page.getByTestId("party-terms");
    await terms.getByTestId("opening-amount").fill("1500");
    await terms.getByTestId("opening-save").click();
    await expect(terms.getByText("Choose Dr or Cr.")).toBeVisible();
    await terms.getByRole("combobox", { name: "Dr or Cr" }).click();
    await page.getByRole("option", { name: "Dr (they owe us)" }).click();
    await terms.getByTestId("opening-save").click();
    await expect(terms.getByTestId("opening-amount")).toHaveValue("1500.00");
  });
});
