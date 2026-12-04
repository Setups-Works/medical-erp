import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Purchase verification (PUR-14) and Pending purchases (PUR-13) are information pages until purchase invoices and
 * receiving against orders exist: each says what it will do and that it is not built yet, with no data and no controls.
 */
const PAGES = [
  { route: "/purchase/verification/", heading: "Purchase verification", testId: "purchase-verification", needs: /purchase invoice entry/ },
  { route: "/purchase/pending/", heading: "Pending purchases", testId: "pending-purchases", needs: /linked to purchase orders/ },
] as const;

test.describe("purchase information pages", () => {
  for (const p of PAGES) {
    test(`${p.heading} says it is not built yet and shows no data or controls`, async ({ page }) => {
      await signUpThroughForm(page);
      await page.goto(p.route);
      await expect(page.getByRole("heading", { level: 1, name: p.heading })).toBeVisible();
      const body = page.getByTestId(p.testId);
      await expect(body.getByText("Not built yet")).toBeVisible();
      await expect(body.getByTestId("not-built")).toContainText(p.needs);
      await expect(body.getByRole("heading", { level: 2, name: "What this page will do" })).toBeVisible();
      await expect(body.getByRole("listitem")).toHaveCount(3);
      await expect(body.locator("input, select, textarea, button, table, a")).toHaveCount(0);
    });
  }
});
