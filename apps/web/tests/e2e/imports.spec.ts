import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Import centre happy path (PLT-16, ADM-06) on the MSW mocks: the owner reads what the file needs from the API, uploads a
 * CSV (made here, synthetic medicines only), watches it being checked, reads the row errors, downloads them, approves
 * and sees the rows added. Also: a file that can never work, a discard, running the file again, the keyboard, and a
 * person without the permission.
 */
const FILE = ["Medicine name,Dosage form,MRP", "Paracetamol 500 mg,Tablet,32.50", "Cetirizine 10 mg,Tablet,18", ",Syrup,40", "Amoxicillin 250 mg,Capsule,abc"].join("\n");

async function upload(page: Page, name: string, content: string) {
  await page.getByTestId("import-file-input").setInputFiles({ name, mimeType: "text/csv", buffer: Buffer.from(content) });
  await page.getByTestId("upload-submit").click();
}

test.describe("import centre", () => {
  test("all imports shows jobs from every type and opens each job with its own columns", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/imports/?type=items");
    await upload(page, "all-medicines.csv", "Medicine name\nParacetamol 500 mg\n");
    await expect(page.getByTestId("job-status")).toHaveText("Ready to import");
    await page.getByTestId("back-to-imports").click();

    await page.getByRole("radio", { name: "Suppliers" }).click();
    await expect(page.getByTestId("import-columns")).toContainText("Supplier name");
    await upload(page, "all-suppliers.csv", "Supplier name\nExample Distributors\n");
    await expect(page.getByTestId("job-status")).toHaveText("Ready to import");
    await page.getByTestId("back-to-imports").click();

    await page.getByRole("radio", { name: "All imports" }).click();
    const table = page.getByTestId("jobs-table");
    await expect(table).toContainText("Medicines");
    await expect(table).toContainText("Suppliers");
    await expect(table).toContainText("all-medicines.csv");
    await expect(table).toContainText("all-suppliers.csv");

    await table.getByText("all-suppliers.csv").click();
    await expect(page.getByTestId("job-detail")).toContainText("Suppliers");
    await expect(page.getByTestId("rows-table")).toContainText("Supplier name");
    await page.getByTestId("back-to-imports").click();
    await expect(page.getByTestId("jobs-table")).toBeVisible();
  });

  test("owner uploads, reviews the errors, approves and sees the rows added", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/imports/?type=items");
    await expect(page.getByRole("heading", { name: "Import centre" })).toBeVisible();

    // What the file needs comes from the API.
    const columns = page.getByTestId("import-columns");
    await expect(columns).toContainText("Medicine name");
    await expect(columns.getByText("Required").first()).toBeVisible();
    const [template] = await Promise.all([page.waitForEvent("download"), page.getByTestId("download-template").click()]);
    expect(template.suggestedFilename()).toBe("items-template.csv");
    await expect(page.getByTestId("jobs-list")).toContainText("No medicines imports yet");

    await upload(page, "medicines.csv", FILE);
    await expect(page).toHaveURL(/job=/);
    await expect(page.getByTestId("job-detail")).toContainText("medicines.csv");
    await expect(page.getByTestId("job-status")).toHaveText("Ready to import");
    await expect(page.getByTestId("count-total")).toHaveText("4");
    await expect(page.getByTestId("count-valid")).toHaveText("2");
    await expect(page.getByTestId("count-errors")).toHaveText("2");

    // Opens on the errors, each in words with its column.
    const rows = page.getByTestId("rows-table");
    await expect(rows).toContainText("Enter the medicine name.");
    await expect(rows).toContainText("MRP: MRP must be an amount like 32.50.");
    await expect(rows.getByText("Row")).toBeVisible();
    await page.getByTestId("rows-tab-valid").click();
    await expect(page.getByTestId("rows-table")).toContainText("Paracetamol 500 mg");

    const [errorFile] = await Promise.all([page.waitForEvent("download"), page.getByTestId("download-errors").click()]);
    expect(errorFile.suggestedFilename()).toBe("medicines-errors.csv");

    // Approve: the dialog says error rows are skipped.
    await page.getByTestId("approve-import").click();
    const dialog = page.getByRole("dialog");
    await expect(dialog).toContainText("2 rows with errors are skipped");
    await dialog.getByTestId("confirm-action").click();
    await expect(page.getByTestId("job-status")).toHaveText("Imported");
    await expect(page.getByTestId("count-created")).toHaveText("2");
    await expect(page.getByTestId("approve-import")).toBeHidden();
    await page.getByTestId("rows-tab-created").click();
    await expect(page.getByTestId("rows-table")).toContainText("Cetirizine 10 mg");

    // Back to the list: the job is there.
    await page.getByTestId("back-to-imports").click();
    await expect(page.getByTestId("jobs-table")).toContainText("medicines.csv");
    await expect(page.getByTestId("jobs-table")).toContainText("Imported");
  });

  test("a file that can never work is explained, and an unknown column is only a warning", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/imports/");
    await page.getByTestId("import-file-input").setInputFiles({ name: "notes.pdf", mimeType: "application/pdf", buffer: Buffer.from("x") });
    await expect(page.getByTestId("import-file-problem")).toContainText("CSV or Excel");
    await expect(page.getByTestId("upload-submit")).toBeDisabled();

    await upload(page, "wrong.csv", "Colour,Size\nred,1\n");
    await expect(page.getByText("The file is missing a required column.")).toBeVisible();
    await expect(page).not.toHaveURL(/job=/);

    await upload(page, "extra.csv", "Medicine name,Shelf\nCetirizine 10 mg,A1\n");
    await expect(page.getByTestId("job-status")).toHaveText("Ready to import");
    await expect(page.getByTestId("job-warnings")).toContainText("Shelf");
  });

  test("owner discards an import and runs the file again; Esc goes back", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/imports/");
    await upload(page, "one.csv", "Medicine name\nParacetamol 500 mg\n");
    await expect(page.getByTestId("job-status")).toHaveText("Ready to import");
    const first = page.url();

    await page.getByTestId("discard-import").click();
    await page.getByRole("dialog").getByTestId("confirm-action").click();
    await expect(page.getByTestId("job-status")).toHaveText("Discarded");
    await expect(page.getByTestId("approve-import")).toBeHidden();

    await page.getByTestId("rerun-import").click();
    await expect(page).not.toHaveURL(first);
    await expect(page.getByTestId("job-status")).toHaveText("Ready to import");
    await expect(page.getByTestId("approve-import")).toBeVisible();

    await page.keyboard.press("Escape");
    await expect(page.getByTestId("upload-card")).toBeVisible();
    await page.getByRole("combobox", { name: "Status" }).click();
    await page.getByRole("option", { name: "Discarded" }).click();
    await expect(page.getByTestId("jobs-table")).toContainText("one.csv");
  });

  test("the upload can be reached and used with the keyboard", async ({ page, isMobile }) => {
    test.skip(isMobile, "keyboard only matters on the counter PC");
    await signUpThroughForm(page);
    await page.goto("/admin/imports/");
    await page.getByTestId("choose-file").focus();
    await expect(page.getByTestId("choose-file")).toBeFocused();
    await expect(page.getByTestId("upload-submit")).toBeDisabled();
    await page.getByTestId("import-file-input").setInputFiles({ name: "k.csv", mimeType: "text/csv", buffer: Buffer.from("Medicine name\nParacetamol 500 mg\n") });
    await expect(page.getByTestId("import-file-name")).toHaveText("k.csv");
    await page.getByTestId("upload-submit").focus();
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("job-status")).toHaveText("Ready to import");
    await page.getByTestId("approve-import").focus();
    await page.keyboard.press("Enter");
    await expect(page.getByRole("dialog")).toBeVisible();
    await expect(page.getByRole("dialog").getByRole("button", { name: "Cancel" })).toBeFocused(); // Enter never confirms by accident
    await page.keyboard.press("Escape");
    await expect(page.getByRole("dialog")).toBeHidden();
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
    await page.goto("/admin/imports/");
    await expect(page.getByText("You don’t have permission to see imports.")).toBeVisible();
    await expect(page.getByTestId("upload-card")).toBeHidden();
  });
});

