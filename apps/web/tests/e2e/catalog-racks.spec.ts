import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Rack management happy path (CAT-07) on the MSW mocks: the list, search and filters, adding a rack, a repeated code in
 * the same branch, edit and deactivate, putting medicines on a rack and the no-permission notice. The racks are synthetic.
 */
async function openRacks(page: Page) {
  await page.goto("/inventory/racks/");
  await expect(page.getByRole("heading", { level: 1, name: "Rack management" })).toBeVisible();
  await expect(page.getByTestId("rack-list")).toBeVisible();
}

const rows = (page: Page) => page.getByTestId("rack-list").locator("li");

test.describe("rack management", () => {
  test("owner sees the racks, searches and filters", async ({ page }) => {
    await signUpThroughForm(page);
    await openRacks(page);
    await expect(rows(page)).toHaveCount(4); // the inactive one is hidden under Active
    await expect(rows(page).filter({ hasText: "Front shelf" })).toContainText("A-01");
    await expect(rows(page).filter({ hasText: "Back store" })).toContainText("Anna Nagar shop");

    await page.getByTestId("rack-search").fill("fridge");
    await expect(rows(page)).toHaveCount(1);
    await page.getByTestId("rack-search").press("Escape");
    await expect(rows(page)).toHaveCount(4);

    await page.getByRole("radio", { name: "Inactive" }).click();
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page)).toContainText("Inactive");
    await page.getByRole("radio", { name: "All" }).click();
    await expect(rows(page)).toHaveCount(5);

    await page.getByRole("radio", { name: "Active", exact: true }).click();
    await page.getByRole("combobox", { name: "Branch" }).click();
    await page.getByRole("option", { name: "Anna Nagar shop" }).click();
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page)).toContainText("B-01");
  });

  test("owner adds a rack, a repeated code is refused under the field, then it is edited and made inactive", async ({ page }) => {
    await signUpThroughForm(page);
    await openRacks(page);
    const form = page.getByTestId("rack-form");

    // Nothing filled in: the Zod messages.
    await page.getByTestId("add-rack").click();
    await form.getByRole("button", { name: "Save" }).click();
    await expect(form.getByText("Choose the branch.")).toBeVisible();
    await expect(form.getByText("Enter a rack code.")).toBeVisible();
    await expect(form.getByText("Enter the rack name.")).toBeVisible();

    // A bad code.
    await form.getByLabel("Code").fill("a b");
    await form.getByRole("button", { name: "Save" }).click();
    await expect(form.getByText("Use 1 to 20 letters, digits, hyphens or slashes.")).toBeVisible();

    // A code already used in that branch is the API's answer; the code is upper-cased on the way.
    await form.getByRole("combobox", { name: /Branch/ }).click();
    await page.getByRole("option", { name: "Main shop" }).click();
    await form.getByLabel("Code").fill("a-01");
    await form.getByLabel("Name").fill("Another front shelf");
    await form.getByRole("button", { name: "Save" }).click();
    await expect(form.getByText("This branch already has a rack with this code.")).toBeVisible();

    // The same code in the other branch is fine.
    await form.getByRole("combobox", { name: /Branch/ }).click();
    await page.getByRole("option", { name: "Anna Nagar shop" }).click();
    await form.getByLabel("Note").fill("Near the door");
    await form.getByRole("button", { name: "Save" }).click();
    await expect(form).toBeHidden();
    await expect(rows(page).filter({ hasText: "Another front shelf" })).toContainText("A-01");
    await expect(rows(page).filter({ hasText: "Another front shelf" })).toContainText("Near the door");

    // Edit the name, then make it inactive.
    await page.getByRole("button", { name: "Edit rack A-01" }).nth(1).click();
    await expect(form.getByText("Anna Nagar shop")).toBeVisible(); // the branch is shown, not editable
    await form.getByLabel("Name").fill("Door shelf");
    await form.getByRole("button", { name: "Save" }).click();
    await expect(rows(page).filter({ hasText: "Door shelf" })).toHaveCount(1);
    await page.getByRole("button", { name: "Edit rack A-01" }).nth(1).click();
    await form.getByRole("checkbox", { name: "Active" }).uncheck();
    await form.getByRole("button", { name: "Save" }).click();
    await expect(rows(page).filter({ hasText: "Door shelf" })).toHaveCount(0);
    await page.getByRole("radio", { name: "Inactive" }).click();
    await expect(rows(page).filter({ hasText: "Door shelf" })).toContainText("Inactive");
  });

  test("medicines are put on a rack, moved, seen on the medicine and taken off", async ({ page }) => {
    await signUpThroughForm(page);
    await openRacks(page);
    await page.getByRole("button", { name: "Medicines on rack A-01" }).click();
    const sheet = page.getByTestId("rack-items");
    await expect(sheet.getByTestId("rack-items-empty")).toBeVisible();
    await sheet.getByTestId("rack-item").fill("para");
    const first = sheet.getByTestId("rack-item-results").getByRole("option").first();
    await first.click();
    const name = (await sheet.getByTestId("rack-chosen").locator("li span").first().textContent()) ?? "";
    await sheet.getByTestId("rack-place").click();
    await expect(sheet.getByTestId("rack-items-list")).toContainText(name);
    await page.keyboard.press("Escape");
    await expect(page.getByRole("button", { name: "Medicines on rack A-01" })).toHaveText("1 medicine");

    // A rack with medicines can't be made inactive.
    await page.getByRole("button", { name: "Edit rack A-01" }).click();
    await page.getByTestId("rack-form").getByRole("checkbox", { name: "Active" }).uncheck();
    await page.getByTestId("rack-form").getByRole("button", { name: "Save" }).click();
    await expect(page.getByTestId("rack-form")).toContainText("This rack still holds 1 medicine.");
    await page.keyboard.press("Escape");

    // Putting it on another rack of the branch moves it; then it comes off.
    await page.getByRole("button", { name: "Medicines on rack A-02" }).click();
    await sheet.getByTestId("rack-item").fill(name.slice(0, 12));
    await sheet.getByTestId("rack-item-results").getByRole("option", { name }).first().click();
    await sheet.getByTestId("rack-place").click();
    await expect(sheet.getByTestId("rack-items-list")).toContainText(name);
    await page.getByRole("button", { name: `Take ${name} off this rack` }).click();
    await expect(sheet.getByTestId("rack-items-empty")).toBeVisible();
  });

  test("a medicine's own page sets its rack", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/items/");
    await page.getByTestId("items-list").getByRole("link").or(page.getByRole("link", { name: /Paracetamol/ })).first().click();
    const card = page.getByTestId("item-racks");
    await expect(card).toContainText("No rack set yet.");
    await card.getByTestId("item-rack-select").click();
    await page.getByRole("option", { name: /A-02/ }).click();
    await card.getByTestId("item-rack-save").click();
    await expect(card).toContainText("Counter drawer · Main shop");
    await card.getByRole("button", { name: "Take off rack A-02" }).click();
    await expect(card).toContainText("No rack set yet.");
  });

  test("Esc closes the drawer and the form is keyboard friendly", async ({ page }) => {
    await signUpThroughForm(page);
    await openRacks(page);
    await page.getByTestId("add-rack").click();
    await expect(page.getByTestId("rack-form")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page.getByTestId("rack-form")).toBeHidden();
    await page.getByRole("button", { name: "Edit rack A-02" }).click();
    await expect(page.getByTestId("rack-form").getByLabel("Code")).toBeFocused();
  });

  test("a failed load shows a friendly error and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.racks", "error"));
    await page.goto("/inventory/racks/");
    await expect(page.getByText("Something went wrong on our side. Try again in a moment.")).toBeVisible({ timeout: 15_000 });
    await page.evaluate(() => sessionStorage.removeItem("meno.mock.racks"));
    await page.getByRole("button", { name: "Try again" }).click();
    await expect(page.getByTestId("rack-list")).toBeVisible();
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
    await page.goto("/inventory/racks/");
    await expect(page.getByText("You don’t have permission to see racks.")).toBeVisible();
    await expect(page.getByTestId("rack-list")).toBeHidden();
    await expect(page.getByTestId("add-rack")).toBeHidden();
  });
});
