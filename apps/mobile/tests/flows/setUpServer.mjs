/** The made-up server's answers for a new business that is being set up (`newOwner@`). Everything starts again at each sign-in. */
const CODES = ["BUSINESS", "COMPANY", "LICENCES", "BRANCHES", "BOOKS", "CONFIGURATION", "DATA"];
const DAY = 24 * 60 * 60_000;
const day = (ms) => new Date(ms).toISOString().slice(0, 10);
const o = (code, label) => ({ code, label });
const OPTIONS = {
  lists: {
    business_type: [o("RETAIL", "Retail shop"), o("WHOLESALE", "Wholesale")],
    branch_count: [o("ONE", "One branch"), o("MANY", "More branches")],
    catalogue_size: [o("SMALL", "Under 2,000"), o("LARGE", "2,000 or more")],
    current_software: [o("NONE", "No software"), o("OTHER", "Another program")],
    language: [o("EN", "English"), o("TA", "Tamil")],
    registration_type: [o("REGULAR", "Regular"), o("UNREGISTERED", "Not registered")],
    paper_size: [o("A4", "A4"), o("A5", "A5")],
    setting_group: [o("PRINTING", "Printing")],
  },
  settings: [{ key: "invoice.paper_size", type: "LIST", listCode: "paper_size", defaultValue: "A4", label: "Bill paper", groupCode: "PRINTING" }],
  states: [{ code: "33", name: "Tamil Nadu" }, { code: "32", name: "Kerala" }],
  financialYearStartMonth: 4,
};
const ADDRESS = { addressLine1: "1 Sample Road", pin: "600001", city: "Chennai", stateCode: "33" };

const PRODUCT = { productId: "R1", name: "Samplol 650 Tablet", composition: "Paracetamol (650mg)", manufacturer: "Sample Labs", dosageForm: "Tablet", packType: "Strip", packQuantity: 15, packaging: "strip of 15 tablets", therapeuticClass: "Pain", mrp: 30.5 };

export function setUpAnswers() {
  let done, live, medicines;
  const startAgain = () => {
    done = new Set();
    live = false;
    medicines = 0;
  };
  startAgain();
  const checklist = () => ({ live, goLiveDate: live ? day(Date.now()) : undefined, steps: CODES.map((code) => ({ code, available: true, required: true, status: done.has(code) ? "DONE" : "TODO" })) });
  const saves = (code) => ({ body }) => {
    done.add(code);
    return [200, body];
  };
  return {
    startAgain,
    checklist,
    answers: {
      "GET /api/v1/auth/verification": () => [200, { mobileVerified: true, emailVerified: true }],
      "GET /api/v1/onboarding/options": () => [200, OPTIONS],
      "GET /api/v1/onboarding/business": () => [200, {}],
      "PUT /api/v1/onboarding/business": saves("BUSINESS"),
      "GET /api/v1/onboarding/company": () => [204],
      "PUT /api/v1/onboarding/company": saves("COMPANY"),
      "GET /api/v1/gstin-verifications/33AAJCN0778N1ZZ": () => [200, { gstin: "33AAJCN0778N1ZZ", legalName: "Sample Medicals", status: "ACTIVE", registrationType: "REGULAR", address: { line1: ADDRESS.addressLine1, city: ADDRESS.city, pin: ADDRESS.pin } }],
      "GET /api/v1/reference/pincodes/600001": () => [200, { pincode: "600001", district: "Chennai", stateCode: "33", localities: ["George Town"] }],
      "GET /api/v1/onboarding/licences": () => [200, { licences: {}, required: ["DRUG_RETAIL"], scanned: [] }],
      "PUT /api/v1/onboarding/licences": saves("LICENCES"),
      "GET /api/v1/onboarding/branches": () => [200, { branches: [], suggestion: { name: "Sample Medicals", code: "HO", ...ADDRESS } }],
      "POST /api/v1/onboarding/branches": saves("BRANCHES"),
      "GET /api/v1/onboarding/books": () => [204],
      "PUT /api/v1/onboarding/books": saves("BOOKS"),
      "GET /api/v1/onboarding/configuration": () => [200, {}],
      "PUT /api/v1/onboarding/configuration": saves("CONFIGURATION"),
      "GET /api/v1/number-series": () => [200, { items: [{ preview: "INV/HO/00001" }] }],
      "GET /api/v1/items": () => [200, { totalItems: medicines, items: [] }],
      "GET /api/v1/items/add-options": () => [200, { manufacturers: [{ name: "Sample Labs" }], dosageForms: ["Tablet"], schedules: [] }],
      "GET /api/v1/items/hsn-codes": () => [200, { items: [{ code: "30049099", description: "Other medicines", rate: "5.00" }] }],
      "GET /api/v1/medicine-reference/search": () => [200, { hits: [PRODUCT, { ...PRODUCT, productId: "R2", name: "Samplol 500 Tablet", composition: "Paracetamol (500mg)" }] }],
      "GET /api/v1/medicine-reference/products/R1": () => [200, PRODUCT],
      "GET /api/v1/items/hsn-tax": () => [200, { mapped: true, rate: "5.00" }],
      "POST /api/v1/items": ({ body }) => [201, { item: { name: body.name, count: ++medicines } }],
      "GET /api/v1/imports/types": () => [200, [{ type: "ITEMS", label: "Medicines", allowed: true, canCreateMasters: true, maxFileBytes: 5_000_000, maxRows: 5000, columns: [{ key: "name", label: "Name", required: true }] }]],
      "POST /api/v1/onboarding/data": () => [200, (done.add("DATA"), checklist())],
      "GET /api/v1/onboarding/go-live": () => [200, { ready: CODES.every((c) => done.has(c)), live, checks: CODES.map((c) => ({ code: `STEP_${c}`, passed: done.has(c) })), earliestDate: day(Date.now() - 30 * DAY), latestDate: day(Date.now() + 30 * DAY) }],
      "POST /api/v1/onboarding/go-live": () => [200, { ready: true, live: (live = true) }],
    },
  };
}