test.describe("create missing masters (CAT-29)", () => {
  test("unknown manufacturers are listed for review and created on approval", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/imports/?type=items");
    await page.getByTestId("create-missing").check();
    await upload(page, "makers.csv", "Medicine name,Manufacturer\nAlpha 5,Brand New Labs\nBeta 10,brand new labs\n");
    const list = page.getByTestId("new-masters");
    await expect(list).toContainText("Brand New Labs");
    await expect(list).toContainText("2 rows");
    await expect(page.getByText("Will be created when you approve")).toBeVisible();
  });

  // PLT-26: files from other software are off until the business switches them on in Settings.
  test("a file from other software is read by its own column names once the setting is on", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/admin/imports/?type=items");
    await expect(page.getByTestId("import-source")).toHaveCount(0);

    await page.goto("/admin/");
    await page.getByTestId("setting-imports.sources_enabled").check();
    await page.getByTestId("save-settings").click();
    await expect(page.getByText("Settings saved.")).toBeVisible();

    await page.goto("/admin/imports/?type=items");
    await page.getByTestId("import-source").click();
    await page.getByRole("option", { name: "Marg ERP" }).click();
    await upload(page, "marg.csv", "Item Name,Company,HSN\nParacetamol 650,Acme Labs,3004\n");
    // The row is read through the Marg names (no "Medicine name" column in the file).
    await expect(page.getByTestId("job-detail")).toBeVisible();
    await expect(page.getByText("Paracetamol 650")).toBeVisible();
  });
});
