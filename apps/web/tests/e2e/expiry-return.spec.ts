import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Expiry return (RET-04, /purchase/returns/new?type=expiry) on the MSW mocks: the normal form's title and reason stay as
 * they were, the expiry variant locks the reason to the API's "expired" option and lists only expired batches that still
 * have stock (the picker asks the API with expiredOnly), an empty state, a draft saved through the keyboard, an unknown
 * type reading as the normal form, and the phone width. Suppliers and medicines are synthetic. Posting is covered below.
 */
const EXPIRY = "/purchase/returns/new/?type=expiry";
const setFlag = (page: Page, key: string, value: string | null) =>
  page.evaluate(([k, v]) => (v === null ? sessionStorage.removeItem(k) : sessionStorage.setItem(k, v)), [key, value] as const);

async function pickSupplier(page: Page) {
  await page.getByTestId("prn-supplier-picker-search").fill("Sample");
  await page.getByTestId("prn-supplier-picker-results").getByRole("button", { name: /Sample Distributors/ }).click();
  await expect(page.getByTestId("prn-supplier")).toContainText("Sample Distributors");
}

test.describe("expiry return", () => {
  test("the normal form is unchanged: any reason, no expiry note", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/returns/new/");
    await expect(page.getByRole("heading", { level: 1, name: "New purchase return" })).toBeVisible();
    await expect(page.getByRole("combobox", { name: /Reason/ })).toBeEnabled();
    await expect(page.getByTestId("prn-expiry-note")).toHaveCount(0);
  });

  test("an unknown type is the normal form", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/returns/new/?type=whatever");
    await expect(page.getByRole("heading", { level: 1, name: "New purchase return" })).toBeVisible();
    await expect(page.getByRole("combobox", { name: /Reason/ })).toBeEnabled();
  });

  test("the expiry variant locks the reason and lists only expired batches with stock", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(EXPIRY);
    await expect(page.getByRole("heading", { level: 1, name: "Expiry return" })).toBeVisible();
    await expect(page.getByText(/Expired batches go back to the supplier/)).toBeVisible();

    const reason = page.getByRole("combobox", { name: /Reason/ });
    await expect(reason).toBeDisabled();
    await expect(reason).toContainText("Expired");

    // Expired and in stock: PCM-X0 and CET-77. Not the in-date, empty or near-expiry ones.
    const options = page.getByTestId("batch-option");
    await expect(options).toHaveCount(2);
    await expect(page.getByTestId("batch-results")).toContainText("PCM-X0");
    await expect(page.getByTestId("batch-results")).toContainText("CET-77");
    await expect(page.getByTestId("batch-results")).not.toContainText("PCM-A1");
    await expect(page.getByTestId("batch-results")).not.toContainText("PCM-Z9");

    await page.getByTestId("batch-search").fill("cetirizine");
    await expect(options).toHaveCount(1);
    await page.getByTestId("batch-search").fill("amoxicillin");
    await expect(page.getByTestId("batch-empty")).toHaveText("No expired batch matches.");

    await expect(page.getByTestId("prn-expiry-note").getByRole("link", { name: "Expiry report" })).toHaveAttribute("href", "/inventory/expiry/");
    await expect(page.getByTestId("prn-expiry-note").getByRole("link", { name: "Supplier claims" })).toHaveAttribute("href", "/purchase/claims/");
  });

  test("with no expired stock the picker says so", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "meno.mock.stock", "empty");
    await page.goto(EXPIRY);
    await expect(page.getByTestId("batch-empty")).toHaveText("No expired stock to return.");
  });

  test("saves a draft with the keyboard and the reason expired", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto(EXPIRY);
    await pickSupplier(page);

    await page.getByTestId("batch-search").focus();
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("prn-lines").locator("li")).toHaveCount(1);
    await expect(page.getByTestId("prn-qty")).toBeFocused();
    await page.keyboard.type("5");
    await page.getByTestId("prn-rate").fill("1.2");
    await expect(page.getByTestId("prn-amount")).toContainText("6.00");

    await page.keyboard.press("Control+Enter");
    // The toast shows as the draft is saved and lasts a few seconds; the list page can take longer than that to compile.
    await expect(page.getByText(/Draft return PR\/.* saved/)).toBeVisible();
    await expect(page).toHaveURL(/\/purchase\/returns\/$/);

    // The saved draft is posted from its drawer: the debit note is raised and nothing more can be done to it.
    await page.getByText(/^PR\/26-27\//).first().click();
    await page.getByTestId("ret-post-start").click();
    await page.getByTestId("ret-post-confirm").click();
    await expect(page.getByTestId("ret-drawer")).toContainText("DN/26-27/000001");
    await expect(page.getByTestId("ret-post")).toHaveCount(0);
    await expect(page.getByTestId("ret-cancel")).toHaveCount(0);
  });

  test("works at the phone width without sideways scroll", async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 812 });
    await signUpThroughForm(page);
    await page.goto(EXPIRY);
    await expect(page.getByTestId("batch-option").first()).toBeVisible();
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
    expect(overflow).toBeLessThanOrEqual(0);
  });
});
