import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Add supplier and Add customer (PTY-01/02/03, PTY-16 to PTY-19, PTY-24) on the MSW mocks: the owner opens the page from the
 * list, fills identity, GST, contact, billing address (a PIN fills the district) and a licence, saves and lands on the
 * details with everything. Rules show next to their fields. The data is synthetic. The mocks keep state in memory, so
 * the pages are reached by clicking, never by reload.
 */
// Synthetic GSTIN with a correct check character (33 = Tamil Nadu).
const GSTIN = "33BBBBB1111B1ZU";

async function choose(page: Page, label: string, option: string) {
  await page.getByRole("combobox", { name: label }).click();
  await page.getByRole("option", { name: option, exact: true }).click();
}

test.describe("add supplier", () => {
  test("owner adds a supplier with a contact, an address and a licence", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/");
    await page.getByTestId("add-supplier").click();
    await expect(page.getByRole("heading", { level: 1, name: "Add supplier" })).toBeVisible();

    await page.getByTestId("party-name").fill("Synthetic Distributors");
    await choose(page, "Supplier type", "Distributor");
    await choose(page, "GST registration type", "Regular");
    await page.getByTestId("party-gstin").fill(GSTIN);
    await page.getByTestId("contact-0-person").fill("Primary Person");
    await page.getByTestId("contact-0-mobile").fill("9876543210");
    await page.getByTestId("address-0-line1").fill("1 Example Street");
    await page.getByTestId("address-0-pin").fill("600001");
    // The PIN is known to the mock directory: the district is filled and the state follows the GSTIN.
    await expect(page.getByTestId("address-0-district")).toHaveValue("Chennai");
    await expect(page.getByTestId("address-0")).toContainText("Set by the GSTIN");
    await page.getByTestId("address-0").getByRole("combobox", { name: /City/ }).fill("Chennai");
    await page.getByTestId("party-credit-days").fill("30");

    await page.getByTestId("add-licence").click();
    await choose(page, "Kind", "Drug licence");
    await choose(page, "Form", "Form 20B");
    await page.getByTestId("licence-0").getByLabel("Number").fill("DL-SYN-001");
    await page.getByTestId("licence-0").getByRole("button", { name: "Valid to", exact: true }).click();
    const now = new Date();
    const month = now.toLocaleString("en-US", { month: "long" });
    await page.getByRole("button", { name: `28 ${month} ${now.getFullYear()}`, exact: true }).click();

    await page.getByRole("button", { name: "Save supplier" }).click();
    await expect(page.getByRole("heading", { level: 1, name: "Synthetic Distributors" })).toBeVisible();
    await expect(page.getByTestId("supplier-profile")).toContainText("SUP-000001");
    await expect(page.getByTestId("supplier-profile")).toContainText(GSTIN);
    await expect(page.getByTestId("party-contacts")).toContainText("Primary Person");
    await expect(page.getByTestId("party-addresses")).toContainText("1 Example Street");
    await expect(page.getByTestId("party-licences")).toContainText("DL-SYN-001");

    // The scan of that licence (PTY-19): upload it, then it can be downloaded.
    await page.getByTestId("licence-scan-input").setInputFiles({ name: "licence.pdf", mimeType: "application/pdf", buffer: Buffer.from("%PDF-1.4 synthetic") });
    const download = page.waitForEvent("download");
    await page.getByTestId("licence-scan-download").click();
    expect((await download).suggestedFilename()).toBe("licence-DL-SYN-001.pdf");
  });

  test("rules show next to their fields and nothing is sent until they pass", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/");
    await page.getByTestId("add-supplier").click();

    await page.getByRole("button", { name: "Save supplier" }).click();
    await expect(page.getByText("Name is required.")).toBeVisible();
    await expect(page.getByText("Choose the type.")).toBeVisible();
    await expect(page.getByText("Choose the GST registration type.")).toBeVisible();
    await expect(page.getByText("The primary contact needs a mobile number.")).toBeVisible();
    await expect(page.getByText("Enter a 6-digit PIN code.")).toBeVisible();

    // A regular supplier needs a GSTIN; an unregistered one cannot have one.
    await choose(page, "GST registration type", "Regular");
    await page.getByTestId("party-gstin").fill("33BBBBB1111B1ZA");
    await page.getByRole("button", { name: "Save supplier" }).click();
    await expect(page.getByText("This GSTIN has a typing mistake")).toBeVisible();
    await choose(page, "GST registration type", "Unregistered");
    await expect(page.getByTestId("party-gstin")).toBeDisabled();
    await expect(page.getByTestId("party-gstin")).toHaveValue("");
  });

  test("a duplicate name is refused by the API and shown at the name", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/");
    await page.getByTestId("add-supplier").click();
    await page.getByTestId("party-name").fill("Sample Distributors");
    await choose(page, "Supplier type", "Other");
    await choose(page, "GST registration type", "Unregistered");
    await page.getByTestId("contact-0-person").fill("Primary Person");
    await page.getByTestId("contact-0-mobile").fill("9876543210");
    await page.getByTestId("address-0-line1").fill("1 Example Street");
    await page.getByTestId("address-0-pin").fill("600001");
    await choose(page, "State", "Tamil Nadu");
    await page.getByTestId("address-0").getByRole("combobox", { name: /City/ }).fill("Chennai");
    await page.getByRole("button", { name: "Save supplier" }).click();
    await expect(page.getByText("A supplier with this name already exists.")).toBeVisible();
  });
});

