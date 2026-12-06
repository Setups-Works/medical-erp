import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Supplier list happy path (PTY-01) on the MSW mocks: the owner opens the list, searches with the "/" key, clears with
 * Esc, is told a one-letter search is too short, and switches the status filter. The suppliers are synthetic.
 */
test.describe("supplier list", () => {
  test("owner searches and filters suppliers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/");

    await expect(page.getByRole("heading", { name: "Suppliers" })).toBeVisible();
    const list = page.getByTestId("supplier-list");
    const rows = list.getByRole("listitem");
    await expect(rows).toHaveCount(5); // the inactive one is hidden by default
    await expect(list).toContainText("Sample Distributors");
    await expect(list).toContainText("33AAAAA0000A1Z5");
    await expect(list).toContainText("30 days credit");
    await expect(list).toContainText("1 day credit");
    await expect(list.getByText("Closed Sample Agency")).toBeHidden();
    // Every name is a link to the details page.
    await expect(list.getByRole("link", { name: "Sample Distributors" })).toHaveAttribute("href", /\/masters\/suppliers\/detail\/\?id=/);
    // The owner can add one.
    await expect(page.getByRole("button", { name: /add supplier/i })).toHaveCount(1);

    // "/" focuses search; name, GSTIN and phone all match.
    await page.keyboard.press("/");
    await expect(page.getByTestId("supplier-search")).toBeFocused();
    await page.keyboard.type("demo");
    await expect(rows).toHaveCount(1);
    await expect(rows.first()).toContainText("Demo Pharma Traders");
    await page.getByTestId("supplier-search").fill("27DDDDD");
    await expect(rows).toHaveCount(1);
    await expect(rows.first()).toContainText("Placeholder Drug House");
    await page.getByTestId("supplier-search").fill("9800000003");
    await expect(rows.first()).toContainText("Example Wholesale Medicals");
    await page.keyboard.press("Escape");
    await expect(rows).toHaveCount(5);

    // One letter is too short: a hint, no search.
    await page.getByTestId("supplier-search").fill("s");
    await expect(page.getByText("Type at least 2 letters to search.")).toBeVisible();
    await page.keyboard.press("Escape");

    // Status filter: inactive shows the inactive one with a badge, all shows six.
    await page.getByRole("radio", { name: "Inactive" }).click();
    await expect(rows).toHaveCount(1);
    await expect(rows.first()).toContainText("Closed Sample Agency");
    await expect(rows.first()).toContainText("Inactive");
    await page.getByRole("radio", { name: "All" }).click();
    await expect(rows).toHaveCount(6);

    // Nothing matches: an honest empty state.
    await page.getByTestId("supplier-search").fill("zzzz");
    await expect(page.getByText("No suppliers match.")).toBeVisible();
  });
});
