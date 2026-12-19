import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Customer details happy path (PTY-02) on the MSW mocks: the owner opens a customer or retailer from the list, sees the
 * profile and business values, an inactive customer, the not-built-yet block, a friendly not-found, and uses the keyboard.
 * The customers are synthetic.
 */
test.describe("customer details", () => {
  test("owner opens a retailer from the list and sees its profile", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");

    await page.getByRole("link", { name: "Example Medicals" }).click();
    await expect(page.getByRole("heading", { level: 1, name: "Example Medicals" })).toBeVisible();
    const profile = page.getByTestId("customer-profile");
    await expect(profile).toContainText("RET-001");
    await expect(profile).toContainText("33FFFFF5555F1Z5");
    await expect(profile).toContainText("Tamil Nadu (33)");
    await expect(profile).toContainText("Retailer");
    await expect(profile).toContainText("+919700000003");
    const business = page.getByTestId("customer-business");
    await expect(business).toContainText("30 days");
    await expect(business).toContainText("Active");
    await expect(business).toContainText("Last updated");

    // What the API cannot hold yet is said plainly; there is no edit.
    const notBuilt = page.getByTestId("customer-not-built");
    await expect(notBuilt).toContainText("Not built yet");
    for (const t of ["Sales history and outstanding"]) await expect(notBuilt).toContainText(t);
    await expect(page.getByRole("button", { name: /edit/i })).toHaveCount(0);
  });

  test("a retail customer without credit days shows 'Not set' and a Customer type", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await page.getByRole("link", { name: "Demo Regular Customer" }).click();
    await expect(page.getByTestId("customer-business")).toContainText("Not set");
    await expect(page.getByTestId("customer-profile")).toContainText("Customer");
  });

  test("an inactive customer carries an Inactive badge", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await page.getByRole("radio", { name: "Inactive" }).click();
    await page.getByRole("link", { name: "Closed Sample Customer" }).click();
    await expect(page.getByRole("heading", { level: 1 })).toContainText("Closed Sample Customer");
    await expect(page.getByRole("heading", { level: 1 })).toContainText("Inactive");
  });

  test("an unknown customer shows a friendly not-found with a way back", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/detail/?id=00000000-0000-4000-8000-0000000000ff");
    await expect(page.getByTestId("customer-not-found")).toContainText("This customer doesn't exist");
    await page.getByRole("link", { name: "Back to customers" }).click();
    await expect(page.getByRole("heading", { name: "Customers" })).toBeVisible();
  });

  test("the keyboard opens a customer and Esc returns to the list", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    const link = page.getByRole("link", { name: "Demo Regular Customer" });
    await link.focus();
    await expect(link).toBeFocused();
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("customer-details")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page.getByRole("heading", { name: "Customers" })).toBeVisible();
    await expect(page.getByTestId("customer-list")).toBeVisible();
  });

  test("owner records health notes and sees them only after saying why", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await page.getByRole("link", { name: "Demo Regular Customer" }).click();

    const card = page.getByTestId("customer-health");
    await expect(page.getByTestId("health-values")).toHaveCount(0);
    await card.getByRole("combobox").click();
    await page.getByRole("option", { name: "Dispensing" }).click();
    await page.getByTestId("health-view").click();
    await page.getByTestId("health-edit").click();
    await page.getByTestId("health-birth-year").fill("1980");
    await page.getByTestId("health-allergies").fill("Synthetic allergy note");
    // Nothing is kept until the customer agrees.
    await page.getByTestId("health-save").click();
    await expect(page.getByTestId("health-consent")).toContainText("Ask the customer to agree");
    await page.getByTestId("health-consent-box").check();
    await page.getByTestId("health-save").click();

    await expect(page.getByTestId("health-values")).toHaveCount(0);
    await page.getByTestId("health-view").click();
    await expect(page.getByTestId("health-values")).toContainText("Synthetic allergy note");
  });

  test("the full patient profile is kept with consent and erased when consent is withdrawn", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await page.getByRole("link", { name: "Demo Regular Customer" }).click();
    await page.getByTestId("health-record").click();
    await page.getByTestId("health-conditions").fill("Synthetic asthma");
    await page.getByTestId("health-doctor").fill("Dr Synthetic Example");
    await page.getByTestId("health-abha").fill("1234");
    await page.getByTestId("health-consent-box").check();
    await page.getByTestId("health-save").click();
    await expect(page.getByText("An ABHA number has 14 digits.")).toBeVisible();
    await page.getByTestId("health-abha").fill("12-3456-7890-1234");
    await page.getByTestId("health-save").click();

    await page.getByTestId("customer-health").getByRole("combobox").click();
    await page.getByRole("option", { name: "Dispensing" }).click();
    await page.getByTestId("health-view").click();
    await expect(page.getByTestId("health-values")).toContainText("12-3456-7890-1234");
    await expect(page.getByTestId("health-values")).toContainText("Dr Synthetic Example");
    await page.getByTestId("health-withdraw").click();
    await expect(page.getByTestId("health-values")).toHaveCount(0);
    await expect(page.getByTestId("customer-health")).toContainText("Nothing recorded yet");
  });

  test("interest on overdue is set on the customer and worked out on what is late", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await page.getByRole("link", { name: "Demo Regular Customer" }).click();
    const card = page.getByTestId("party-interest");
    await card.getByTestId("interest-edit").click();
    await card.getByTestId("interest-rate").fill("12");
    await card.getByTestId("interest-save").click();
    await expect(card.getByText("Enter both the rate and the basis, or neither.")).toBeVisible();
    await card.getByRole("combobox").click();
    await page.getByRole("option", { name: "Simple interest, 365-day year" }).click();
    await card.getByTestId("interest-save").click();
    await expect(card.getByTestId("interest-terms")).toContainText("12% a year");
    await expect(card.getByTestId("interest-total")).toContainText("18.02");
  });

  test("a customer who is also a supplier is linked and the two sides are netted", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await page.getByRole("link", { name: "Demo Regular Customer" }).click();
    const card = page.getByTestId("role-link");
    await card.getByTestId("role-link-picker-search").fill("sam");
    await card.getByTestId("role-link-picker-results").getByRole("button").first().click();
    await expect(card.getByTestId("role-link-name")).toBeVisible();
    await expect(card.getByTestId("net-position")).toContainText("they owe you");
    await card.getByTestId("role-unlink").click();
    await expect(card.getByTestId("role-link-picker-search")).toBeVisible();
  });

  test("owner sets a retailer's price level", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await page.getByRole("link", { name: "Example Medicals" }).click();

    await page.getByTestId("sales-setup-edit").click();
    await page.getByRole("combobox", { name: "Price level" }).click();
    await page.getByRole("option", { name: "Level B" }).click();
    await page.getByTestId("sales-setup-save").click();
    await expect(page.getByTestId("sales-setup")).toContainText("Level B");
  });

  test("a linked business is set off with a contra voucher, within its limit, and it can be reversed", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await page.getByRole("link", { name: "Demo Regular Customer" }).click();
    const card = page.getByTestId("role-link");
    await card.getByTestId("role-link-picker-search").fill("sam");
    await card.getByTestId("role-link-picker-results").getByRole("button").first().click();
    const panel = card.getByTestId("contra-panel");
    await expect(panel.getByTestId("contra-available")).toContainText("400.00");

    // Nothing, too much, then a good amount.
    await panel.getByTestId("contra-post").click();
    await expect(panel.getByText("Enter the amount.")).toBeVisible();
    await panel.getByTestId("contra-amount").fill("500");
    await panel.getByTestId("contra-post").click();
    await expect(panel.getByText("You can set off at most 400.00.")).toBeVisible();
    await panel.getByTestId("contra-amount").fill("150.50");
    await panel.getByTestId("contra-post").click();
    await expect(panel.getByTestId("adjustment-row")).toHaveCount(1);
    await expect(panel.getByTestId("contra-available")).toContainText("249.50");

    // Reversal needs a reason and frees the balance again.
    await panel.getByTestId("adjustment-reverse").click();
    await panel.getByTestId("adjustment-reverse-confirm").click();
    await expect(panel.getByText("Say why it is reversed.")).toBeVisible();
    await panel.getByTestId("adjustment-reason").fill("Entered twice");
    await panel.getByTestId("adjustment-reverse-confirm").click();
    await expect(panel.getByTestId("adjustment-row")).toContainText("Reversed");
    await expect(panel.getByTestId("contra-available")).toContainText("400.00");
  });

  test("an interest debit note is issued once for the same interest", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await page.getByRole("link", { name: "Demo Regular Customer" }).click();
    const card = page.getByTestId("party-interest");
    await card.getByTestId("interest-edit").click();
    await card.getByTestId("interest-rate").fill("12");
    await card.getByRole("combobox").click();
    await page.getByRole("option", { name: "Simple interest, 365-day year" }).click();
    await card.getByTestId("interest-save").click();
    const notes = card.getByTestId("interest-notes");
    await notes.getByTestId("interest-note-issue").click();
    await expect(notes.getByTestId("adjustment-row")).toHaveCount(1);
    await expect(notes.getByTestId("adjustment-row")).toContainText("18.02");
    await notes.getByTestId("interest-note-issue").click();
    await expect(notes.getByTestId("interest-note-error")).toContainText("no interest to charge");
  });
});
