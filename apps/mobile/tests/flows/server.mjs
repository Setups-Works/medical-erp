/**
 * A made-up server for the flows, on this computer only: made-up people, no real data. The name before the @ picks what the person may do
 * (tests/support/roles.ts): owner@, billingOperator@, salesRep@… Every password works except "wrong-password".
 * A flow for a new screen adds the answers it needs here.
 */
import { createServer } from "node:http";
import { customRoles, standardRoles } from "../support/roles.ts";
import { homeAnswers } from "../support/home.ts";
import { approvalsInbox } from "../support/approvals.ts";
import { languageAnswer, sessionsAnswer } from "../support/more.ts";
import { setUpAnswers } from "./setUpServer.mjs";

const ROLES = { ...standardRoles, ...customRoles };
const WHOLESALE = ["salesRep", "distributorManager", "deliveryPerson"];

export function startServer(port) {
  /** The token is the role's name: nothing has to be remembered between calls. */
  const session = (role) => ({
    accessToken: role,
    refreshToken: role,
    idleMinutes: 0,
    user: { id: role, tenantId: "flows", fullName: "Kavya Test", email: `${role}@shop.example`, roles: [] },
  });
  const setUp = setUpAnswers();
  const home = Object.fromEntries(Object.entries(homeAnswers()).map(([path, body]) => [`GET /api/v1${path}`, ({ query }) => [200, typeof body === "function" ? body(query) : body]]));
  let language = null;
  let sessions = sessionsAnswer();
  let inbox = approvalsInbox();
  const answers = {
    ...home,
    ...setUp.answers,
    "POST /api/v1/auth/app/login": ({ body }) => {
      const role = body.identifier.split("@")[0];
      const known = Object.keys(ROLES).find((r) => r.toLowerCase() === role.toLowerCase());
      if (known === "newOwner") setUp.startAgain();
      language = null;
      sessions = sessionsAnswer();
      inbox = approvalsInbox();
      return known && body.password !== "wrong-password" ? [200, session(known)] : [401, { code: "AUTH_INVALID_CREDENTIALS", detail: "Email, mobile or password is wrong." }];
    },
    "GET /api/v1/auth/signup/options": () => [200, { open: true, states: [{ code: "33", name: "Tamil Nadu", kind: "STATE" }, { code: "32", name: "Kerala", kind: "STATE" }], startOptions: ["TRIAL", "DEMO"], termsVersion: "1", minPasswordLength: 10 }],
    "POST /api/v1/auth/signup": () => [201, {}],
    "POST /api/v1/auth/password/forgot": () => [202],
    "GET /api/v1/onboarding": ({ role }) => [200, role === "newOwner" ? setUp.checklist() : { live: true }],
    "POST /api/v1/auth/app/refresh": ({ body }) => (ROLES[body.refreshToken] ? [200, session(body.refreshToken)] : [401, {}]),
    "POST /api/v1/auth/app/logout": () => [204],
    "GET /api/v1/auth/me": ({ role }) => [200, { permissions: ROLES[role] ?? [], roles: [role.replace(/[A-Z]/g, "_$&").toUpperCase()] }],
    "GET /api/v1/me/edition": ({ role }) => [200, { code: WHOLESALE.includes(role) ? "WHOLESALE" : "RETAIL", businessName: "Sample Medicals" }],
    "GET /api/v1/me/language": () => [200, languageAnswer(language)],
    "PUT /api/v1/me/language": ({ body }) => [200, languageAnswer((language = body.language ?? null))],
    "GET /api/v1/auth/sessions": () => [200, { items: sessions }],
    "POST /api/v1/auth/logout-all": () => [204],
  };
  const server = createServer(async (request, response) => {
    let text = "";
    for await (const part of request) text += part;
    const path = request.url.split("?")[0];
    const ended = request.method === "DELETE" && /\/auth\/sessions\/(\w+)$/.exec(path)?.[1];
    if (ended) {
      sessions = sessions.filter((s) => s.id !== ended);
      return void response.writeHead(204).end();
    }
    const answer = answers[`${request.method} ${path}`];
    const role = (request.headers.authorization ?? "").replace("Bearer ", "");
    const query = new URL(request.url, "http://localhost").searchParams;
    const sent = text ? JSON.parse(text) : {};
    const [status, body] = inbox.answer(request.method, path.replace("/api/v1", ""), query, sent, request.headers["if-match"]) ?? (answer ? answer({ role, query, body: sent }) : [200, { items: [] }]);
    response.writeHead(status, { "content-type": "application/json" });
    response.end(body && JSON.stringify(body));
  });
  return new Promise((done, fail) => server.once("error", fail).listen(port, "127.0.0.1", () => done(server)));
}
