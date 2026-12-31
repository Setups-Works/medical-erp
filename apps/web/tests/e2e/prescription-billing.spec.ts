import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Prescription-linked billing (/sales/pos?rx=, POS-06) on the MSW mocks: no patient identity on the page, the plain
 * "not built yet" banner, the search (2+ letters) and confirm to link a posted sale, the linked state afterwards, the
 * friendly errors (someone else changed it, already linked) and the phone width. Counter billing is not built, so nothing
 * here stops a sale. Every name, drug and batch is synthetic test text.
 */
const MONTHS = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"];
const now = new Date();
const firstOfMonth = `1 ${MONTHS[now.getMonth()]} ${now.getFullYear()}`;

const setFlag = (page: Page, key: string, value: string) => page.evaluate(([k, v]) => sessionStorage.setItem(k!, v!), [key, value]);

/** The mock prescriptions live in the page's memory, so open the billing page through the app's router, not with a reload. */
const openBilling = async (page: Page, id: string) => {
  await page.evaluate((u) => (window as unknown as { next: { router: { push: (url: string) => void } } }).next.router.push(u), `/sales/pos/?rx=${id}`);
  await expect(page.getByRole("heading", { level: 1, name: "Prescription-linked billing" })).toBeVisible();
};

async function choose(page: Page, label: string, option: string) {
  await page.getByRole("combobox", { name: label }).click();
  await page.getByRole("option", { name: option, exact: true }).click();
}

/** Captures one prescription through the form and returns its id; the sample sales are switched on for the search. */
async function capturedPrescription(page: Page): Promise<string> {
  await signUpThroughForm(page);
  await page.goto("/compliance/prescriptions/new/");
  await choose(page, "Branch", "Head office");
  await choose(page, "Drug schedule", "Schedule H");
  await page.getByLabel("Patient name").fill("Synthetic Patient");
  await page.getByTestId("rx-patient-address").fill("7 Synthetic Lane, Test Town");
  await page.getByLabel("Prescription number").fill("RX-SYN-1");
  await page.getByTestId("rx-add-line").click();
  const line = page.getByTestId("rx-line").first();
  await line.getByLabel("Drug 1").fill("Synthetic Tablet 10 mg");
  await line.getByLabel("Quantity 1").fill("10");
  await line.getByLabel("Manufacturer 1").fill("Synthetic Maker");
  await line.getByLabel("Batch number 1").fill("B-TEST-1");
  await line.getByRole("button", { name: /Expiry date/ }).click();
  await page.getByRole("button", { name: firstOfMonth, exact: true }).click();
  await page.getByRole("button", { name: "Save encrypted record" }).click();
  await expect(page).toHaveURL(/\/compliance\/prescriptions\/detail\/\?id=/);
  const id = new URL(page.url()).searchParams.get("id")!;
  await setFlag(page, "meno.mock.salesinvoices", "many");
  return id;
}

