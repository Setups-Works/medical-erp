import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Pending purchases (PUR-13) and Purchase verification (PUR-14) open with their heading and body. */
const PAGES = [
  { route: "/purchase/verification/", heading: "Purchase verification", testId: "purchase-verification" },
  { route: "/purchase/pending/", heading: "Pending purchases", testId: "pending-purchases" },
] as const;

test.describe("purchase checking pages", () => {
  for (const p of PAGES) {
    test(`${p.heading} opens`, async ({ page }) => {
      await signUpThroughForm(page);
      await page.goto(p.route);
      await expect(page.getByRole("heading", { level: 1, name: p.heading })).toBeVisible();
      await expect(page.getByTestId(p.testId)).toBeVisible();
    });
  }
});
