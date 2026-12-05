import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Free quantity management (PRC-04) on the MSW mocks: the scheme list with its states, search and filters, adding a
 * scheme (medicine search, quantity rules, preview), the overlap answer, changing and switching off, the empty and
 * error states and the no-permission notice. Runs on the counter-pc and phone projects.
 */
async function openSchemes(page: Page) {
  await page.goto("/wholesale/free-quantity/");
  await expect(page.getByRole("heading", { level: 1, name: "Free quantity" })).toBeVisible();
}

const rows = (page: Page) => page.getByTestId("scheme-list").locator("li");

test.describe("free quantity", () => {
  test("owner sees every scheme with its use, dates and state", async ({ page }) => {
    await signUpThroughForm(page);
    await openSchemes(page);
    await expect(rows(page)).toHaveCount(4);
    const running = rows(page).filter({ hasText: "Paracetamol 650 Tablet" });
    await expect(running).toContainText("Buy 10, get 1 free");
    await expect(running).toContainText("Sales");
    await expect(running).toContainText("Running");
    await expect(rows(page).filter({ hasText: "Amoxycillin 500 Capsule" })).toContainText("Buy 5, get 0.5 free");
    await expect(rows(page).filter({ hasText: "Amoxycillin 500 Capsule" })).toContainText("Ended");
    await expect(rows(page).filter({ hasText: "Paracetamol Kids Suspension" })).toContainText("Upcoming");
    await expect(rows(page).filter({ hasText: "Cetirizine 10 Tablet" })).toContainText("Off");
    await expect(page.getByTestId("scheme-rule-note")).toContainText("whole slabs");
  });

  test("search and filters narrow the list", async ({ page }) => {
    await signUpThroughForm(page);
    await openSchemes(page);
    const search = page.getByTestId("scheme-list-search");
    await search.fill("p");
    await expect(page.getByText("Type at least 2 letters to search.")).toBeVisible();
    await search.fill("parac");
    await expect(rows(page)).toHaveCount(2);
    await search.fill("zzzz");
    await expect(page.getByText("No schemes match.")).toBeVisible();
    await search.fill("");
    await page.getByRole("radio", { name: "Running" }).click();
    await expect(rows(page)).toHaveCount(1);
    await page.getByRole("radio", { name: "All" }).click();
    await expect(rows(page)).toHaveCount(4);
  });

  test("adding a scheme checks the quantities and shows it in the list", async ({ page }) => {
    await signUpThroughForm(page);
    await openSchemes(page);
    await page.getByTestId("scheme-add").click();
    await page.getByTestId("scheme-search").fill("panto");
    await page.getByTestId("scheme-results").getByRole("button", { name: /Pantoprazole 40 Tablet/ }).click();
    await expect(page.getByTestId("scheme-item")).toContainText("Pantoprazole 40 Tablet");
    await page.getByTestId("scheme-buy").fill("0");
    await page.getByTestId("scheme-free").fill("1.2345");
    await page.getByTestId("scheme-save").click();
    await expect(page.getByText("Enter a quantity above 0 and below 100000, with up to 3 decimals.").first()).toBeVisible();
    await page.getByTestId("scheme-buy").fill("10");
    await page.getByTestId("scheme-free").fill("1");
    await expect(page.getByTestId("scheme-preview")).toHaveText("Buy 10, get 1 free");
    await page.getByTestId("scheme-save").click();
    await expect(page.getByTestId("scheme-form")).toBeHidden();
    await expect(rows(page)).toHaveCount(5);
    await expect(rows(page).filter({ hasText: "Pantoprazole 40 Tablet" })).toContainText("Running");
  });

  test("an overlapping active scheme is refused with a clear message", async ({ page }) => {
    await signUpThroughForm(page);
    await openSchemes(page);
    await page.getByTestId("scheme-add").click();
    await page.getByTestId("scheme-search").fill("PCM650");
    await page.getByTestId("scheme-results").getByRole("button", { name: /Paracetamol 650 Tablet/ }).click();
    await page.getByTestId("scheme-buy").fill("20");
    await page.getByTestId("scheme-free").fill("3");
    await page.getByTestId("scheme-save").click();
    await expect(page.getByText("This medicine already has an active scheme for these dates.", { exact: false })).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(rows(page)).toHaveCount(4);
  });

  test("a scheme can be changed and switched off", async ({ page }) => {
    await signUpThroughForm(page);
    await openSchemes(page);
    await rows(page).filter({ hasText: "Paracetamol 650 Tablet" }).getByRole("button").first().click();
    await expect(page.getByTestId("scheme-buy")).toHaveValue("10");
    await page.getByTestId("scheme-free").fill("2");
    await page.getByTestId("scheme-active").click();
    await page.getByTestId("scheme-save").click();
    await expect(page.getByTestId("scheme-form")).toBeHidden();
    const row = rows(page).filter({ hasText: "Paracetamol 650 Tablet" });
    await expect(row).toContainText("Buy 10, get 2 free");
    await expect(row).toContainText("Off");
  });

  test("with no schemes the empty state is honest, and a failed load recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.schemes", "empty"));
    await openSchemes(page);
    await expect(page.getByText("No free-quantity schemes yet.")).toBeVisible();
    await page.evaluate(() => sessionStorage.setItem("meno.mock.schemes", "error"));
    await page.reload();
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.schemes"));
    await page.getByTestId("scheme-retry").click();
    await expect(rows(page)).toHaveCount(4);
  });

  test("a person without the permission gets a friendly notice", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    await expect(page).toHaveURL(/\/dashboard\/$/);
    await page.goto("/wholesale/free-quantity/");
    await expect(page.getByText("You don’t have permission to see schemes.", { exact: false })).toBeVisible();
    await expect(page.getByTestId("scheme-list")).toBeHidden();
  });
});
