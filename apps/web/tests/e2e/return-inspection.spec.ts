import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Return inspection (RET-08) on the MSW mocks: the honest empty state, six made-up returned lines (five on draft returns, one on a
 * posted return), the Pending / Inspected / All tabs with counts, recording a result and a note per line, changing it, the batch
 * expiry beside the choices, a 409 "Someone else changed this line. Reload.", a closed return read only, the "does not move stock"
 * copy, the search, a failed load with Try again, a person without the permission and the keyboard. Runs on the desktop and the
 * phone project (the lines are cards: no sideways scroll).
 */
const lines = (page: Page) => page.getByTestId("ri-line");
const line = (page: Page, item: string) => lines(page).filter({ hasText: item });
const setFlag = (page: Page, value: string | null) =>
  page.evaluate((v) => (v === null ? sessionStorage.removeItem("meno.mock.returninspection") : sessionStorage.setItem("meno.mock.returninspection", v)), value);
const tab = (page: Page, name: RegExp) => page.getByRole("radio", { name });

test.describe("return inspection", () => {
  test("an empty worklist says nothing is waiting and never claims stock moves", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/returns/inspection/");
    await expect(page.getByRole("heading", { level: 1, name: "Return inspection" })).toBeVisible();
    await expect(page.getByText("No returned items waiting for inspection.")).toBeVisible();
    await expect(page.getByTestId("ri-not-built")).toContainText("Recording the result does not move stock. Putting stock back and the damaged-stock bucket are not built yet.");
    await expect(tab(page, /^Pending \(0\)$/)).toBeVisible();
  });

  test("pending lines show the item, batch, expiry, quantity and where they came from, with counts on the tabs", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "sample");
    await page.goto("/returns/inspection/");
    await expect(lines(page)).toHaveCount(5);
    await expect(tab(page, /^Pending \(5\)$/)).toBeVisible();
    await expect(tab(page, /^Inspected \(1\)$/)).toBeVisible();
    await expect(tab(page, /^All \(6\)$/)).toBeVisible();
    const tablet = line(page, "Sample Tablet 500");
    await expect(tablet).toContainText("Qty 2");
    await expect(tablet).toContainText("Batch B-1001");
    await expect(tablet.getByTestId("ri-expiry")).toContainText("Expires");
    await expect(tablet.getByTestId("ri-meta")).toContainText("SR/26-27/3101");
    await expect(tablet.getByTestId("ri-meta")).toContainText("Invoice INV/26-27/2101");
    await expect(tablet.getByTestId("ri-meta")).toContainText("Sample Customer");
    // A batch already past its date says so, a line without a batch says that.
    await expect(line(page, "Example Syrup 100 ml").getByTestId("ri-expiry")).toContainText("Expired");
    await expect(line(page, "Demo Ointment 15 g")).toContainText("No batch");
    await expect(tablet.getByRole("radio")).toHaveText(["Saleable", "Damaged", "Expired"]);
    // Cards, not a wide table: nothing scrolls sideways on the phone or the counter PC.
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
    expect(overflow).toBeLessThanOrEqual(1);
  });

  test("a result is saved with a note, the line moves to Inspected and can be changed there", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "sample");
    await page.goto("/returns/inspection/");
    const tablet = line(page, "Sample Tablet 500");
    await expect(tablet.getByTestId("ri-save")).toBeDisabled();
    await tablet.getByRole("radio", { name: "Damaged" }).click();
    await tablet.getByTestId("ri-note").fill("Box crushed");
    await tablet.getByTestId("ri-save").click();
    await expect(page.getByTestId("ri-message")).toContainText("Sample Tablet 500 marked damaged.");
    await expect(lines(page)).toHaveCount(4);
    await expect(tab(page, /^Pending \(4\)$/)).toBeVisible();
    await expect(tab(page, /^Inspected \(2\)$/)).toBeVisible();
    await tab(page, /^Inspected/).click();
    await expect(lines(page)).toHaveCount(2);
    const saved = line(page, "Sample Tablet 500");
    await expect(saved.getByTestId("ri-badge")).toHaveText("Damaged");
    await expect(saved.getByTestId("ri-note")).toHaveValue("Box crushed");
    await expect(saved.getByTestId("ri-inspected-by")).toContainText("Inspected by Sample Pharmacist");
    // Changing it needs a real change; then the new version is sent.
    await expect(saved.getByTestId("ri-save")).toBeDisabled();
    await saved.getByRole("radio", { name: "Saleable" }).click();
    await saved.getByTestId("ri-save").click();
    await expect(page.getByTestId("ri-message")).toContainText("Sample Tablet 500 marked saleable.");
    await expect(line(page, "Sample Tablet 500").getByTestId("ri-badge")).toHaveText("Saleable");
    // It survives a reload (the mock keeps it in the session, like the real API keeps it).
    await page.reload();
    await tab(page, /^Inspected/).click();
    await expect(line(page, "Sample Tablet 500").getByTestId("ri-badge")).toHaveText("Saleable");
  });

  test("a line of a posted return is read only with the reason", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "sample");
    await page.goto("/returns/inspection/");
    await tab(page, /^Inspected/).click();
    const posted = line(page, "Demo Cream 30 g");
    await expect(posted.getByTestId("ri-badge")).toHaveText("Expired");
    await expect(posted.getByTestId("ri-reason")).toContainText("This return is closed");
    await expect(posted.getByRole("radio", { name: "Saleable" })).toBeDisabled();
    await expect(posted.getByTestId("ri-save")).toBeDisabled();
    // The All tab lists the five pending lines and the inspected one.
    await tab(page, /^All/).click();
    await expect(lines(page)).toHaveCount(6);
  });

  test("someone else saving first shows the reload message and Reload brings the latest", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "sample");
    await page.goto("/returns/inspection/");
    const syrup = line(page, "Example Syrup 100 ml");
    await page.evaluate(() => sessionStorage.setItem("meno.mock.returninspection.conflict", "1"));
    await syrup.getByRole("radio", { name: "Expired" }).click();
    await syrup.getByTestId("ri-save").click();
    await expect(syrup.getByTestId("ri-error")).toContainText("Someone else changed this line. Reload.");
    await syrup.getByTestId("ri-reload").click();
    await expect(lines(page)).toHaveCount(5);
    // Reloaded, the same save now works.
    const again = line(page, "Example Syrup 100 ml");
    await again.getByRole("radio", { name: "Expired" }).click();
    await again.getByTestId("ri-save").click();
    await expect(page.getByTestId("ri-message")).toContainText("Example Syrup 100 ml marked expired.");
  });

  test("the note stops at 200 characters", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "sample");
    await page.goto("/returns/inspection/");
    const tablet = line(page, "Sample Tablet 500");
    await tablet.getByRole("radio", { name: "Damaged" }).click();
    await tablet.getByTestId("ri-note").fill("x".repeat(250));
    await expect(tablet.getByTestId("ri-note")).toHaveValue("x".repeat(200));
  });

  test("the search narrows the lines and waits for a second letter", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "sample");
    await page.goto("/returns/inspection/");
    await page.getByTestId("ri-search").fill("a");
    await expect(page.getByText("Type at least 2 letters to search.")).toBeVisible();
    await expect(lines(page)).toHaveCount(5);
    await page.getByTestId("ri-search").fill("3102");
    await expect(lines(page)).toHaveCount(2);
    await page.getByTestId("ri-search").fill("zzzz");
    await expect(page.getByText("No returned items match.")).toBeVisible();
  });

  test("a failed load says so and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "error");
    await page.goto("/returns/inspection/");
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible();
    await setFlag(page, "sample");
    await page.getByRole("button", { name: "Try again" }).click();
    await expect(lines(page)).toHaveCount(5);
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
    await page.goto("/returns/inspection/");
    await expect(page.getByTestId("ri-denied")).toContainText("You don’t have permission to inspect returned items.");
  });

  test("someone who can see but not save gets the choices disabled with the reason", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "sample");
    // The invited billing operator has neither permission by default, so the owner grants the viewing one only.
    await page.goto("/admin/permissions/");
    const cell = page.getByTestId("permission-matrix").getByRole("checkbox", { name: "Billing operator: See returned items waiting for inspection" });
    await expect(cell).not.toBeChecked();
    await cell.click();
    await expect(cell).toBeChecked();
    await page.goto("/invite?token=demo-invite");
    await page.getByLabel("Your name").fill("Test Cashier");
    await page.getByLabel("Mobile").fill("9876543299");
    await page.getByLabel(/^Password/).fill("e2e-pass-12345");
    await page.getByLabel("Type it again").fill("e2e-pass-12345");
    await page.getByRole("button", { name: "Join and sign in" }).click();
    await expect(page).toHaveURL(/\/dashboard\/$/);
    await setFlag(page, "sample");
    await page.goto("/returns/inspection/");
    await expect(page.getByTestId("ri-view-only")).toContainText("You can see returned items but not record a result.");
    const tablet = line(page, "Sample Tablet 500");
    await expect(tablet.getByRole("radio", { name: "Damaged" })).toBeDisabled();
    await expect(tablet.getByTestId("ri-save")).toBeDisabled();
    await expect(tablet.getByTestId("ri-reason")).toContainText("You can see returned items but not record a result");
  });

  test("the choices and the note work from the keyboard", async ({ page }) => {
    await signUpThroughForm(page);
    await setFlag(page, "sample");
    await page.goto("/returns/inspection/");
    await expect(lines(page)).toHaveCount(5);
    await page.locator("body").press("/");
    await expect(page.getByTestId("ri-search")).toBeFocused();
    const tablet = line(page, "Sample Tablet 500");
    // Arrow keys move through Saleable, Damaged, Expired; Enter in the note saves.
    await tablet.getByRole("radio").first().focus();
    await page.keyboard.press("ArrowRight");
    await expect(tablet.getByRole("radio", { name: "Damaged" })).toBeChecked();
    await page.keyboard.press("ArrowRight");
    await expect(tablet.getByRole("radio", { name: "Expired" })).toBeChecked();
    await tablet.getByTestId("ri-note").focus();
    await page.keyboard.type("Damp pack");
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("ri-message")).toContainText("Sample Tablet 500 marked expired.");
  });
});
