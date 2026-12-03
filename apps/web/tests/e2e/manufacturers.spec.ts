import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Manufacturer master happy path (CAT-16) on the MSW mocks: the owner adds a marketer with a GSTIN, is told about a wrong
 * check character and a repeated GSTIN, edits it to also make medicines, filters by role and makes it inactive. The
 * GSTINs are synthetic test values with a correct check character.
 */
test.describe("manufacturer master", () => {
  test("owner adds, edits and deactivates a company", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/manufacturers/");
    await expect(page.getByRole("heading", { name: "Manufacturers" })).toBeVisible();
    // The two synthetic makers of the mock catalogue are there already.
    await expect(page.getByTestId("manufacturer-list")).toContainText("Demo Remedies Ltd");

    const form = page.getByTestId("manufacturer-form");
    await page.getByTestId("add-manufacturer").click();
    await form.getByLabel("Company name").fill("Beta Marketing");
    await form.getByRole("checkbox", { name: /Makes medicines/ }).uncheck();
    await form.getByRole("checkbox", { name: /marketer/ }).check();
    await form.getByLabel("GSTIN").fill("33ABCDE1234F1Z8");
    await form.getByRole("button", { name: "Save" }).click();
    await expect(page.getByText("This GSTIN has a typing mistake: the last character doesn't match.")).toBeVisible();
    await form.getByLabel("GSTIN").fill("33ABCDE1234F1Z7");
    await form.getByLabel("Contact person").fill("Asha Rao");
    await form.getByLabel("Mobile number").fill("98765 43210");
    await form.getByRole("button", { name: "Save" }).click();
    const list = page.getByTestId("manufacturer-list");
    await expect(list.getByText("Beta Marketing", { exact: true })).toBeVisible();
    await expect(list).toContainText("33ABCDE1234F1Z7");
    await expect(list).toContainText("Asha Rao · 9876543210");

    // The same GSTIN on another company is refused by the API.
    await page.getByTestId("add-manufacturer").click();
    await form.getByLabel("Company name").fill("Gamma Pharma");
    await form.getByLabel("GSTIN").fill("33ABCDE1234F1Z7");
    await form.getByRole("button", { name: "Save" }).click();
    await expect(page.getByText("Another company already has this GSTIN.")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(form).toBeHidden();

    // Role filter: marketers only.
    await page.getByRole("radio", { name: "Marketers" }).click();
    await expect(list.getByText("Beta Marketing", { exact: true })).toBeVisible();
    await expect(list.getByText("Demo Remedies Ltd")).toBeHidden();
    await page.getByRole("radio", { name: "All", exact: true }).first().click();

    // Edit: it makes medicines too, then inactive.
    await list.getByRole("button", { name: "Edit Beta Marketing" }).click();
    await form.getByRole("checkbox", { name: /Makes medicines/ }).check();
    await form.getByRole("button", { name: "Save" }).click();
    await expect(list).toContainText("Manufacturer and marketer");
    await list.getByRole("button", { name: "Edit Beta Marketing" }).click();
    await form.getByRole("checkbox", { name: "Active" }).uncheck();
    await form.getByRole("button", { name: "Save" }).click();
    await expect(list.getByText("Beta Marketing")).toBeHidden(); // inactive: hidden under the Active filter
  });

  test("Fetch fills the name and address from the GST portal", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/manufacturers/");
    await page.getByTestId("add-manufacturer").click();
    const form = page.getByTestId("manufacturer-form");
    await form.getByLabel("GSTIN").fill("33ABCDE1234F1Z7");
    await form.getByTestId("gstin-fetch").click();
    await expect(form.getByLabel("Company name")).toHaveValue("Demo Medicals");
    await expect(form.getByLabel("Address")).toHaveValue(/12 Demo Street/);
    await expect(page.getByText(/filled from the GST portal/)).toBeVisible();
  });
});
