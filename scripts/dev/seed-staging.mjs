#!/usr/bin/env node
// Synthetic seed data for local and staging (card #373). Goes only through the public /api/v1 endpoints, so every
// validation, audit entry and tenant rule applies exactly as for a real user. Nothing here is real: names are
// invented, mobiles are 9000000xxx, emails end in .example, no GSTIN is used.
//
//   node scripts/dev/seed-staging.mjs --api http://localhost:8080 [--terms-version <v>] [--dry-run]
//
// Data lives in seed-staging.data.json (also posted by SeedDataIntegrationTest, so it stays valid). Creates one new tenant (sign-up) with 24 items, 6 suppliers and 6 customers. Batches are not seeded: there is no
// receiving endpoint yet (purchase module); add them here when it ships.

import { readFileSync } from 'node:fs';

const args = process.argv.slice(2);
const flag = (name) => args.includes(`--${name}`);
const opt = (name, fallback) => {
  const i = args.indexOf(`--${name}`);
  return i >= 0 && args[i + 1] ? args[i + 1] : fallback;
};

const data = JSON.parse(readFileSync(new URL('./seed-staging.data.json', import.meta.url), 'utf8'));
export const ITEMS = data.items;
export const SUPPLIERS = data.suppliers;
export const CUSTOMERS = data.customers;

async function call(api, path, { method = 'GET', body, token } = {}) {
  const res = await fetch(api + path, {
    method,
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: body ? JSON.stringify(body) : undefined,
  });
  const text = await res.text();
  if (!res.ok) throw new Error(`${method} ${path} -> ${res.status} ${text.slice(0, 300)}`);
  return text ? JSON.parse(text) : {};
}

async function main() {
  const api = opt('api', 'http://localhost:8080').replace(/\/$/, '');
  if (/prod/i.test(api) || /^https:\/\/(app|www)\./i.test(api)) {
    throw new Error('Refusing to seed an API that looks like production. Use local or staging only.');
  }
  if (flag('dry-run')) {
    console.log(`dry run: ${ITEMS.length} items, ${SUPPLIERS.length} suppliers, ${CUSTOMERS.length} customers -> ${api}`);
    return;
  }
  const stamp = Date.now();
  const signup = await call(api, '/api/v1/auth/signup', {
    method: 'POST',
    body: {
      ownerName: 'Seed Owner', mobile: `9${String(stamp).slice(-9)}`, email: `seed-${stamp}@seed.example`,
      password: `Seed-${stamp}-pass`, businessName: `Seed Medicals ${stamp}`, stateCode: '33', startWith: 'TRIAL',
      acceptedTermsVersion: opt('terms-version', 'v1'),
    },
  });
  const token = signup.accessToken;
  for (const item of ITEMS) await call(api, '/api/v1/items', { method: 'POST', body: item, token });
  for (const s of SUPPLIERS) await call(api, '/api/v1/suppliers', { method: 'POST', body: s, token });
  for (const c of CUSTOMERS) await call(api, '/api/v1/customers', { method: 'POST', body: c, token });
  console.log(`seeded tenant ${signup.user.tenantId}: ${ITEMS.length} items, ${SUPPLIERS.length} suppliers, ${CUSTOMERS.length} customers`);
  console.log(`sign in as seed-${stamp}@seed.example (password in the sign-up body above is derived from the stamp: Seed-${stamp}-pass)`);
}

if (import.meta.url === `file://${process.argv[1]}`) {
  main().catch((e) => { console.error(e.message); process.exit(1); });
}
