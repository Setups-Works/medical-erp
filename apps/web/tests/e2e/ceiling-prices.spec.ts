import { expect, test, type Locator, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * NPPA / DPCO ceiling prices (/compliance/ceiling-prices, CMP-12) on the MSW mocks: the honest banners, the empty states,
 * recording an entry (validation, a medicine picked from the catalog, an overlap the API refuses), its details and
 * "End this entry", the MRP check results (one over, one within, one with no GST rate) at the counter PC and phone widths,
 * and someone without the permission. Prices are synthetic placeholders, never real NPPA values. Not a sidebar row.
 */
const MONTHS = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"];
const now = new Date();
/** The 1st of the current month, as the calendar names it: never later than today, so it is a valid notification date. */
const firstOfMonth = `1 ${MONTHS[now.getMonth()]} ${now.getFullYear()}`;

async function pickFirst(page: Page, scope: Locator, label: string) {
  await scope.getByRole("button", { name: label, exact: true }).click();
  await page.getByRole("button", { name: firstOfMonth, exact: true }).click();
}

const useSample = (page: Page) => page.evaluate(() => sessionStorage.setItem("meno.mock.ceiling", "sample"));

async function open(page: Page) {
  await signUpThroughForm(page);
  await page.goto("/compliance/ceiling-prices/");
  await expect(page.getByRole("heading", { level: 1, name: "Ceiling prices" })).toBeVisible();
}

test.describe("ceiling prices", () => {
  test("says where the prices come from and that the check only advises, and starts empty", async ({ page }) => {
    await open(page);
    await expect(page.getByTestId("ceiling-notes")).toContainText("Ceiling prices are entered by your pharmacy from NPPA notifications. Marunthagam does not supply or update them.");
    await expect(page.getByTestId("ceiling-notes")).toContainText("Advisory only: purchase and billing do not check these prices until they are built.");
    await expect(page.getByTestId("ceiling-list")).toContainText("No ceiling prices recorded.");
    await page.getByRole("tab", { name: "MRP check" }).click();
    await expect(page.getByTestId("mrp-list")).toContainText("Nothing to check yet.");
  });

  test("owner records an entry, is told about an overlap, reads the details and ends it", async ({ page }) => {
    await open(page);
    await page.getByTestId("ceiling-add").click();
    const form = page.getByTestId("ceiling-form");
    await page.getByTestId("ceiling-save").click();
    await expect(form.getByText("Choose the medicine.")).toBeVisible();
    await expect(form.getByText("Enter the ceiling price.")).toBeVisible();
    await expect(form.getByText("Choose the date it starts.")).toBeVisible();
    await expect(form.getByText("Enter the notification number.")).toBeVisible();
    await expect(form.getByText("Choose the notification date.")).toBeVisible();

    await form.getByTestId("ceiling-medicine").fill("paracetamol 650");
    await form.getByTestId("ceiling-medicine-results").getByRole("option", { name: /Paracetamol 650 Tablet/ }).click();
    await form.getByTestId("ceiling-price").fill("0");
    await page.getByTestId("ceiling-save").click();
    await expect(form.getByText("Enter a ceiling price above zero.")).toBeVisible();
    await form.getByTestId("ceiling-price").fill("12.5");
    await pickFirst(page, form, "Applies from");
    await form.getByTestId("ceiling-notification-no").fill("S.O. 1 (E) TEST");
    await pickFirst(page, form, "Notification date");
    await page.getByTestId("ceiling-save").click();

    const list = page.getByTestId("ceiling-list");
    await expect(list).toContainText("Paracetamol 650 Tablet");
    await expect(list).toContainText("₹12.50");
    await expect(list).toContainText("S.O. 1 (E) TEST");
    await expect(list).toContainText("In force");
    await expect(page.getByTestId("ceiling-summary")).toContainText("1 in force");

    // The same medicine again overlaps the open-ended entry: the API's answer shows under the date.
    await page.getByTestId("ceiling-add").click();
    await form.getByTestId("ceiling-medicine").fill("paracetamol 650");
    await form.getByTestId("ceiling-medicine-results").getByRole("option", { name: /Paracetamol 650 Tablet/ }).click();
    await form.getByTestId("ceiling-price").fill("11");
    await pickFirst(page, form, "Applies from");
    await form.getByTestId("ceiling-notification-no").fill("S.O. 2 (E) TEST");
    await pickFirst(page, form, "Notification date");
    await page.getByTestId("ceiling-save").click();
    await expect(form.getByText("This medicine already has a ceiling price for these dates. End the current entry first.")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(form).toBeHidden();

    // Details, then "End this entry" with its confirmation.
    await list.getByText("Paracetamol 650 Tablet").click();
    const details = page.getByTestId("ceiling-details");
    await expect(details).toContainText("S.O. 1 (E) TEST");
    await expect(details).toContainText("per pack, excluding GST");
    await page.getByTestId("ceiling-end").click();
    const dialog = page.getByTestId("ceiling-end-dialog");
    await dialog.getByTestId("ceiling-end-confirm").click();
    await expect(dialog.getByText("Choose the last day this ceiling price applies.")).toBeVisible();
    await dialog.getByRole("button", { name: "Keep it" }).click();
    await expect(dialog).toBeHidden();
    await expect(page.getByTestId("ceiling-end")).toBeVisible();

    await page.getByTestId("ceiling-end").click();
    await pickFirst(page, dialog, "Last day it applies");
    await dialog.getByTestId("ceiling-end-confirm").click();
    await expect(dialog).toBeHidden();
    await expect(page.getByTestId("ceiling-end")).toHaveCount(0);
    await expect(details).toContainText("to");
  });

  test("search needs two letters and the status filter narrows the list", async ({ page }) => {
    await open(page);
    await useSample(page);
    await page.goto("/compliance/ceiling-prices/");
    const list = page.getByTestId("ceiling-list");
    await expect(list).toContainText("Paracetamol 650 Tablet");
    await expect(list).toContainText("Cetirizine 10 Tablet");
    await page.getByTestId("ceiling-search").fill("c");
    await expect(page.getByText("Type at least 2 characters to search.")).toBeVisible();
    await page.getByTestId("ceiling-search").fill("cetir");
    await expect(list).toContainText("Cetirizine 10 Tablet");
    await expect(list.getByText("Paracetamol 650 Tablet")).toBeHidden();
    await page.getByTestId("ceiling-search").fill("zzzz");
    await expect(list).toContainText("No ceiling prices match.");
    await page.getByTestId("ceiling-search").fill("");
    await page.getByRole("radio", { name: "Ended or not started" }).click();
    await expect(list).toContainText("No ceiling prices match.");
    await page.getByRole("radio", { name: "In force" }).click();
    await expect(list).toContainText("Paracetamol 650 Tablet");
  });

  test("MRP check shows what is over, within and without a GST rate, and fits the screen", async ({ page }) => {
    await open(page);
    await useSample(page);
    await page.goto("/compliance/ceiling-prices/");
    await page.getByRole("tab", { name: "MRP check" }).click();
    const list = page.getByTestId("mrp-list");
    await expect(list).toContainText("PCM-B1");
    await expect(list).toContainText("Over ceiling");
    await expect(list).toContainText("₹200.00");
    await expect(list).toContainText("₹89.2857");
    await expect(list).toContainText("Within ceiling");
    await expect(list).toContainText("No GST rate");
    await expect(page.getByTestId("mrp-summary")).toHaveText("1 over · 1 within · 1 with no GST rate");

    await page.getByRole("radio", { name: "Over", exact: true }).click();
    await expect(list).toContainText("PCM-B1");
    await expect(list.getByText("CTZ-B1")).toBeHidden();
    await page.getByRole("radio", { name: "No GST rate" }).click();
    await expect(list).toContainText("ORS-B1");
    await expect(list.getByText("PCM-B1")).toBeHidden();
    await page.getByRole("radio", { name: "All" }).click();
    await expect(list).toContainText("CTZ-B1");

    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
    expect(overflow).toBeLessThanOrEqual(1);
  });

  test("someone without the permission is turned away", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    await expect(page).toHaveURL(/\/dashboard\/$/);
    await page.goto("/compliance/ceiling-prices/");
    await expect(page.getByText("You don’t have permission to see ceiling prices.")).toBeVisible();
    await expect(page.getByTestId("ceiling-add")).toHaveCount(0);
  });

  test("the keyboard reaches the tabs and the add button", async ({ page }) => {
    await open(page);
    await page.getByRole("tab", { name: "Ceiling prices" }).focus();
    await page.keyboard.press("ArrowRight");
    await expect(page.getByRole("tab", { name: "MRP check" })).toBeFocused();
    await page.keyboard.press("ArrowLeft");
    await page.getByTestId("ceiling-add").focus();
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("ceiling-form")).toBeVisible();
  });
});
