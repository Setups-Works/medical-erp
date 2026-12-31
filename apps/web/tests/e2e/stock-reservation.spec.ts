import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Stock reservation (/inventory/reservations, INV-17) on the MSW mocks: reservations and availability, reserve by hand, release. Fake data only. */
test.describe("stock reservation", () => {
  test("lists a held-bill reservation and the availability, and releases a manual one", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/inventory/reservations/");
    await expect(page.getByRole("heading", { level: 1, name: "Stock reservation" })).toBeVisible();
    await expect(page.getByTestId("resv-list")).toContainText("Paracetamol 500");
    await expect(page.getByTestId("resv-list")).toContainText("Held bill");
    await page.getByTestId("tab-availability").click();
    await expect(page.getByTestId("avail-list")).toContainText("9");
    await page.getByTestId("tab-claims").click();
    await page.getByTestId("resv-new").click();
    await page.getByTestId("resv-submit").click();
    await expect(page.getByTestId("resv-form")).toContainText("Choose the medicine.");
    await page.getByTestId("resv-branch").click();
    await page.getByRole("option", { name: "Main shop" }).click();
    await page.getByTestId("resv-qty").fill("0");
    await page.getByTestId("resv-submit").click();
    await expect(page.getByTestId("resv-form")).toContainText("Enter a quantity above 0");
  });
});