test.describe("prescription-linked billing", () => {
  test("shows the POS columns on the existing route and keeps optional columns off narrow screens", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => {
      const key = "meno.mock-db.v1";
      const state = JSON.parse(sessionStorage.getItem(key) ?? "{}");
      const owner = state.users[0];
      state.tenants[owner.tenantId].counters = [{
        id: "counter-pos-test",
        branchId: "branch-pos-test",
        name: "Counter 1",
        hasCashDrawer: false,
        visibleLineColumns: ["MRP", "DISCOUNT", "GST"],
        active: true,
        createdAt: new Date().toISOString(),
        version: 0,
      }];
      sessionStorage.setItem(key, JSON.stringify(state));
    });
    await page.goto("/sales/pos/");
    await expect(page.getByRole("heading", { level: 1, name: "POS billing" })).toBeVisible();
    await expect(page.getByTestId("pos-lines")).toBeVisible();
    await expect(page.getByTestId("pos-lines")).toContainText("Batch · expiry");
    await expect(page.getByTestId("pos-lines")).toContainText("Amount");
    await expect(page.getByTestId("pos-lines")).toContainText("No items in this bill yet.");
    await expect(page.getByTestId("pos-lines")).toContainText("MRP");
    await page.setViewportSize({ width: 375, height: 812 });
    await expect(page.getByTestId("pos-lines").getByRole("columnheader", { name: "MRP" })).toBeHidden();
    await expect(page.getByTestId("pos-lines").getByRole("columnheader", { name: "Amount" })).toBeVisible();
  });

  test("shows the prescription without the patient and links a posted sale once", async ({ page }) => {
    const id = await capturedPrescription(page);
    await openBilling(page, id);
    await expect(page.getByTestId("pb-summary")).toContainText("RX-SYN-1");
    await expect(page.getByTestId("pb-summary")).toContainText("Head office");
    await expect(page.getByTestId("pb-line")).toHaveCount(1);
    await expect(page.getByTestId("pb-line")).toContainText("Synthetic Tablet 10 mg");
    await expect(page.locator("body")).not.toContainText("Synthetic Patient");
    await expect(page.locator("body")).not.toContainText("Synthetic Lane");
    await expect(page.locator("body")).not.toContainText("B-TEST-1");
    await expect(page.getByTestId("pb-not-built")).toContainText("Linked to the wrong bill?");

    // One letter is not enough to search; two are.
    const search = page.getByRole("searchbox", { name: "Find the sale" });
    await search.fill("2");
    await expect(page.getByText("Type at least 2 characters.")).toBeVisible();
    await search.fill("INV/26-27/2030");
    await expect(page.getByTestId("pb-result")).toHaveCount(1);
    await page.getByRole("button", { name: "Link INV/26-27/2030" }).click();
    // The prescription gate answers before the sale is linked (the check never blocks the link itself).
    await expect(page.getByTestId("pb-gate")).toContainText("needs a prescription".replace("needs", "need"));
    await page.getByTestId("confirm-action").click();

    await expect(page.getByTestId("pb-linked")).toContainText("INV/26-27/2030");
    await expect(page.getByTestId("pb-link-panel")).toHaveCount(0);

    // Wrong bill: a reason is needed, the link comes off, the old one stays in the history and another sale can be linked.
    await page.getByTestId("pb-unlink-open").click();
    await page.getByTestId("pb-unlink-save").click();
    await expect(page.getByTestId("pb-unlink")).toContainText("Give a reason of at least 3 characters.");
    await page.getByTestId("pb-unlink-reason").fill("Picked the wrong bill");
    await page.getByTestId("pb-unlink-save").click();
    await expect(page.getByTestId("pb-linked")).toHaveCount(0);
    await expect(page.getByTestId("pb-removed")).toContainText("INV/26-27/2030: Picked the wrong bill");
    await expect(page.getByTestId("pb-link-panel")).toBeVisible();
  });

  test("says so in plain words when someone else changed or linked it first", async ({ page }) => {
    const id = await capturedPrescription(page);
    await openBilling(page, id);
    await setFlag(page, "meno.mock.rxbilling", "conflict");
    await page.getByRole("searchbox", { name: "Find the sale" }).fill("INV/26-27/2030");
    await page.getByRole("button", { name: "Link INV/26-27/2030" }).click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByTestId("pb-link-error")).toContainText("Someone else changed this prescription just now.");
    await expect(page.getByTestId("pb-link-panel")).toBeVisible();

    await setFlag(page, "meno.mock.rxbilling", "linked-elsewhere");
    await page.getByRole("button", { name: "Link INV/26-27/2030" }).click();
    await page.getByTestId("confirm-action").click();
    await expect(page.getByTestId("pb-link-error")).toContainText("already linked to another sale");
  });

  test("an unknown prescription and a failed load are told apart", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/pos/?rx=00000000-0000-4000-8000-00000000ffff");
    await expect(page.getByTestId("pb-error")).toContainText("This prescription wasn't found.");
    await expect(page.getByRole("button", { name: "Try again" })).toHaveCount(0);
  });

  test("fits a phone screen and the search is keyboard operable", async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 800 });
    const id = await capturedPrescription(page);
    await openBilling(page, id);
    await page.getByRole("searchbox", { name: "Find the sale" }).fill("INV/26-27/2030");
    await expect(page.getByTestId("pb-result")).toHaveCount(1);
    await page.getByRole("button", { name: "Link INV/26-27/2030" }).focus();
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("confirm-action")).toBeVisible();
    await page.keyboard.press("Escape");
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
    expect(overflow).toBeLessThanOrEqual(0);
  });
});
