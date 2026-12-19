import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Trade schemes (PRC-05, PRC-10, WHS-08) on the MSW mocks: the list with its states, search and filters, adding each
 * kind (medicine / retailer pickers, field rules), the overlap answer, changing and switching off, the "Check a bill"
 * panel (retailer override, spend slab, order), the empty and error states and the no-permission notice. Runs on the
 * counter-pc and phone projects.
 */
async function openSchemes(page: Page) {
  await page.goto("/wholesale/schemes/");
  await expect(page.getByRole("heading", { level: 1, name: "Trade schemes" })).toBeVisible();
}

const rows = (page: Page) => page.getByTestId("trade-list").locator("li");

test.describe("trade schemes", () => {
  test("owner sees every scheme with its kind, scope, benefit and state", async ({ page }) => {
    await signUpThroughForm(page);
    await openSchemes(page);
    await expect(rows(page)).toHaveCount(6);
    const festival = rows(page).filter({ hasText: "Paracetamol festival" });
    await expect(festival).toContainText("5% off");
    await expect(festival).toContainText("All customers");
    await expect(festival).toContainText("Running");
    await expect(rows(page).filter({ hasText: "Spend 10k get 4% off" })).toContainText("4% off on ₹10,000.00 or more");
    await expect(rows(page).filter({ hasText: "Gift on 5k" })).toContainText("free on ₹5,000.00 or more");
    await expect(rows(page).filter({ hasText: "Gift on 5k" })).toContainText("Upcoming");
    await expect(rows(page).filter({ hasText: "Old spend offer" })).toContainText("Ended");
    await expect(rows(page).filter({ hasText: "Example Medicals 8k deal" })).toContainText("Off");
    await expect(rows(page).filter({ hasText: "Para for Example Medicals" })).toContainText("Example Medicals");
    await expect(page.getByTestId("trade-rule-note")).toContainText("replaces the general one");
  });

  test("search and filters narrow the list", async ({ page }) => {
    await signUpThroughForm(page);
    await openSchemes(page);
    const search = page.getByTestId("trade-list-search");
    await search.fill("p");
    await expect(page.getByText("Type at least 2 letters to search.")).toBeVisible();
    await search.fill("example");
    await expect(rows(page)).toHaveCount(2);
    await search.fill("zzzz");
    await expect(page.getByText("No schemes match.")).toBeVisible();
    await search.fill("");
    await page.getByRole("radio", { name: "Running" }).click();
    await expect(rows(page)).toHaveCount(3);
    await page.getByRole("radio", { name: "All" }).click();
    await expect(rows(page)).toHaveCount(6);
  });

  test("adding a scheme % checks the rules and shows it in the list", async ({ page }) => {
    await signUpThroughForm(page);
    await openSchemes(page);
    await page.getByTestId("trade-add").click();
    await page.getByTestId("trade-save").click();
    await expect(page.getByText("Give the scheme a name.")).toBeVisible();
    await page.getByTestId("trade-name").fill("Pantoprazole push");
    await page.getByTestId("trade-item-search").fill("panto");
    await page.getByTestId("trade-item-results").getByRole("button", { name: /Pantoprazole 40 Tablet/ }).click();
    await page.getByTestId("trade-pct").fill("100.5");
    await page.getByTestId("trade-save").click();
    await expect(page.getByText("Enter a percentage above 0 and up to 100, with up to 2 decimals.")).toBeVisible();
    await page.getByTestId("trade-pct").fill("7.5");
    await page.getByTestId("trade-save").click();
    await expect(page.getByTestId("trade-form")).toBeHidden();
    await expect(rows(page)).toHaveCount(7);
    await expect(rows(page).filter({ hasText: "Pantoprazole push" })).toContainText("7.5% off");
  });

  test("a retailer-wise spend scheme and a free-goods scheme can be added", async ({ page }) => {
    await signUpThroughForm(page);
    await openSchemes(page);
    await page.getByTestId("trade-add").click();
    await page.getByTestId("trade-name").fill("Test Pharmacy 20k");
    await page.getByRole("combobox").first().click();
    await page.getByRole("option", { name: "Spend and get % off" }).click();
    await page.getByTestId("trade-party-search").fill("test ph");
    await page.getByTestId("trade-party-results").getByRole("button", { name: /Test Pharmacy Stores/ }).click();
    await page.getByTestId("trade-spend").fill("20000");
    await page.getByTestId("trade-pct").fill("6");
    await page.getByTestId("trade-save").click();
    await expect(page.getByTestId("trade-form")).toBeHidden();
    await expect(rows(page).filter({ hasText: "Test Pharmacy 20k" })).toContainText("Test Pharmacy Stores");
    await expect(rows(page).filter({ hasText: "Test Pharmacy 20k" })).toContainText("6% off on ₹20,000.00 or more");

    await page.getByTestId("trade-add").click();
    await page.getByTestId("trade-name").fill("Gift 15k");
    await page.getByRole("combobox").first().click();
    await page.getByRole("option", { name: "Spend and get free goods" }).click();
    await page.getByTestId("trade-spend").fill("15000");
    await page.getByTestId("trade-free-item-search").fill("cetir");
    await page.getByTestId("trade-free-item-results").getByRole("button", { name: /Cetirizine 10 Tablet/ }).click();
    await page.getByTestId("trade-free-qty").fill("0");
    await page.getByTestId("trade-save").click();
    await expect(page.getByText("Enter a quantity above 0 and below 100000, with up to 3 decimals.")).toBeVisible();
    await page.getByTestId("trade-free-qty").fill("3");
    await page.getByTestId("trade-save").click();
    await expect(page.getByTestId("trade-form")).toBeHidden();
    await expect(rows(page).filter({ hasText: "Gift 15k" })).toContainText("3 × Cetirizine 10 Tablet free");
  });

  test("an overlapping active scheme of the same scope is refused with a clear message", async ({ page }) => {
    await signUpThroughForm(page);
    await openSchemes(page);
    await page.getByTestId("trade-add").click();
    await page.getByTestId("trade-name").fill("Another para");
    await page.getByTestId("trade-item-search").fill("PCM650");
    await page.getByTestId("trade-item-results").getByRole("button", { name: /Paracetamol 650 Tablet/ }).click();
    await page.getByTestId("trade-pct").fill("6");
    await page.getByTestId("trade-save").click();
    await expect(page.getByText("A scheme with the same scope is already active", { exact: false })).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(rows(page)).toHaveCount(6);
  });

  test("a scheme can be changed and switched off", async ({ page }) => {
    await signUpThroughForm(page);
    await openSchemes(page);
    await rows(page).filter({ hasText: "Paracetamol festival" }).getByRole("button").first().click();
    await expect(page.getByTestId("trade-pct")).toHaveValue("5");
    await page.getByTestId("trade-pct").fill("8");
    await page.getByTestId("trade-active").click();
    await page.getByTestId("trade-save").click();
    await expect(page.getByTestId("trade-form")).toBeHidden();
    const row = rows(page).filter({ hasText: "Paracetamol festival" });
    await expect(row).toContainText("8% off");
    await expect(row).toContainText("Off");
  });

  test("check a bill shows the retailer's own scheme, the spend slab and the order", async ({ page }) => {
    await signUpThroughForm(page);
    await openSchemes(page);
    await page.getByTestId("trade-check").click();
    await page.getByTestId("check-item-0-search").fill("PCM650");
    await page.getByTestId("check-item-0-results").getByRole("button", { name: /Paracetamol 650 Tablet/ }).click();
    await page.getByTestId("check-amount-0").fill("12000");
    await page.getByTestId("check-run").click();
    await expect(page.getByTestId("check-line-result")).toContainText("5% off (Paracetamol festival)");
    await expect(page.getByTestId("check-value")).toContainText("4% off");
    await expect(page.getByTestId("check-free")).toContainText("No free goods earned.");
    await expect(page.getByTestId("check-order")).toContainText("scheme % first");
    await page.getByTestId("trade-party-search").fill("example");
    await page.getByTestId("trade-party-results").getByRole("button", { name: /Example Medicals/ }).click();
    await page.getByTestId("check-run").click();
    await expect(page.getByTestId("check-line-result")).toContainText("3% off (Para for Example Medicals, retailer's own)");
    await expect(page.getByTestId("check-party")).toContainText("trade 2.5%");
  });

  test("with no schemes the empty state is honest, and a failed load recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.trade", "empty"));
    await openSchemes(page);
    await expect(page.getByText("No trade schemes yet.")).toBeVisible();
    await page.evaluate(() => sessionStorage.setItem("meno.mock.trade", "error"));
    await page.reload();
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.trade"));
    await page.getByTestId("trade-retry").click();
    await expect(rows(page)).toHaveCount(6);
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
    await page.goto("/wholesale/schemes/");
    await expect(page.getByText("You don’t have permission to see schemes.", { exact: false })).toBeVisible();
    await expect(page.getByTestId("trade-list")).toBeHidden();
  });
});
