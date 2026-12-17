import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Purchase import mapping wizard (/purchase/import, PUR-04, Hub #512) on the MSW mocks. Runs on counter-pc and phone. */
const BILL = ["Item Code,Product,Batch No,Exp Date,Qty,PTR,MRP", 'ANA-1,"Para, 650",B1,12/27,10,20.50,30', "ANA-2,Unknown Item,B2,2027,0,x,40"].join("\n");

async function chooseSupplierAndFile(page: Page, content = BILL, name = "bill.csv") {
  await page.getByTestId("import-supplier-picker-results").getByRole("button").first().click();
  await page.getByTestId("import-file").setInputFiles({ name, mimeType: "text/csv", buffer: Buffer.from(content) });
}

test.describe("purchase import mapping wizard", () => {
  test("maps columns and item codes, flags bad lines, and remembers them for the supplier", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/import/");
    await expect(page.getByRole("heading", { level: 1, name: "Purchase import" })).toBeVisible();
    await expect(page.getByTestId("import-next")).toBeDisabled();

    await chooseSupplierAndFile(page);
    await page.getByTestId("import-next").click();
    // Distributor headers are guessed; nothing required is missing.
    await expect(page.getByTestId("import-columns-step")).toContainText("Batch No");
    await expect(page.getByTestId("import-missing")).toHaveCount(0);
    await page.getByTestId("import-next").click();

    await expect(page.getByTestId("import-unmatched")).toContainText("2 of 2");
    await page.getByTestId("import-code-0-search").fill("para");
    await page.getByTestId("import-code-0-results").getByRole("button").first().click();
    await expect(page.getByTestId("import-unmatched")).toContainText("1 of 2");
    await page.getByTestId("import-next").click();

    const lines = page.getByTestId("import-line");
    await expect(lines).toHaveCount(2);
    await expect(lines.nth(0)).not.toContainText("No medicine matched");
    await expect(lines.nth(1)).toContainText("Expiry isn't MM/YY or MM/YYYY");
    await expect(lines.nth(1)).toContainText("No medicine matched");

    // The next bill from the same supplier matches on its own.
    await page.getByRole("button", { name: "Read another file" }).click();
    await page.getByTestId("import-file").setInputFiles({ name: "next.csv", mimeType: "text/csv", buffer: Buffer.from(BILL) });
    await page.getByTestId("import-next").click();
    await page.getByTestId("import-next").click();
    await expect(page.getByTestId("import-unmatched")).toContainText("1 of 2");
  });

  test("a file that isn't CSV is refused, and masters imports are one link away", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/purchase/import/");
    await chooseSupplierAndFile(page, "x", "bill.xlsx");
    await expect(page.getByTestId("import-file-error")).toContainText("Choose a CSV file");
    await page.getByTestId("purchase-import-centre-link").click();
    await expect(page).toHaveURL(/\/admin\/imports\/$/);
  });
});
