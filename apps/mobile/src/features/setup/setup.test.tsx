import { QueryClientProvider } from "@tanstack/react-query";
import { act, fireEvent, screen, waitFor } from "@testing-library/react-native";
import { router } from "expo-router";
import { queryClient } from "@/api/queryClient";
import { session } from "@/api/session";
import { answer, json } from "../../../tests/support/phone";
import { renderScreen } from "../../../tests/support/render";
import { SetupScreen } from "./SetupScreen";

jest.mock("expo-secure-store", () => jest.requireActual("../../../tests/support/phone").secureStoreMock());
jest.mock("expo-router", () => ({ router: { navigate: jest.fn() }, useFocusEffect: jest.fn() }));

const phone = (globalThis as unknown as { mockPhone: { pick: { uri: string; text: string } | null; camera: object; scan: { onCameraReady: () => void }; shared: unknown[]; paper: Map<string, string> } }).mockPhone;
/** Keeps what is sent, as the phone's own form does. */
class SentForm {
  parts: [string, unknown][] = [];
  append(name: string, value: unknown) {
    this.parts.push([name, value]);
  }
}

const o = (code: string, label: string) => ({ code, label });
const OPTIONS = {
  lists: {
    business_type: [o("RETAIL", "Retail shop"), o("WHOLESALE", "Wholesale")],
    branch_count: [o("ONE", "One"), o("MANY", "More")],
    catalogue_size: [o("SMALL", "Under 2,000"), o("LARGE", "More")],
    current_software: [o("NONE", "None"), o("OTHER", "Other")],
    language: [o("EN", "English"), o("TA", "Tamil")],
    registration_type: [o("REGULAR", "Regular"), o("UNREGISTERED", "Not registered")],
    paper_size: [o("A4", "A4"), o("A5", "A5")],
    setting_group: [o("PRINTING", "Printing")],
  },
  settings: [{ key: "invoice.paper_size", type: "LIST", listCode: "paper_size", defaultValue: "A4", label: "Bill paper", groupCode: "PRINTING" }, { key: "pricing.round", type: "BOOLEAN", defaultValue: "true", label: "Round the total", groupCode: "PRINTING" }],
  states: [{ code: "33", name: "Tamil Nadu" }, { code: "32", name: "Kerala" }],
  financialYearStartMonth: 4,
};
const CODES = ["BUSINESS", "COMPANY", "LICENCES", "BRANCHES", "BOOKS", "CONFIGURATION", "DATA"];
const COMPANY = { registrationType: "REGULAR", gstin: "33AAJCN0778N1ZZ", legalName: "Sample Medicals", pan: "AAJCN0778N", addressLine1: "1 Sample Road", pin: "600001", city: "Chennai", stateCode: "33" };

type Call = { method: string; path: string; body: unknown; headers: Headers };
let calls: Call[];
let done: Set<string>;
/** Answers for one test, by "METHOD path". */
let own: Record<string, (call: Call) => Response>;
const checklist = (live = false) => ({ live, goLiveDate: live ? "2027-01-02" : undefined, steps: CODES.map((code) => ({ code, available: true, required: code !== "DATA", status: done.has(code) ? "DONE" : "TODO" })) });
const step = (code: string, answer: unknown) => () => {
  done.add(code);
  return json(200, answer);
};
const sent = (method: string, path: string) => calls.filter((c) => c.method === method && c.path === path);

