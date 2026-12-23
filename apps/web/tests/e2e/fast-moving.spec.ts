import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Fast-moving stock (/inventory/fast-moving, ANX-02) on the MSW mocks: ABC classes, the flow per medicine and as a card, filters. Fake data only. */
test.describe("fast-moving stock", () => {
  test("ranks the medicines with their class and flow and filters them", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/inventory/fast-moving/");
    await expect(page.getByRole("heading", { level: 1, name: "Fast-moving stock" })).toBeVisible();
    await expect(page.getByTestId("fm-list")).toContainText("Paracetamol 500");
    await expect(page.getByTestId("fm-list")).toContainText("1,000 + 200 - 800 = 400");
    await expect(page.getByText("Closing stock").first()).toBeVisible();
    await expect(page.getByTestId("fm-classes")).toContainText("A: 1 · B: 1 · C: 1");
    await page.getByTestId("fm-search").fill("zinc");
    await expect(page.getByTestId("fm-list")).not.toContainText("Paracetamol 500");
    await expect(page.getByTestId("fm-list")).toContainText("Zinc Tablets");
  });
});
