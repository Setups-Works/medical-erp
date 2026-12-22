import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Delivery tracking (/wholesale/delivery, WHS-05) on the MSW mocks: the empty state, the stages and the search rules. Fake data only. */
test.describe("delivery tracking", () => {
  test("shows the stages, the figures and the empty state", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/wholesale/delivery/");
    await expect(page.getByRole("heading", { level: 1, name: "Delivery tracking" })).toBeVisible();
    await expect(page.getByText("Nothing is waiting or on the road.")).toBeVisible();
    await page.getByRole("radio", { name: "In transit" }).click();
    await expect(page.getByText("No delivery matches.")).toBeVisible();
    await page.getByTestId("track-late").check();
    await page.getByTestId("track-search").fill("a");
    await expect(page.getByText("Type at least 2 letters to search.")).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
});