function serve(call: Call): Response {
  const at = `${call.method} ${call.path}`;
  const usual: Record<string, (call: Call) => Response> = {
    "GET /auth/me": () => json(200, { permissions: ["tenancy.onboarding.manage", "tenancy.numbering.manage", "catalog.item.view", "catalog.item.manage", "imports.job.manage"] }),
    "GET /me/edition": () => json(200, { code: "RETAIL" }),
    "GET /auth/verification": () => json(200, { mobileVerified: false, emailVerified: false }),
    "POST /auth/verify-mobile/send": () => json(202),
    "POST /auth/verify-email/resend": () => json(202),
    "GET /onboarding": () => json(200, checklist()),
    "GET /onboarding/options": () => json(200, OPTIONS),
    "GET /onboarding/business": () => json(200, {}),
    "PUT /onboarding/business": step("BUSINESS", {}),
    "GET /onboarding/company": () => new Response(null, { status: 204 }),
    "PUT /onboarding/company": step("COMPANY", COMPANY),
    "GET /onboarding/licences": () => json(200, { licences: {}, required: ["DRUG_RETAIL"], scanned: [] }),
    "PUT /onboarding/licences": step("LICENCES", {}),
    "PUT /onboarding/licences/DRUG_RETAIL/scan": () => new Response(null, { status: 204 }),
    "GET /onboarding/branches": () => json(200, { branches: [], suggestion: { name: "Sample Medicals", code: "HO", addressLine1: "1 Sample Road", pin: "600001", city: "Chennai", stateCode: "33" } }),
    "POST /onboarding/branches": step("BRANCHES", {}),
    "GET /onboarding/books": () => new Response(null, { status: 204 }),
    "PUT /onboarding/books": step("BOOKS", {}),
    "GET /onboarding/configuration": () => json(200, {}),
    "PUT /onboarding/configuration": step("CONFIGURATION", {}),
    "GET /number-series": () => json(200, { items: [{ preview: "INV/26-27/00001" }] }),
    "POST /onboarding/data": () => {
      done.add("DATA");
      return json(200, checklist());
    },
    "GET /onboarding/go-live": () => json(200, { ready: false, checks: [] }),
    "GET /items": () => json(200, { totalItems: 0, items: [] }),
    "GET /items/add-options": () => json(200, { manufacturers: [{ name: "Sample Labs" }], dosageForms: ["Tablet"], schedules: [] }),
    "GET /items/hsn-codes": () => json(200, { items: [{ code: "30049099", description: "Other medicines", rate: "5.00" }, { code: "30059040", description: "Bandages", rate: "5.00" }] }),
    "GET /medicine-reference/search": () => json(200, { hits: [] }),
    "GET /items/hsn-tax": () => json(200, { mapped: true, rate: "5.00" }),
    "GET /reference/pincodes/600001": () => json(200, { pincode: "600001", district: "Chennai", stateCode: "33", localities: ["George Town"] }),
  };
  return (own[at] ?? usual[at] ?? (() => json(404, {})))(call);
}

const press = (name: string | RegExp) => fireEvent.press(screen.getByRole("button", { name }));
const tap = (words: string | RegExp) => fireEvent.press(screen.getByText(words));
const type = (label: string, text: string, index = 0) => fireEvent.changeText(screen.getAllByLabelText(label)[index]!, text);
async function open(...saved: string[]) {
  done = new Set(saved);
  await renderScreen(<QueryClientProvider client={queryClient}><SetupScreen /></QueryClientProvider>);
}

beforeEach(async () => {
  jest.useFakeTimers({ now: new Date("2027-01-02T06:00:00Z"), doNotFake: ["nextTick", "setImmediate", "queueMicrotask"] });
  queryClient.setDefaultOptions({ queries: { retry: false, gcTime: Infinity }, mutations: { gcTime: Infinity } });
  queryClient.clear();
  calls = [];
  own = {};
  phone.pick = null;
  phone.camera = { granted: true, canAskAgain: true };
  phone.shared.length = 0;
  jest.mocked(router.navigate).mockClear();
  globalThis.FormData = SentForm as unknown as typeof FormData;
  globalThis.fetch = (async (url: string, init: RequestInit) => {
    const call = { method: init.method ?? "GET", path: url.replace(/^.*\/api\/v1/, "").replace(/\?.*$/, ""), body: init.body instanceof SentForm ? Object.fromEntries(init.body.parts) : init.body ? JSON.parse(String(init.body)) : undefined, headers: new Headers(init.headers) };
    calls.push(call);
    return serve(call);
  }) as unknown as typeof fetch;
  await session.start(answer(1), "owner@shop.example");
});
afterEach(async () => {
  await act(async () => session.end());
  jest.useRealTimers();
});

