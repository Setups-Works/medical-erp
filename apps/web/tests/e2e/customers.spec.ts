import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Customer list happy path (PTY-02 / PTY-03) on the MSW mocks: the owner opens the list, searches with the "/" key,
 * clears with Esc, is told a one-letter search is too short, and switches the type and status filters. Synthetic data.
 */
test.describe("customer list", () => {
  test("owner searches and filters customers and retailers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");

    await expect(page.getByRole("heading", { name: "Customers" })).toBeVisible();
    const list = page.getByTestId("customer-list");
    const rows = list.getByRole("listitem");
    await expect(rows).toHaveCount(5); // the inactive one is hidden by default
    await expect(list).toContainText("Example Medicals");
    await expect(list).toContainText("33FFFFF5555F1Z5");
    await expect(list).toContainText("30 days credit");
    await expect(list.getByText("Closed Sample Customer")).toBeHidden();
    // The owner can add one.
    await expect(page.getByRole("button", { name: /add customer/i })).toHaveCount(1);

    // "/" focuses search; name, GSTIN and phone all match.
    await page.keyboard.press("/");
    await expect(page.getByTestId("customer-search")).toBeFocused();
    await page.keyboard.type("demo");
    await expect(rows).toHaveCount(1);
    await expect(rows.first()).toContainText("Demo Regular Customer");
    await page.getByTestId("customer-search").fill("29GGGGG");
    await expect(rows).toHaveCount(1);
    await expect(rows.first()).toContainText("Test Pharmacy Stores");
    await page.getByTestId("customer-search").fill("9700000005");
    await expect(rows.first()).toContainText("Placeholder Chemists");
    await page.keyboard.press("Escape");
    await expect(rows).toHaveCount(5);

    // One letter is too short: a hint, no search.
    await page.getByTestId("customer-search").fill("s");
    await expect(page.getByText("Type at least 2 letters to search.")).toBeVisible();
    await page.keyboard.press("Escape");

    // Type filter.
    await page.getByRole("radio", { name: "Retailers" }).click();
    await expect(rows).toHaveCount(3);
    await page.getByRole("radio", { name: "Customers" }).click();
    await expect(rows).toHaveCount(2);
    await page.getByRole("radio", { name: "All", exact: true }).first().click();

    // Status filter: inactive shows the inactive one with a badge.
    await page.getByRole("radio", { name: "Inactive" }).click();
    await expect(rows).toHaveCount(1);
    await expect(rows.first()).toContainText("Closed Sample Customer");
    await expect(rows.first()).toContainText("Inactive");

    // Nothing matches: an honest empty state.
    await page.getByTestId("customer-search").fill("zzzz");
    await expect(page.getByText("No customers match.")).toBeVisible();
  });
});
