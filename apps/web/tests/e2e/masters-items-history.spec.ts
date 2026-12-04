import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

// Synthetic mock medicines (src/lib/mocks/handlers.ts): ORS Powder has three changes over two days, Metformin 500 Tablet
// has 120 (the page shows the latest 100), Pantoprazole 40 Tablet has none.
const ORS = "00000000-0000-7000-8000-000000000006";
const METFORMIN = "00000000-0000-7000-8000-000000000007";
const PANTOPRAZOLE = "00000000-0000-7000-8000-000000000005";
const history = (id: string) => `/masters/items/history/?id=${id}`;

test.describe("medicine history", () => {
  test("shows changes grouped by day and opens a before / after with the keyboard", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(history(ORS));
    await expect(page.getByRole("heading", { level: 1, name: "Change history" })).toBeVisible();
    await expect(page.getByTestId("history-medicine")).toContainText("ORS Powder");
    await expect(page.getByTestId("history-day")).toHaveCount(2);
    await expect(page.getByTestId("history-entry")).toHaveCount(3);
    await expect(page.getByTestId("history-entry").first()).toContainText("Demo Owner");
    await expect(page.getByTestId("history-limit")).toHaveCount(0);
    await expect(page.getByTestId("history-not-built")).toContainText("Price changes");
    for (const t of ["Purchases", "Sales", "Stock adjustments"]) await expect(page.getByTestId("history-not-built")).toContainText(t);

    const first = page.getByTestId("history-toggle").first();
    await first.focus();
    await expect(first).toHaveAttribute("aria-expanded", "false");
    await page.keyboard.press("Enter");
    await expect(first).toHaveAttribute("aria-expanded", "true");
    const changes = page.getByTestId("history-changes").first();
    await expect(changes).toContainText("Schedule");
    await expect(changes).toContainText("Prescription required");
    await expect(changes).toContainText("OTC");
    await expect(changes).not.toContainText("{");
    await page.keyboard.press("Space");
    await expect(first).toHaveAttribute("aria-expanded", "false");
  });

  test("Esc and the back link return to the medicine details", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(history(ORS));
    await expect(page.getByTestId("medicine-history")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page).toHaveURL(/\/masters\/items\/detail\/\?id=/);
    await expect(page.getByTestId("item-details")).toBeVisible();
    await page.getByTestId("item-history-link").click();
    await expect(page).toHaveURL(/\/masters\/items\/history\/\?id=/);
    await page.getByTestId("history-back").click();
    await expect(page.getByTestId("item-details")).toBeVisible();
  });

  test("a full page says it shows the latest 100", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(history(METFORMIN));
    await expect(page.getByTestId("history-entry")).toHaveCount(100);
    await expect(page.getByTestId("history-limit")).toHaveText("Showing the latest 100 changes.");
  });

  test("a medicine with no changes shows the empty state", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(history(PANTOPRAZOLE));
    await expect(page.getByText("No changes recorded yet.")).toBeVisible();
    await expect(page.getByTestId("history-not-built")).toBeVisible();
  });

  test("an unknown medicine shows a not-found notice", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(history("00000000-0000-7000-8000-0000000fffff"));
    await expect(page.getByText("This medicine doesn’t exist.")).toBeVisible();
    await expect(page.getByTestId("history-retry")).toHaveCount(0);
  });

  test("a failed load shows a friendly error and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.itemHistory", "error"));
    await page.goto(history(ORS));
    // The query retries a server error twice (about 3 s) before the error shows.
    await expect(page.getByText("Couldn’t load the history.")).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.itemHistory"));
    await page.getByTestId("history-retry").click();
    await expect(page.getByTestId("history-entry")).toHaveCount(3);
  });

  test("a person without the permission is turned away", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    await expect(page).toHaveURL(/\/dashboard\/$/);
    await page.goto(history(ORS));
    await expect(page.getByText("You don’t have permission to see medicine history.")).toBeVisible();
    await expect(page.getByTestId("history-entry")).toHaveCount(0);
  });
});