test("from a new account to a shop that can go live, every step saved on the server", async () => {
  await open();
  await screen.findByText("Step 1 of 6");
  await screen.findByText("Confirm your details");
  await press("Continue"); // Confirming can wait.

  await screen.findByText("Step 2 of 6");
  await fireEvent.press(await screen.findByRole("radio", { name: "Retail shop" }));
  for (const name of ["One", "Under 2,000", "None"]) await fireEvent.press(screen.getByRole("radio", { name }));
  await press("Continue");
  await screen.findByText("Company and GSTIN");
  expect(sent("PUT", "/onboarding/business")[0]!.body).toEqual({ businessType: "RETAIL", branchCount: "ONE", catalogueSize: "SMALL", currentSoftware: "NONE", language: "EN" });

  await fireEvent.press(await screen.findByRole("radio", { name: "Regular" }));
  await type("GSTIN", "33aajcn0778n1zz");
  await type("Legal name", "Sample Medicals");
  await type("PAN", "AAJCN0778N");
  await type("Address line 1", "1 Sample Road");
  await type("PIN code", "600001");
  await screen.findByText("PIN 600001: Chennai, Tamil Nadu");
  await type("City", "geor");
  await tap("George Town");
  await press("Continue");
  await screen.findByText("Your drug licence");
  // The PIN filled the district, and the GSTIN the state.
  expect(sent("PUT", "/onboarding/company")[0]!.body).toMatchObject({ gstin: "33AAJCN0778N1ZZ", city: "George Town", district: "Chennai", stateCode: "33", phone: "" });

  await screen.findByLabelText("Licence number");
  await type("Licence number", "TN-20-0001");
  await type("Valid to", "31032029");
  await type("Name", "Kavya Test");
  await type("Registration number", "TNPC-1");
  await fireEvent.press(screen.getByRole("radio", { name: "Tamil Nadu" }));
  await press("Continue");
  await screen.findByText("Your branch");
  expect(sent("PUT", "/onboarding/licences")[0]!.body).toEqual({ drugRetail: { number: "TN-20-0001", validTo: "2029-03-31" }, pharmacistName: "Kavya Test", pharmacistRegNo: "TNPC-1", pharmacistCouncilState: "33" });

  await screen.findByText(/Filled from your company address/);
  await press("Continue");
  await screen.findByText("Bill numbers start again every financial year.");
  expect(sent("POST", "/onboarding/branches")[0]!.body).toMatchObject({ name: "Sample Medicals", code: "HO", stateCode: "33" });

  await screen.findByText("Your books will run from 1 April 2026 to 31 March 2027.");
  await press("Continue");
  await screen.findByText(/INV\/26-27\/00001/);
  expect(sent("PUT", "/onboarding/books")[0]!.body).toEqual({ financialYearStart: "2026-04-01", booksStartDate: "2026-04-01" });

  // The server's usual settings, in words, saved as they are.
  expect(screen.getByText("A4")).toBeTruthy();
  await press("Continue");
  await screen.findByText("Step 5 of 6");
  expect(sent("PUT", "/onboarding/configuration")[0]!.body).toEqual({ settings: { "invoice.paper_size": "A4", "pricing.round": "true" } });

  await press("Continue");
  await screen.findByText("Step 6 of 6");
  expect(sent("POST", "/onboarding/data")[0]!.body).toEqual({ path: "START_FRESH" });
});

