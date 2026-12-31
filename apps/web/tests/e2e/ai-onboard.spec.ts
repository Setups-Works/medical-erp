import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Add medicines from a bill (/masters/items/ai-onboard, MKT-09) on the MSW mocks. Runs on counter-pc and phone. Made-up products. */
const BILL = ["Item Code,Product,HSN,Batch No,Exp Date,Qty,PTR,MRP", "EX-1,Examplol 5,30049099,B1,12/27,10,20.50,30", "EX-2,Unreadable Thing,,B2,11/27,4,8.00,14", "EX-3,Examplol 10,30049099,B3,10/27,2,30.00,44"].join("\n");

const flag = (page: Page, value: string) => page.evaluate((v) => sessionStorage.setItem("meno.mock.aiItems", v), value);

async function toMedicines(page: Page) {
  await page.getByTestId("import-supplier-picker-results").getByRole("button").first().click();
  await page.getByTestId("import-file").setInputFiles({ name: "bill.csv", mimeType: "text/csv", buffer: Buffer.from(BILL) });
  await page.getByTestId("import-next").click();
  await page.getByTestId("import-next").click();
  await expect(page.getByTestId("import-unmatched")).toContainText("3 of 3");
}

test.describe("add medicines from a bill", () => {
  test("the owner switches it on, the AI proposes, the person adds each medicine and the bill becomes a draft", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/items/ai-onboard/");
    // Client-side moves only from here: the mock keeps the switches in memory.
    await page.getByRole("link", { name: "Assistant settings" }).last().click();
    await page.getByTestId("ai-accept").check();
    await page.getByTestId("ai-enabled").check();
    await page.getByTestId("ai-save").click();
    await expect(page.getByTestId("ai-settings")).toContainText("Accepted on");
    await page.goBack();
    await expect(page.getByTestId("ai-onboard-off")).toContainText("sent to the AI service provider");
    await page.getByTestId("ai-onboard-switch").click();
    await expect(page.getByTestId("ai-onboard-ready")).toContainText("48 AI questions left");
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth)).toBe(true);

    await toMedicines(page);
    const asked = page.waitForRequest((r) => r.url().endsWith("/assistant/item-proposals") && r.method() === "POST");
    await page.getByTestId("onboard-read").click();
    // Batch, expiry, quantity and prices stay here.
    expect((await asked).postDataJSON()).toEqual({ headings: ["Item Code", "Product", "HSN"], lines: [{ row: 2, cells: ["EX-1", "Examplol 5", "30049099"] }, { row: 3, cells: ["EX-2", "Unreadable Thing", ""] }] });
    await expect(page.getByTestId("onboard-proposal-0")).toContainText("Examplol 5 Tablet · Examplol 5 mg · Example Labs");
    await expect(page.getByTestId("onboard-proposal-2")).toContainText("Examplol 10 Tablet");
    await expect(page.getByText("The AI couldn’t read this line.")).toBeVisible();
    // Nothing is matched or saved until the person adds it.
    await expect(page.getByTestId("import-unmatched")).toContainText("3 of 3");

    await page.getByTestId("onboard-new-0").click();
    await expect(page.getByTestId("onboard-name")).toHaveValue("Examplol 5 Tablet");
    await expect(page.getByTestId("onboard-hsn")).toHaveValue("30049099");
    await expect(page.getByText("Guessed by the AI, not on the bill. Check it on the pack.").first()).toBeVisible();
    await expect(page.getByRole("combobox", { name: "Schedule" })).toContainText("Not set yet");
    await page.getByTestId("onboard-name").fill("");
    await page.getByTestId("onboard-add").click();
    await expect(page.getByText("Enter the medicine name.")).toBeVisible();
    await page.getByTestId("onboard-name").fill("Examplol 5 Tablet");
    await page.getByTestId("onboard-add").click();
    await expect(page.getByTestId("import-unmatched")).toContainText("2 of 3");
    await expect(page.getByTestId("import-code-item")).toHaveText("Examplol 5 Tablet");

    // The unread one by hand.
    await page.getByTestId("onboard-new-1").click();
    await expect(page.getByTestId("onboard-name")).toHaveValue("Unreadable Thing");
    await page.getByTestId("onboard-add").click();
    await expect(page.getByTestId("import-unmatched")).toContainText("1 of 3");

    await page.getByTestId("import-next").click();
    await expect(page.getByTestId("import-draft")).toContainText("2 of 3 lines");
    await page.getByTestId("import-invoice-no").fill("EX/101");
    await page.getByTestId("import-create-draft").click();
    await expect(page).toHaveURL(/\/purchase\/invoices\/new\/\?id=/);
  });

  test("without a provider key it says what is needed and works by hand", async ({ page }) => {
    await signUpThroughForm(page);
    await flag(page, "nokey");
    await page.goto("/masters/items/ai-onboard/");
    await expect(page.getByTestId("ai-onboard-no-provider")).toContainText("needs a key and a model from an AI provider");
    await toMedicines(page);
    await expect(page.getByTestId("onboard-read")).toHaveCount(0);
    await page.getByTestId("onboard-new-0").click();
    await expect(page.getByTestId("onboard-name")).toHaveValue("Examplol 5");
    await page.getByTestId("onboard-add").click();
    await expect(page.getByTestId("import-unmatched")).toContainText("2 of 3");
  });

  test("an older server and a switched-off assistant are explained", async ({ page }) => {
    await signUpThroughForm(page);
    await flag(page, "old");
    await page.goto("/masters/items/ai-onboard/");
    await expect(page.getByTestId("ai-onboard-old-server")).toBeVisible();
    await flag(page, "");
    await page.reload();
    await expect(page.getByTestId("ai-onboard-assistant-off")).toContainText("Switch the AI assistant on first");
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
    await page.goto("/masters/items/ai-onboard/");
    await expect(page.getByText("You don’t have permission to add medicines from a bill.")).toBeVisible();
  });
});
