import { expect, test, type Locator, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * GST configuration happy path (GST-09) on the MSW mocks: the owner reads the registrations, the tax rates and the HSN
 * rates, adds a rate and an HSN rate, is told about duplicates, overlaps and a rate that doesn't cover the start,
 * ends a rate, and uses the keyboard. With no rates the screen says so. Someone without the
 * permission is turned away. Every percentage and code is a synthetic placeholder, not a real rate.
 */
const MONTHS = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"];
const SHORT = MONTHS.map((m) => m.slice(0, 3));
const now = new Date();
/** A day of the current month, as the calendar names it ("1 December 2026") and as the list shows it ("01 Dec 2026"). */
const dayName = (d: number) => `${d} ${MONTHS[now.getMonth()]} ${now.getFullYear()}`;
const dayShown = (d: number) => `${String(d).padStart(2, "0")} ${SHORT[now.getMonth()]} ${now.getFullYear()}`;
const lastDay = new Date(now.getFullYear(), now.getMonth() + 1, 0).getDate();

async function pickDate(page: Page, scope: Locator, label: string, day: number) {
  await scope.getByRole("button", { name: label, exact: true }).click();
  await page.getByRole("button", { name: dayName(day), exact: true }).click();
}

async function openTab(page: Page, name: "Registrations" | "Tax rates" | "HSN rates") {
  await page.getByRole("tab", { name }).click();
}

test.describe("GST configuration", () => {
  test("owner fetches the listed GST of a pharmacy HSN and saves it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/gst/settings/");
    await openTab(page, "HSN rates");
    await page.getByTestId("add-hsn-rate").click();
    const form = page.getByTestId("hsn-rate-form");
    await expect(form.getByTestId("hsn-fetch")).toBeDisabled();
    await form.getByLabel(/HSN code/).fill("30049099");
    // Get GST creates the tax rate if needed and selects it; Save writes the HSN rate.
    await form.getByTestId("hsn-fetch").click();
    await expect(form.getByTestId("hsn-fetch-result")).toContainText("CGST 2.50% + SGST 2.50%");
    await page.screenshot({ path: "test-results/hsn-fetch.png" });
    await form.getByRole("button", { name: "Save HSN rate" }).click();
    await expect(form).toHaveCount(0);
    await expect(page.getByTestId("hsn-rate-list")).toContainText("30049099");
  });

  test("owner reads the registrations", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/gst/settings/");
    await expect(page.getByRole("heading", { name: "GST configuration" })).toBeVisible();
    const list = page.getByTestId("registration-list");
    await expect(list).toContainText("Sample Pharma Traders");
    await expect(list).toContainText("33HHHHH7777H1Z5");
    await expect(list).toContainText("Tamil Nadu (33)");
    await expect(list).toContainText("Primary");
    await expect(list).toContainText("Demo Dispensary Co");
    await expect(list).toContainText("Composition");
    await expect(page.getByTestId("registrations-note")).toHaveText("Change registrations in Company settings.");
    await expect(page.getByTestId("gst-not-built")).toContainText("Composition scheme billing");
    await expect(page.getByTestId("gst-rcm-link")).toHaveAttribute("href", "/gst/rcm/");
  });

  test("owner reads the tax rates and filters them", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/gst/settings/");
    await openTab(page, "Tax rates");
    const list = page.getByTestId("tax-rate-list");
    await expect(list).toContainText("2.25%");
    await expect(list).toContainText("In use by 3 HSN codes");
    await expect(list).toContainText("until further notice");
    await expect(list).toContainText("Ended");
    await expect(list).toContainText("Starts later");

    await page.getByRole("radio", { name: "Active", exact: true }).click();
    await expect(list.getByText("2.25%")).toBeVisible();
    await expect(list.getByText("6.75%")).toBeHidden();
    await page.getByRole("radio", { name: "Not active" }).click();
    await expect(list.getByText("6.75%")).toBeVisible();
    await expect(list.getByText("2.25%")).toBeHidden();
  });

  test("owner adds a tax rate and is told about a repeat and an overlap", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/gst/settings/");
    await openTab(page, "Tax rates");
    const list = page.getByTestId("tax-rate-list");
    const form = page.getByTestId("tax-rate-form");
    await page.getByTestId("add-tax-rate").click();
    await expect(form).toContainText("A saved rate can't be edited");

    // A rate that isn't a percentage is refused under the field.
    await form.getByLabel("Rate (%)").fill("abc");
    await pickDate(page, form, "Valid from", 1);
    await form.getByRole("button", { name: "Save rate" }).click();
    await expect(form.getByText("Enter a percentage from 0 to 100 with up to 2 decimals.")).toBeVisible();

    await form.getByLabel("Rate (%)").fill("3.75");
    await form.getByRole("button", { name: "Save rate" }).click();
    await expect(form).toBeHidden();
    await expect(list).toContainText("3.75%");
    await expect(list).toContainText("0.00%");
    await expect(list).toContainText(`${dayShown(1)} – until further notice`);

    // The same rate and cess starting the same day.
    await page.getByTestId("add-tax-rate").click();
    await form.getByLabel("Rate (%)").fill("3.75");
    await pickDate(page, form, "Valid from", 1);
    await form.getByRole("button", { name: "Save rate" }).click();
    await expect(form.getByText("This rate and cess already start on that date.")).toBeVisible();

    // The same rate and cess starting later, while the first has no end.
    await pickDate(page, form, "Valid from", 2);
    await form.getByRole("button", { name: "Save rate" }).click();
    await expect(form.getByText(/already apply in part of this period/)).toBeVisible();

    // An end before the start is refused.
    await pickDate(page, form, "Valid from", 10);
    await pickDate(page, form, "Valid to", 5);
    await form.getByRole("button", { name: "Save rate" }).click();
    await expect(form.getByText("The end date can't be before the start date.")).toBeVisible();

    await page.keyboard.press("Escape");
    await expect(form).toBeHidden();
  });

  test("owner ends a tax rate", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/gst/settings/");
    await openTab(page, "Tax rates");
    const list = page.getByTestId("tax-rate-list");
    const form = page.getByTestId("tax-rate-end-form");
    await list.getByRole("button", { name: "End date for 2.25% + 0.00% cess, from 01 Jan 2026" }).click();
    await expect(form).toContainText("A saved rate can't be edited");
    await pickDate(page, form, "Valid to", lastDay);
    await form.getByRole("button", { name: "Save end date" }).click();
    await expect(form).toBeHidden();
    await expect(list).toContainText(`01 Jan 2026 – ${dayShown(lastDay)}`);
    await expect(list.getByRole("button", { name: "End date for 2.25% + 0.00% cess, from 01 Jan 2026" })).toHaveText("Change end date");
  });

  test("owner reads, searches, adds and ends HSN rates", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/gst/settings/");
    await openTab(page, "HSN rates");
    const list = page.getByTestId("hsn-rate-list");
    await expect(list).toContainText("98765432");
    await expect(list).toContainText("123456");
    await expect(list).toContainText("5555");
    await expect(list).toContainText("2.25%");

    // Search by digits; a single digit only shows a hint.
    await page.getByTestId("hsn-search").fill("1");
    await expect(page.getByText("Type at least 2 digits to search.")).toBeVisible();
    await page.getByTestId("hsn-search").fill("1234");
    await expect(list.getByText("98765432")).toBeHidden();
    await expect(list.getByText("5555")).toBeHidden();
    await expect(list.getByText("123456", { exact: true })).toBeVisible();
    await page.getByTestId("hsn-search").fill("");

    // Add one.
    const form = page.getByTestId("hsn-rate-form");
    await page.getByTestId("add-hsn-rate").click();
    await form.getByLabel("HSN code").fill("12");
    await form.getByRole("button", { name: "Save HSN rate" }).click();
    await expect(form.getByText("Enter a 4, 6 or 8 digit HSN code.")).toBeVisible();
    await form.getByLabel("HSN code").fill("7777");
    await form.getByRole("combobox", { name: "Tax rate" }).click();
    await page.getByRole("option", { name: "2.25% + 0.00% cess, from 01 Jan 2026" }).click();
    await pickDate(page, form, "Valid from", 1);
    await form.getByRole("button", { name: "Save HSN rate" }).click();
    await expect(form).toBeHidden();
    await expect(list).toContainText("7777");

    // The same HSN already has a rate in that period.
    await page.getByTestId("add-hsn-rate").click();
    await form.getByLabel("HSN code").fill("1234");
    await form.getByRole("combobox", { name: "Tax rate" }).click();
    await page.getByRole("option", { name: "2.25% + 0.00% cess, from 01 Jan 2026" }).click();
    await pickDate(page, form, "Valid from", 1);
    await form.getByRole("button", { name: "Save HSN rate" }).click();
    await expect(form.getByText("This HSN already has a rate in part of this period.")).toBeVisible();

    // A rate that ended before the start doesn't cover it: shown under the start date.
    await form.getByLabel("HSN code").fill("8888");
    await form.getByRole("combobox", { name: "Tax rate" }).click();
    await page.getByRole("option", { name: "6.75% + 1.10% cess, from 01 Apr 2025" }).click();
    await form.getByRole("button", { name: "Save HSN rate" }).click();
    await expect(form.getByText(/This rate applies from 2025-04-01 to 2025-12-31/)).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(form).toBeHidden();

    // End the new one.
    const end = page.getByTestId("hsn-rate-end-form");
    await list.getByRole("button", { name: `End date for HSN 7777, from ${dayShown(1)} – until further notice` }).click();
    await pickDate(page, end, "Valid to", lastDay);
    await end.getByRole("button", { name: "Save end date" }).click();
    await expect(end).toBeHidden();
    await expect(list).toContainText(`${dayShown(1)} – ${dayShown(lastDay)}`);
  });

  test("tax rate filter narrows the HSN rates", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/gst/settings/");
    await openTab(page, "HSN rates");
    const list = page.getByTestId("hsn-rate-list");
    await page.getByTestId("hsn-filters").getByRole("combobox", { name: "Tax rate" }).click();
    await page.getByRole("option", { name: "6.75% + 1.10% cess, from 01 Apr 2025" }).click();
    await expect(list.getByText("5555")).toBeVisible();
    await expect(list.getByText("98765432")).toBeHidden();
  });

  test("with no rates the screen says so and HSN rates can't be added", async ({ page }) => {
    await page.addInitScript(() => sessionStorage.setItem("meno.mock.gst", "empty"));
    await signUpThroughForm(page);
    await page.goto("/gst/settings/");
    await openTab(page, "Tax rates");
    await expect(page.getByText("No tax rates yet.")).toBeVisible();
    await expect(page.getByText("pick a common medicine rate")).toBeVisible();
    await openTab(page, "HSN rates");
    await expect(page.getByText("No HSN rates yet.")).toBeVisible();
    await expect(page.getByTestId("add-hsn-rate")).toBeEnabled();
    await expect(page.getByTestId("hsn-needs-rate")).toContainText("No tax rates yet");
    await page.getByTestId("open-tax-rates").click();
    await expect(page.getByRole("tab", { name: "Tax rates" })).toHaveAttribute("aria-selected", "true");
  });

  test("keyboard: open a form with Enter, close it with Esc, / finds the HSN search", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/gst/settings/");
    await page.getByRole("tab", { name: "Tax rates" }).focus();
    await page.keyboard.press("Enter");
    const add = page.getByTestId("add-tax-rate");
    await expect(add).toBeEnabled();
    await add.focus();
    await page.keyboard.press("Enter");
    const form = page.getByTestId("tax-rate-form");
    await expect(form).toBeVisible();
    await expect(form.getByLabel("Rate (%)")).toBeFocused();
    await page.keyboard.press("Escape");
    await expect(form).toBeHidden();

    await openTab(page, "HSN rates");
    await expect(page.getByTestId("hsn-search")).toBeVisible();
    await page.locator("body").click({ position: { x: 5, y: 5 } });
    await page.keyboard.press("/");
    await expect(page.getByTestId("hsn-search")).toBeFocused();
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
    await page.goto("/gst/settings/");
    await expect(page.getByText("You don’t have permission to change GST settings.")).toBeVisible();
    await expect(page.getByRole("tab", { name: "Tax rates" })).toBeHidden();
  });
});
