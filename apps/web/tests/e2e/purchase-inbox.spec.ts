import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Purchase inbox (PUR-21, /purchase/inbox) on the MSW mocks: the address is created, a drafted bill shows its rate change and
 * draft link, a waiting one says why, is reviewed into a draft, and nothing scrolls sideways.
 */
test("the owner sets up the address and reviews a waiting bill", async ({ page }) => {
  await signUpThroughForm(page);
  await page.goto("/purchase/inbox/");
  await expect(page.getByRole("heading", { level: 1, name: "Purchase inbox" })).toBeVisible();
  await page.getByTestId("inbox-save").click();
  await expect(page.getByLabel("Your bill address")).toHaveValue(/@bills\.example\.test$/);

  const list = page.getByTestId("inbox-list");
  await expect(page.getByTestId("inbox-rate-changes")).toContainText("Sample Tablet 100 to 110");
  await expect(list.getByRole("button", { name: "Open draft" })).toBeVisible();
  await expect(list).toContainText("Choose the supplier: this sender is new.");

  await page.getByRole("radio", { name: /Needs review 1/ }).click();
  await expect(list).not.toContainText("Demo Pharma");
  await page.getByRole("button", { name: "Review bill bill-101.csv" }).click();
  await page.getByTestId("inbox-draft").click();
  await expect(page.getByTestId("inbox-review")).toContainText("Choose a supplier.");
  await page.keyboard.press("Escape");
  await expect(page.getByTestId("inbox-review")).toBeHidden();

  await list.getByRole("button", { name: "Set aside" }).click();
  await page.getByRole("button", { name: "Set aside" }).last().click();
  await expect(page.getByTestId("inbox-empty")).toContainText("No bills with this status.");
  expect(await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)).toBeLessThanOrEqual(1);
});