test.describe("add customer", () => {
  test("owner adds a retailer with credit and opens it", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await page.getByTestId("add-customer").click();
    await expect(page.getByRole("heading", { level: 1, name: "Add customer" })).toBeVisible();

    await page.getByTestId("party-name").fill("Synthetic Retail Chemists");
    await choose(page, "Customer type", "Retailer (pharmacy)");
    await choose(page, "GST registration type", "Regular");
    await page.getByTestId("party-gstin").fill(GSTIN);
    await page.getByTestId("contact-0-person").fill("Shop Owner");
    await page.getByTestId("contact-0-mobile").fill("9876543211");
    await page.getByTestId("address-0-line1").fill("5 Example Road");
    await page.getByTestId("address-0-pin").fill("600001");
    await page.getByTestId("address-0").getByRole("combobox", { name: /City/ }).fill("Chennai");
    await page.getByTestId("party-credit-days").fill("15");
    await page.getByTestId("party-credit-limit").fill("50000");
    await page.getByRole("button", { name: "Save customer" }).click();

    await expect(page.getByRole("heading", { level: 1, name: "Synthetic Retail Chemists" })).toBeVisible();
    await expect(page.getByTestId("customer-profile")).toContainText("RET-000001");
    await expect(page.getByTestId("customer-profile")).toContainText("Retailer");
    await expect(page.getByTestId("customer-business")).toContainText("15 days");
    await expect(page.getByTestId("party-gst")).toContainText("50000.00");
  });

  test("a retail person needs only a name, a phone and an address", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/customers/");
    await page.getByTestId("add-customer").click();
    await page.getByTestId("party-name").fill("Synthetic Person");
    await choose(page, "Customer type", "Retail (person)");
    await choose(page, "GST registration type", "Unregistered");
    await page.getByTestId("contact-0-person").fill("Synthetic Person");
    await page.getByTestId("contact-0-mobile").fill("+91 98765 43212");
    await page.getByTestId("address-0-line1").fill("9 Example Lane");
    await page.getByTestId("address-0-pin").fill("110001");
    await expect(page.getByTestId("pin-lookup")).toContainText("Central Delhi");
    await expect(page.getByTestId("address-0-district")).toHaveValue("Central Delhi");
    await page.getByTestId("address-0").getByRole("combobox", { name: /City/ }).fill("New Delhi");
    await page.keyboard.press("Control+Enter");
    await expect(page.getByRole("heading", { level: 1, name: "Synthetic Person" })).toBeVisible();
    await expect(page.getByTestId("customer-profile")).toContainText("CUS-000001");
  });
});

test.describe("GSTIN fetch (PTY-15)", () => {
  test("Fetch fills what is empty, and a cancelled GSTIN is refused on save", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/masters/suppliers/");
    await page.getByTestId("add-supplier").click();

    // Nothing typed: Fetch asks for the GSTIN, and a wrong one is caught before any lookup.
    await page.getByTestId("gstin-fetch").click();
    await expect(page.getByText("Enter the GSTIN to fetch details.")).toBeVisible();
    await page.getByTestId("party-gstin").fill("33BBBBB1111B1ZA");
    await page.getByTestId("gstin-fetch").click();
    await expect(page.getByText(/Check the GSTIN/)).toBeVisible();

    // A good one fills the name, registration type and billing address, and says so.
    await page.getByTestId("party-gstin").fill(GSTIN);
    await page.getByTestId("gstin-fetch").click();
    await expect(page.getByTestId("gstin-result")).toContainText("Demo Pharma Private Limited");
    await expect(page.getByTestId("party-name")).toHaveValue("Demo Medicals");
    await expect(page.getByTestId("address-0-line1")).toHaveValue("12 Demo Street");
    await expect(page.getByRole("combobox", { name: "GST registration type" })).toContainText("Regular");

    // What was typed is never overwritten: a second fetch leaves an edited name alone.
    await page.getByTestId("party-name").fill("My Own Name");
    await page.getByTestId("gstin-fetch").click();
    await expect(page.getByTestId("gstin-result")).toBeVisible();
    await expect(page.getByTestId("party-name")).toHaveValue("My Own Name");

    // The portal now says cancelled: the form says so, and saving is refused on the GSTIN field.
    await page.evaluate(() => sessionStorage.setItem("meno.mock.gstin", "cancelled"));
    await page.getByTestId("gstin-fetch").click();
    await expect(page.getByTestId("gstin-result")).toContainText("GSTIN cancelled");
    await choose(page, "Supplier type", "Distributor");
    await page.getByTestId("contact-0-person").fill("Primary Person");
    await page.getByTestId("contact-0-mobile").fill("9876543210");
    await page.getByTestId("address-0").getByRole("combobox", { name: /City/ }).fill("Demo City");
    await page.getByRole("button", { name: "Save supplier" }).click();
    await expect(page.getByText(/shows this GSTIN as cancelled, so it can.t be saved/).first()).toBeVisible();
    await expect(page).toHaveURL(/\/masters\/suppliers\/new\/?$/);
  });

  test("a portal that is down never blocks the form", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.gstin", "down"));
    await page.goto("/masters/customers/");
    await page.getByTestId("add-customer").click();
    await page.getByTestId("party-gstin").fill(GSTIN);
    await page.getByTestId("gstin-fetch").click();
    await expect(page.getByTestId("gstin-result")).toContainText("Couldn't verify now");
    await expect(page.getByTestId("party-name")).toHaveValue("");
  });
});