test("goes on where it stopped, and shows what is done and what comes next", async () => {
  await open("BUSINESS", "COMPANY");
  await screen.findByText("Step 3 of 6");
  expect(screen.getByText("Company and GSTIN")).toBeTruthy();
  expect(screen.getByText("Branch and bill numbers")).toBeTruthy();
  await tap("Company and GSTIN"); // A done step can be looked at again.
  await screen.findByText("What kind of pharmacy you run.");
  await press("Back");
  await screen.findByText("Confirm your details");
  await press("Back");
  expect(router.navigate).toHaveBeenCalledWith("/home");
});

describe("the account", () => {
  test("a code from the SMS confirms the mobile", async () => {
    let verified = false;
    own["GET /auth/verification"] = () => json(200, { mobileVerified: verified, emailVerified: true });
    own["POST /auth/verify-mobile"] = ({ body }) => {
      if ((body as { code: string }).code !== "123456") return json(400, { code: "IDENTITY_OTP_INVALID", detail: "That code isn't right." });
      verified = true;
      return json(204 as number, undefined as never);
    };
    await open();
    await fireEvent.press(await screen.findByRole("button", { name: "Send code" }));
    await screen.findByLabelText("Code");
    expect(screen.getByRole("button", { name: "Resend in 30 s" })).toBeDisabled();
    await type("Code", "12");
    await press("Verify");
    await screen.findByText("Enter the 6-digit code.");
    await type("Code", "654321");
    await press("Verify");
    await screen.findByText("That code isn't right.");
    await type("Code", "123456");
    await press("Verify");
    await waitFor(() => expect(screen.getAllByText("Verified")).toHaveLength(2));
  });

  test("without an SMS provider the person can go on", async () => {
    own["POST /auth/verify-mobile/send"] = () => json(503, { code: "NOTIFICATION_CHANNEL_DISABLED" });
    await open();
    await fireEvent.press(await screen.findByRole("button", { name: "Send code" }));
    expect(await screen.findByText(/SMS verification isn't switched on yet/)).toBeTruthy();
    await press("Send a new link");
    expect(await screen.findByText(/A new link is on its way/)).toBeTruthy();
  });
});

describe("the company", () => {
  test("the GSTIN fills what the GST portal knows", async () => {
    own["GET /gstin-verifications/33AAJCN0778N1ZZ"] = () => json(200, { gstin: "33AAJCN0778N1ZZ", legalName: "Sample Medicals Pvt Ltd", status: "ACTIVE", registrationType: "REGULAR", address: { line1: "1 Sample Road", city: "Chennai", pin: "600001" } });
    await open("BUSINESS");
    await screen.findByLabelText("GSTIN");
    await press("Fetch details from the GSTIN");
    await screen.findByText("Enter the GSTIN to fetch details.");
    await type("GSTIN", "33AAJCN0778N1ZZ");
    await press("Fetch details from the GSTIN");
    await screen.findByText(/Details filled from the GST portal/);
    expect(screen.getByLabelText("Legal name").props.value).toBe("Sample Medicals Pvt Ltd");
    expect(screen.getByLabelText("PAN").props.value).toBe("AAJCN0778N");
    await press("Continue");
    await screen.findByText("Your drug licence");
  });

  test("a cancelled GSTIN can't be used", async () => {
    own["GET /gstin-verifications/33AAJCN0778N1ZZ"] = () => json(200, { ...COMPANY, status: "CANCELLED", address: { line1: "1 Sample Road", city: "Chennai", pin: "600001" } });
    await open("BUSINESS");
    await screen.findByLabelText("GSTIN");
    await type("GSTIN", "33AAJCN0778N1ZZ");
    await press("Fetch details from the GSTIN");
    await screen.findByText("GSTIN cancelled");
    await press("Continue");
    await screen.findByText(/Use an active GSTIN/);
    expect(sent("PUT", "/onboarding/company")).toEqual([]);
  });

  test("the server's answer lands on its field", async () => {
    own["GET /onboarding/company"] = () => json(200, COMPANY);
    own["PUT /onboarding/company"] = () => json(400, { code: "TENANCY_GSTIN_NOT_ALLOWED", detail: "This registration type has no GSTIN." });
    await open("BUSINESS");
    await screen.findByLabelText("GSTIN");
    await press("Continue");
    expect(await screen.findByText("This registration type has no GSTIN.")).toBeTruthy();
    expect(screen.getByText("Step 2 of 6")).toBeTruthy();
  });
});

describe("the licence", () => {
  const fill = async () => {
    await screen.findByLabelText("Licence number");
    await type("Licence number", "TN-20-0001");
    await type("Valid to", "31032029");
    await type("Name", "Kavya Test");
    await type("Registration number", "TNPC-1");
    await fireEvent.press(screen.getByRole("radio", { name: "Tamil Nadu" }));
  };

  test("its photo is taken, and sent after the licence is saved", async () => {
    await open("BUSINESS", "COMPANY");
    await fill();
    await press(/^Add the photo/);
    await act(async () => phone.scan.onCameraReady());
    await press("Take the photo");
    await screen.findByText("Photo added. It is sent when you continue.");
    await press("Continue");
    await screen.findByText("Your branch");
    const writes = calls.filter((c) => c.method === "PUT").map((c) => c.path);
    expect(writes).toEqual(["/onboarding/licences", "/onboarding/licences/DRUG_RETAIL/scan"]);
    expect(sent("PUT", "/onboarding/licences/DRUG_RETAIL/scan")[0]!.body).toMatchObject({ file: { name: "licence.jpg", type: "image/jpeg" } });
    expect(phone.paper.has("file:///cache/Camera/1.jpg")).toBe(false);
  });

  test("a photo that could not be sent keeps the person here, and goes again", async () => {
    own["PUT /onboarding/licences/DRUG_RETAIL/scan"] = () => json(400, { code: "FILES_TOO_LARGE", detail: "This file is too large." });
    phone.camera = { granted: false, canAskAgain: false };
    phone.pick = { uri: "file:///picked/my licence.pdf", text: "%PDF" };
    await open("BUSINESS", "COMPANY");
    await fill();
    await press(/^Add the photo/);
    expect(screen.getByText(/or choose a file below/)).toBeTruthy();
    await press("Choose a photo or PDF");
    await screen.findByText(/Photo added/);
    await press("Continue");
    await screen.findByText("This file is too large.");
    delete own["PUT /onboarding/licences/DRUG_RETAIL/scan"];
    await press("Continue");
    await screen.findByText("Your branch");
    expect(sent("PUT", "/onboarding/licences/DRUG_RETAIL/scan").map((c) => (c.body as { file: { name: string } }).file.name)).toEqual(["my-licence.pdf", "my-licence.pdf"]);
  });

  test.each([["3103", "Pick the date the licence is valid to."], ["31032020", "This licence has expired. Renew it before billing."]])("%s is no date to bill until", async (typed, words) => {
    await open("BUSINESS", "COMPANY");
    await fill();
    await type("Valid to", typed);
    await press("Continue");
    expect(await screen.findByText(words)).toBeTruthy();
    expect(sent("PUT", "/onboarding/licences")).toEqual([]);
  });
});

test("branches can be added and changed", async () => {
  const list = [{ id: "b1", headOffice: true, details: { ...COMPANY, name: "Main", code: "HO" } }];
  own["GET /onboarding/branches"] = () => json(200, { branches: list });
  own["GET /onboarding/company"] = () => json(200, COMPANY);
  own["POST /onboarding/branches"] = () => json(409, { code: "TENANCY_BRANCH_CODE_TAKEN", detail: "This code is used by another branch." });
  await open("BUSINESS", "COMPANY", "LICENCES");
  await fireEvent.press(await screen.findByRole("button", { name: "Add another branch" }));
  await type("Branch name", "Second");
  await type("Code", "ho");
  await type("Address line 1", "2 Sample Road");
  await type("PIN code", "600001");
  await type("City", "Chennai");
  await press("Add branch");
  await screen.findByText("This code is used by another branch.");
  await press("Cancel");
  await tap("Main");
  await screen.findByText("Edit branch");
  await type("Branch name", "Main road");
  own["PUT /onboarding/branches/b1"] = () => json(200, list[0]);
  await press("Save branch");
  await screen.findByRole("button", { name: "Add another branch" });
  expect(sent("PUT", "/onboarding/branches/b1")[0]!.body).toMatchObject({ name: "Main road", code: "HO" });
});

test("the billing settings can be changed here", async () => {
  await open("BUSINESS", "COMPANY", "LICENCES", "BRANCHES", "BOOKS");
  await fireEvent.press(await screen.findByRole("button", { name: "Change these settings" }));
  await fireEvent.press(screen.getByRole("radio", { name: "A5" }));
  await press("Continue");
  await screen.findByText("Step 5 of 6");
  expect(sent("PUT", "/onboarding/configuration")[0]!.body).toEqual({ settings: { "invoice.paper_size": "A5", "pricing.round": "true" } });
});

describe("medicines", () => {
  const READY = ["BUSINESS", "COMPANY", "LICENCES", "BRANCHES", "BOOKS", "CONFIGURATION"];
  const JOB = { id: "j1", type: "ITEMS", typeLabel: "Medicines", originalName: "list.csv", status: "VALIDATED", totalRows: 3, validRows: 2, errorRows: 1, createdRows: 0, warnings: [], newMasters: [{ kind: "MANUFACTURER", name: "New Labs", rows: 1 }], version: 4 };
  const TYPES = [{ type: "ITEMS", label: "Medicines", allowed: true, canCreateMasters: true, maxFileBytes: 5_000_000, maxRows: 5000, permission: "", columns: [{ key: "name", label: "Name", required: true }] }, { type: "LEDGERS", label: "Ledgers", allowed: false, canCreateMasters: false, maxFileBytes: 1, maxRows: 1, permission: "", columns: [] }];

  test("one by one: each is its own, and a retry is the same one", async () => {
    let up = false;
    own["POST /items"] = ({ body }) => (up ? json(201, { item: { name: (body as { name: string }).name } }) : json(503, {}));
    await open(...READY);
    await fireEvent.press(await screen.findByText("Add a medicine"));
    await screen.findByLabelText("Medicine name");
    await press("Add medicine");
    await screen.findByText("Enter the medicine name.");
    await type("Medicine name", "Sample 500");
    await type("HSN code", "30049099");
    await screen.findByText("GST 5.00%, from the HSN code.");
    await press("Add medicine");
    await waitFor(() => expect(sent("POST", "/items")).toHaveLength(1));
    up = true;
    await waitFor(() => expect(screen.getByRole("button", { name: "Add medicine" })).toBeEnabled());
    await press("Add medicine");
    await screen.findByText("Sample 500 is added. Add the next one, or close this.");
    expect(screen.getByLabelText("Medicine name").props.value).toBe("");
    await type("Medicine name", "Sample 650");
    await press("Add medicine");
    await screen.findByText(/^Sample 650 is added/);
    const keys = sent("POST", "/items").map((c) => c.headers.get("Idempotency-Key"));
    expect(keys[0]).toBe(keys[1]);
    expect(keys[2]).not.toBe(keys[0]);
    expect(sent("POST", "/items")[0]!.body).toMatchObject({ name: "Sample 500", hsnCode: "30049099", nature: "GOODS", active: true });
  });

  test("searched in the medicine reference as on the web: a tap fills the rest, another tap replaces it", async () => {
    const asked: string[] = [];
    const PRODUCTS: Record<string, object> = {
      R1: { productId: "R1", name: "Samplol 650 Tablet", composition: "Paracetamol (650mg)", manufacturer: "Sample Labs", dosageForm: "Tablet", packType: "Strip", packQuantity: 15, packaging: "strip of 15 tablets", therapeuticClass: "Pain", mrp: 30.5 },
      R2: { productId: "R2", name: "Samplol 500 Tablet", composition: "Paracetamol (500mg)", dosageForm: "Tablet" },
    };
    own["GET /medicine-reference/search"] = () => (asked.push("search"), json(200, { hits: Object.values(PRODUCTS), notes: { fuzzy: true, searchedAs: "samplol" } }));
    for (const id of ["R1", "R2"]) own[`GET /medicine-reference/products/${id}`] = () => json(200, PRODUCTS[id]);
    own["POST /items"] = () => json(201, { item: { name: "Samplol 500 Tablet" } });
    await open(...READY);
    await fireEvent.press(await screen.findByText("Add a medicine"));
    await screen.findByLabelText("Medicine name");
    await type("Medicine name", "s");
    await act(async () => jest.advanceTimersByTimeAsync(300));
    expect(asked).toEqual([]); // One letter is too little.
    await type("Medicine name", "sam");
    await type("Medicine name", "sampl");
    await act(async () => jest.advanceTimersByTimeAsync(300));
    await screen.findByText("Spelling corrected to samplol.");
    expect(asked).toHaveLength(1); // Asked once the typing pauses.
    await tap("Samplol 650 Tablet");
    await screen.findByText(/Filled from the medicine reference: Samplol 650 Tablet/);
    expect(screen.getByText(/Also filled: category Pain, class Pain, pack unit Strip\. MRP .*30\.50 is only a hint/)).toBeTruthy();
    expect(["Composition", "Manufacturer", "Units in a pack", "Pack"].map((l) => screen.getByLabelText(l).props.value as string)).toEqual(["Paracetamol (650mg)", "Sample Labs", "15", "strip of 15 tablets"]);
    await type("Pack", "my own words");
    await type("Medicine name", "Samplol 5");
    await act(async () => jest.advanceTimersByTimeAsync(300));
    await fireEvent.press(await screen.findByText("Samplol 500 Tablet"));
    await screen.findByText(/Filled from the medicine reference: Samplol 500 Tablet/);
    expect(["Composition", "Manufacturer", "Units in a pack", "Pack"].map((l) => screen.getByLabelText(l).props.value as string)).toEqual(["Paracetamol (500mg)", "", "", "my own words"]);
    await fireEvent(screen.getByLabelText("HSN code"), "focus");
    await type("HSN code", "band");
    await tap("30059040"); // Found by its name.
    await press("Add medicine");
    await screen.findByText(/^Samplol 500 Tablet is added/);
    expect(sent("POST", "/items")[0]!.body).toMatchObject({ name: "Samplol 500 Tablet", referenceId: "R2", hsnCode: "30059040", packLabel: "my own words" });
    expect(sent("POST", "/items")[0]!.body).not.toHaveProperty("categoryName");
  });

  test("without the reference the form works by hand", async () => {
    own["GET /medicine-reference/search"] = () => json(503, { code: "CATALOG_REFERENCE_UNAVAILABLE", detail: "The medicine reference isn't available now. Enter the details by hand." });
    await open(...READY);
    await fireEvent.press(await screen.findByText("Add a medicine"));
    await screen.findByLabelText("Medicine name");
    await type("Medicine name", "Sample 500");
    await act(async () => jest.advanceTimersByTimeAsync(300));
    await screen.findByText("The medicine reference isn't available now. Enter the details by hand.");
    own["POST /items"] = () => json(201, { item: { name: "Sample 500" } });
    await press("Add medicine");
    await screen.findByText(/^Sample 500 is added/);
  });

  test("from a file: checked first, then only the ready rows", async () => {
    let job: object = { ...JOB, status: "VALIDATING" };
    own["GET /imports/types"] = () => json(200, TYPES);
    own["GET /imports/types/ITEMS/template"] = () => new Response("name\n", { status: 200 });
    own["POST /imports"] = () => json(202, job);
    own["GET /imports/j1"] = () => json(200, job);
    own["GET /imports/j1/rows"] = () => json(200, { items: [{ rowNumber: 3, status: "ERROR", values: {}, errors: [{ code: "X", message: "The name is missing." }] }] });
    own["POST /imports/j1/approve"] = () => json(202, (job = { ...JOB, status: "COMPLETED", createdRows: 2 }));
    await open(...READY);
    await fireEvent.press(await screen.findByText("Import a file"));
    await screen.findByText(/Columns it must have: Name\./);
    await press("Get the template");
    await waitFor(() => expect(phone.shared).toHaveLength(1));
    expect(phone.shared[0]).toMatchObject({ options: { mimeType: "text/csv" } });
    phone.pick = { uri: "file:///picked/list.pdf", text: "x" };
    await press("Choose the file");
    await screen.findByText("Choose a CSV or Excel (.xlsx) file.");
    expect(screen.getByRole("button", { name: "Upload and check" })).toBeDisabled();
    phone.pick = { uri: "file:///picked/list.csv", text: "name\nA\nB\n\n" };
    await press("Choose another file");
    await screen.findByText(/^list\.csv,/);
    await press("Upload and check");
    await screen.findByText("Checking every row");
    job = JOB;
    await act(async () => jest.advanceTimersByTimeAsync(2000));
    await screen.findByText("2 ready, 1 with errors");
    await screen.findByText("The name is missing.");
    expect(screen.getByText("Will be created: New Labs")).toBeTruthy();
    await press("Import 2 rows");
    await screen.findByText("2 rows were added.");
    expect(sent("POST", "/imports/j1/approve")[0]!.headers.get("If-Match")).toBe('"4"');
    await press("Done");
    await press("Continue");
    await waitFor(() => expect(sent("POST", "/onboarding/data")[0]?.body).toEqual({ path: "TEMPLATES" }));
  });
});

describe("going live", () => {
  const ALL = CODES;

  test("says what is missing and leads to it", async () => {
    own["GET /onboarding/go-live"] = () => json(200, { ready: false, checks: [{ code: "STEP_COMPANY", passed: true }, { code: "OWNER_EMAIL_VERIFIED", passed: false }] });
    await open(...ALL);
    await screen.findByText("This is still missing before you can bill.");
    expect(screen.getByText("Company & GST complete")).toBeTruthy();
    await tap("Owner's email confirmed");
    await screen.findByText("Confirm your details");
    await fireEvent.press(await screen.findByRole("button", { name: "Continue" }));
    await screen.findByText("Step 6 of 6");
  });

  test("on the chosen day, after the person has confirmed", async () => {
    let live = false;
    own["GET /onboarding/go-live"] = () => json(200, { ready: true, checks: [], earliestDate: "2026-04-01", latestDate: "2027-02-01", live });
    own["GET /onboarding"] = () => json(200, checklist(live));
    own["POST /onboarding/go-live"] = () => {
      live = true;
      return json(200, { ready: true, live });
    };
    await open(...ALL);
    await screen.findByLabelText("First billing day");
    expect(screen.getByLabelText("First billing day").props.value).toBe("02/01/2027");
    await press("Go live");
    await screen.findByText("Confirm that you are ready to go live.");
    await fireEvent.press(screen.getByRole("checkbox"));
    await press("Go live");
    await screen.findByText("Your shop is live");
    expect(sent("POST", "/onboarding/go-live")[0]!.body).toEqual({ goLiveDate: "2027-01-02" });
    await press("Go to Home");
    expect(router.navigate).toHaveBeenCalledWith("/home");
  });
});

test("a step that can't be loaded says so and can be tried again", async () => {
  own["GET /onboarding/business"] = () => json(503, {});
  await open();
  await fireEvent.press(await screen.findByRole("button", { name: "Continue" }));
  await screen.findByRole("button", { name: "Try again" });
  delete own["GET /onboarding/business"];
  await press("Try again");
  expect(await screen.findByText("Type of business")).toBeTruthy();
});
