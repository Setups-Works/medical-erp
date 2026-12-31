# Endpoint changes: move to the DTO, mapper and JPA request flow

Every endpoint moved to the flow below, and what a caller will notice. Update it in the same PR as the code.

```
JSON -> Request DTO -> Controller -> Service -> Mapper -> Entity -> Repository -> PostgreSQL
JSON <- Response DTO <- Controller <- Service <- Mapper <- Entity or projection
```

**Status:** all 82 catalog endpoints (30-12-2026), all 55 party endpoints and all 40 taxation endpoints (31-12-2026) have moved. In compliance, 9 of
64 have moved (doctors and pharmacists, 31-12-2026).

## Changes that apply to every moved endpoint

| What | Before | Now | Who notices |
|---|---|---|---|
| Where the permission is checked | In the service | On the controller (`@RequiresPermission`), before the body is read | A person without the permission who also sends an invalid body, or no `If-Match`, gets **403** `COMMON_PERMISSION_DENIED`; before it was 400 or 428 |

The permission itself does not change unless the table says so.

## catalog

### Brands (`/api/v1/brands`): moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/brands/options` | `catalog.item.manage` | same | none | same | none |
| `GET /api/v1/brands` | `catalog.item.manage` | same | same | same | none |
| `POST /api/v1/brands` | `catalog.item.manage` | same | same | same | none |
| `PUT /api/v1/brands/{id}` | `catalog.item.manage` | same | same | same | none |

The Java classes were renamed (`CreateBrandRequest`, `BrandResponse`, ...), but their OpenAPI schema names are kept, so
`packages/api-client` should not change.

### Manufacturers, storage conditions and units: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/manufacturers` | `catalog.item.manage` | same | same | same | none |
| `POST /api/v1/manufacturers` | `catalog.item.manage` | same | same | same | none |
| `PUT /api/v1/manufacturers/{id}` | `catalog.item.manage` | same | same | same | none |
| `GET /api/v1/storage-conditions` | `catalog.item.manage` | same | same | same | none |
| `POST /api/v1/storage-conditions` | `catalog.item.manage` | same | same | same | none |
| `PUT /api/v1/storage-conditions/{id}` | `catalog.item.manage` | same | same | same | none |
| `GET /api/v1/units` | `catalog.item.view` | same | same | same | none |
| `POST /api/v1/units` | `catalog.item.manage` | same | same | same | none |
| `PUT /api/v1/units/{id}` | `catalog.item.manage` | same | same | same | none |

### Categories, racks, unit conversions, salts and compositions: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/item-categories` | `catalog.item.manage` | same | same | same | none |
| `POST /api/v1/item-categories` | `catalog.item.manage` | same | same | same | none |
| `PUT /api/v1/item-categories/{id}` | `catalog.item.manage` | same | same | same | none |
| `GET /api/v1/racks` | `catalog.rack.view` | same | same | same | none |
| `POST /api/v1/racks` | `catalog.rack.manage` | same | same | same | none |
| `PUT /api/v1/racks/{id}` | `catalog.rack.manage` | same | same | same | none |
| `GET /api/v1/racks/{id}/items` | `catalog.rack.view` | same | same | same | none |
| `POST /api/v1/racks/{id}/items` | `catalog.rack.manage` | same | same | same | none |
| `DELETE /api/v1/racks/{id}/items/{itemId}` | `catalog.rack.manage` | same | none | none (204) | none |
| `GET /api/v1/racks/of-item/{itemId}` | `catalog.rack.view` | same | none | same | none |
| `GET /api/v1/unit-conversions` | `catalog.item.view` | same | none | same | none |
| `POST /api/v1/unit-conversions` | `catalog.item.manage` | same | same | same | none |
| `PUT /api/v1/unit-conversions/{id}` | `catalog.item.manage` | same | same | same | none |
| `DELETE /api/v1/unit-conversions/{id}` | `catalog.item.manage` | same | none | none (204) | none |
| `GET /api/v1/salts/options` | `catalog.item.view` | same | none | same | none |
| `GET /api/v1/salts` | `catalog.item.view` | same | same | same | none |
| `POST /api/v1/salts` | `catalog.item.manage` | same | same | same | none |
| `PUT /api/v1/salts/{id}` | `catalog.item.manage` | same | same | same | none |
| `GET /api/v1/compositions` | `catalog.item.view` | same | same | same | none |
| `POST /api/v1/compositions` | `catalog.item.manage` | same | same | same | none |
| `PUT /api/v1/compositions/{id}` | `catalog.item.manage` | same | same | same | none |

### Drug schedules, barcodes and bundles: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/drug-schedules` | `catalog.schedule.manage` | same | none | same | none |
| `PUT /api/v1/drug-schedules/{code}` | `catalog.schedule.manage` | same | same | same | none |
| `GET /api/v1/barcodes` | `catalog.item.view` | same | same | same | none |
| `GET /api/v1/barcodes/kinds` | **`catalog.item.view` (new)**; before, any signed-in person | same | none | same | none: the page's list already needs it |
| `GET /api/v1/barcodes/label-options` | `catalog.barcode.print` | same | none | same | none |
| `GET /api/v1/barcodes/lookup` | `catalog.item.view` | same | same | same | none |
| `GET /api/v1/items/{id}/barcodes` | `catalog.item.view` | same | none | same | none |
| `POST /api/v1/items/{id}/barcodes` | `catalog.item.manage` | same | same | same | none |
| `POST /api/v1/items/{id}/barcodes/generate` | `catalog.item.manage` | same | none | same | none |
| `DELETE /api/v1/items/{id}/barcodes/{barcodeId}` | `catalog.item.manage` | same | none | none (204) | none |
| `GET /api/v1/item-bundles/options` | `catalog.bundle.view` | same | none | same | none |
| `GET /api/v1/item-bundles` | `catalog.bundle.view` | same | same | same | none |
| `GET /api/v1/item-bundles/{id}` | `catalog.bundle.view` | same | none | same | none |
| `GET /api/v1/item-bundles/by-item/{itemId}` | `catalog.bundle.view` | same | none | same | none |
| `POST /api/v1/item-bundles` | `catalog.bundle.manage` | same | same | same | none |
| `PUT /api/v1/item-bundles/{id}` | `catalog.bundle.manage` | same | same | same | none |

### Medicines, bulk updates, cold chain and medicine reference: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/items/options` | `catalog.item.view` | same | same | same | none |
| `GET /api/v1/items` | `catalog.item.view` | same | same | same | none |
| `GET /api/v1/items/add-options` | `catalog.item.manage` | same | same | same | none |
| `POST /api/v1/items` | `catalog.item.manage` | same | same | same | none |
| `GET /api/v1/items/hsn-codes` | `catalog.item.manage` | same | same | same | none |
| `GET /api/v1/items/hsn-tax` | `catalog.item.manage` | same | same | same | none |
| `GET /api/v1/items/form-options` | `catalog.item.manage` | same | same | same | none |
| `GET /api/v1/items/{id}` | `catalog.item.view` | same | same | same | none |
| `PUT /api/v1/items/{id}` | `catalog.item.manage` | same | same | same | none |
| `GET /api/v1/items/{id}/profile` | `catalog.item.view` | same | same | same | none |
| `GET /api/v1/items/{id}/history` | `catalog.item.view` | same | same | same | none |
| `GET /api/v1/items/{id}/substitutes` | `catalog.item.view` | same | same | same | none |
| `GET /api/v1/items/{id}/drug-reference` | `catalog.item.view` | same | same | same | none |
| `POST /api/v1/items/merge` | `catalog.item.merge` | same | same | same | none |
| `GET /api/v1/items/export` | `catalog.item.export` | same | same | same | none |
| `GET /api/v1/items/discontinued` | `catalog.item.view` | same | same | same | none |
| `PUT /api/v1/items/{id}/discontinuation` | `catalog.item.discontinue` | same | same | same | none |
| `POST /api/v1/items/{id}/resume` | `catalog.item.discontinue` | same | same | same | none |
| `GET /api/v1/items/search` | `catalog.item.view` | same | same | same | none |
| `GET /api/v1/items/{itemId}/images` | `catalog.item.view` | same | same | same | none |
| `POST /api/v1/items/{itemId}/images` | `catalog.item.manage` | same | same | same | none |
| `GET /api/v1/items/{itemId}/images/{imageId}/content` | `catalog.item.view` | same | same | same | none |
| `DELETE /api/v1/items/{itemId}/images/{imageId}` | `catalog.item.manage` | same | same | same | none |
| `GET /api/v1/cold-chain-items` | `catalog.item.view` | same | same | same | none |
| `GET /api/v1/medicine-reference/search` | `catalog.item.manage` | same | same | same | none |
| `GET /api/v1/medicine-reference/products/{productId}` | `catalog.item.manage` | same | same | same | none |
| `POST /api/v1/bulk-updates/preview` | `catalog.bulk.update` | same | same | same | none |
| `POST /api/v1/bulk-updates` | `catalog.bulk.update` | same | same | same | none |
| `GET /api/v1/bulk-updates` | `catalog.bulk.update` | same | same | same | none |
| `GET /api/v1/bulk-updates/{id}` | `catalog.bulk.update` | same | same | same | none |
| `POST /api/v1/bulk-updates/{id}/approve` | `catalog.bulk.approve` | same | same | same | none |
| `POST /api/v1/bulk-updates/{id}/reject` | `catalog.bulk.approve` | same | same | same | none |

### Adding masters from a medicine

`POST /api/v1/items` and `PUT /api/v1/items/{id}` add the brand, pack unit, category, therapeutic class, salts and
composition a medicine names. If two people add the same new one at the same moment, the second save is now refused with 409
(`CATALOG_BRAND_NAME_TAKEN`, `CATALOG_UNIT_NAME_TAKEN`, `CATALOG_UNIT_CODE_TAKEN`, `CATALOG_CATEGORY_NAME_TAKEN`,
`CATALOG_SALT_NAME_TAKEN` or `CATALOG_COMPOSITION_EXISTS`) and works when repeated. Before, it carried on with the one the
other person had just added.

### Not moved yet

Nothing: all 82 catalog endpoints have moved.

## party

Where the table has several permissions, any one of them gets past the controller. On `/api/v1/parties/{id}` paths the
service then checks the one that fits the party (a supplier needs the supplier permission).

### Suppliers, customers, options and GSTIN look-up: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/suppliers` | `party.supplier.view` | same | same | same | none |
| `GET /api/v1/suppliers/{id}` | `party.supplier.view` | same | none | same | none |
| `POST /api/v1/suppliers` | `party.supplier.create` | same | same | same | none |
| `GET /api/v1/customers` | `party.customer.view` | same | same | same | none |
| `GET /api/v1/customers/{id}` | `party.customer.view` | same | none | same | none |
| `GET /api/v1/customers/{id}/sale-check` | `party.customer.view` or `sales.invoice.view` | same | none | same | none |
| `POST /api/v1/customers` | `party.customer.create` | same | same | same | none |
| `PUT /api/v1/customers/{id}/contact` | `party.customer.create` | same | same | same | none |
| `GET /api/v1/party-options` | `party.supplier.create` or `party.customer.create` or `party.supplier.view` or `party.customer.view` | same | none | same | none |
| `GET /api/v1/gstin-verifications/{gstin}` | `party.supplier.create` or `party.customer.create` or `tenancy.onboarding.manage` | same | none | same | none |

### Customer groups, terms, interest and transport: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/customer-groups` | `party.group.view` | same | none | same | none |
| `GET /api/v1/customer-groups/options` | `party.group.view` | same | none | same | none |
| `POST /api/v1/customer-groups` | `party.group.manage` | same | same | same | none |
| `PUT /api/v1/customer-groups/{id}` | `party.group.manage` | same | same | same | none |
| `GET /api/v1/parties/{id}/terms` | `party.supplier.view` or `party.customer.view` | same | none | same | none |
| `PUT /api/v1/parties/{id}/opening-balance` | `party.opening.manage` | same | same | same | none |
| `PUT /api/v1/parties/{id}/group` | `party.group.manage` | same | same | same | none |
| `PUT /api/v1/parties/{id}/discounts` | `party.discount.manage` | same | same | same | none |
| `GET /api/v1/parties/{id}/interest` | `party.supplier.view` or `party.customer.view` | same | none | same | none |
| `PUT /api/v1/parties/{id}/interest` | `party.interest.manage` | same | same | same | none |
| `GET /api/v1/parties/{id}/transport-defaults` | `party.supplier.view` or `party.customer.view` | same | none | same | none |
| `PUT /api/v1/parties/{id}/transport-defaults` | `party.transport.manage` | same | same | same | none |

### Tax details, reminders, WhatsApp consent and licence scans: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/parties/{id}/tax` | `party.supplier.view` or `party.customer.view` | same | none | same | none |
| `PUT /api/v1/parties/{id}/tax` | `party.tax.manage` | same | same | same | none |
| `PUT /api/v1/parties/{id}/udyam-certificate` | `party.tax.manage` | same | same (file) | same | none |
| `GET /api/v1/parties/{id}/udyam-certificate` | `party.supplier.view` or `party.customer.view` | same | none | same (file) | none |
| `DELETE /api/v1/parties/{id}/udyam-certificate` | `party.tax.manage` | same | none | same | none |
| `GET /api/v1/parties/{id}/reminders` | `party.supplier.view` or `party.customer.view` | same | none | same | none |
| `PUT /api/v1/parties/{id}/reminders` | `party.reminder.manage` | same | same | same | none |
| `DELETE /api/v1/parties/{id}/reminders` | `party.reminder.manage` | same | none | same | none |
| `PUT /api/v1/parties/{id}/whatsapp-consent` | `party.reminder.manage` or `party.customer.create` | same | same | same | none |
| `PUT /api/v1/parties/{partyId}/licences/{licenceId}/scan` | `party.supplier.create` or `party.customer.create` | same | same (file) | same | none |
| `GET /api/v1/parties/{partyId}/licences/{licenceId}/scan` | `party.supplier.view` or `party.customer.view` | same | none | same (file) | none |

### Role links and merge: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/parties/{id}/role-link` | `party.supplier.view` or `party.customer.view` | same | none | same | none |
| `POST /api/v1/party-role-links` | `party.rolelink.manage` | same | same | same | none |
| `DELETE /api/v1/party-role-links/{id}` | `party.rolelink.manage` | same | none | same | none |
| `GET /api/v1/parties/merge/candidates` | `party.record.merge` | same | same | same | none |
| `GET /api/v1/parties/merge/preview` | `party.record.merge` | same | same | same | none |
| `POST /api/v1/parties/merge` | `party.record.merge` | same | same | same | none |

### Credit terms and overrides: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `PUT /api/v1/credit/customers/{id}/terms` | `party.credit.manage` | same | same | same | none |
| `GET /api/v1/credit/customers/{id}/standing` | `party.outstanding.view` or `sales.order.manage` or `sales.invoice.create` | same | none | same | none |
| `GET /api/v1/credit/customers/{id}/history` | `party.outstanding.view` | same | none | same | none |
| `POST /api/v1/credit/customers/{id}/overrides` | `credit.override.grant` | same | same | same | none |
| `POST /api/v1/credit/customers/{id}/override-requests` | `approval.credit.request` | same | same | same | none |
| `GET /api/v1/credit/customers/{id}/overrides` | `party.outstanding.view` | same | none | same | none |
| `POST /api/v1/credit/customers/{id}/overrides/{overrideId}/revoke` | `credit.override.grant` | same | none | same | none |

### Registration links: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/party-registrations/options` | `party.registration.view` | same | none | same | none |
| `GET /api/v1/party-registrations` | `party.registration.view` | same | same | same | none |
| `GET /api/v1/party-registrations/{id}` | `party.registration.view` | same | none | same | none |
| `POST /api/v1/party-registrations` | `party.registration.manage` | same | same | same | none |
| `POST /api/v1/party-registrations/{id}/revoke` | `party.registration.manage` | same | none | same | none |
| `POST /api/v1/party-registrations/{id}/approve` | `party.registration.manage` | same | none | same | none |
| `POST /api/v1/party-registrations/{id}/reject` | `party.registration.manage` | same | same | same | none |
| `GET /api/v1/public/party-registration/{token}` | none (link token) | same | none | same | none |
| `POST /api/v1/public/party-registration/{token}` | none (link token) | same | same | same | none |

What a caller can notice in this module:

- A person with neither the supplier nor the customer view permission now gets 403 for an unknown party id; before, 404.
- `GET /api/v1/parties/{id}/role-link` with no link is still 404, now with the usual problem body
  (`PARTY_ROLE_LINK_NOT_FOUND`); before, the body was empty.
- `POST /api/v1/party-registrations/{id}/approve` also needs `party.customer.create`, as before.
- Clearing a party's reminders no longer sets their version back to 0.

The OpenAPI schema names and operation ids are kept, so `packages/api-client` should not change.

## compliance

### Doctors and pharmacists: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/doctors` | `compliance.doctor.view` | same | same | same | none |
| `GET /api/v1/doctors/options` | `compliance.doctor.view` | same | none | same | none |
| `POST /api/v1/doctors` | `compliance.doctor.manage` | same | same | same | none |
| `PUT /api/v1/doctors/{id}` | `compliance.doctor.manage` | same | same | same | none |
| `GET /api/v1/pharmacists` | `compliance.pharmacist.view` | same | same | same | none |
| `GET /api/v1/pharmacists/options` | `compliance.pharmacist.view` | same | none | same | none |
| `GET /api/v1/pharmacists/{id}` | `compliance.pharmacist.view` | same | none | same | none |
| `POST /api/v1/pharmacists` | `compliance.pharmacist.manage` | same | same | same | none |
| `PUT /api/v1/pharmacists/{id}` | `compliance.pharmacist.manage` | same | same | same | none |

If two people link the same login to two pharmacists at the same moment, the second save now gets
`COMPLIANCE_PHARMACIST_LOGIN_TAKEN` (409); before, it was reported as `COMPLIANCE_PHARMACIST_REGISTRATION_TAKEN` (409).

### Not moved yet

Prescriptions and their billing gate, banned drugs, ceiling prices, controlled stock, customer health, patient history,
licence register, regulatory audit, restricted alerts, retention, schedule registers, Schedule X and stock destruction.

## taxation

### Tax rates, HSN rates, registrations and GST rate changes: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/tax-rates` | `taxation.settings.manage` | same | same | same | none |
| `GET /api/v1/tax-rates/presets` | `taxation.settings.manage` | same | none | same | none |
| `POST /api/v1/tax-rates` | `taxation.settings.manage` | same | same | same | none |
| `PUT /api/v1/tax-rates/{id}` | `taxation.settings.manage` | same | same | same | none |
| `GET /api/v1/hsn-rates` | `taxation.settings.manage` | same | same | same | none |
| `GET /api/v1/hsn-rates/lookup` | `taxation.settings.manage` or `catalog.item.manage` | same | same | same | none |
| `POST /api/v1/hsn-rates` | `taxation.settings.manage` | same | same | same | none |
| `PUT /api/v1/hsn-rates/{id}` | `taxation.settings.manage` | same | same | same | none |
| `GET /api/v1/gst/registrations` | `taxation.settings.manage` | same | none | same | none |
| `GET /api/v1/gst/rate-changes` | `taxation.settings.manage` | same | same | same | none |
| `GET /api/v1/gst/rate-changes/{id}` | `taxation.settings.manage` | same | none | same | none |
| `POST /api/v1/gst/rate-changes/preview` | `taxation.settings.manage` | same | same | same | none |
| `POST /api/v1/gst/rate-changes` | `taxation.settings.manage` | same | same | same | none |

### HSN summary, invoice validation and transfer tax invoices: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/gst/hsn-summary` | `taxation.report.view` | same | same | same | none |
| `GET /api/v1/gst/hsn-summary/options` | `taxation.report.view` | same | none | same | none |
| `GET /api/v1/gst/validation/invoices` | `taxation.settings.manage` | same | same | same | none |
| `GET /api/v1/gst/validation/invoices/{id}` | `taxation.settings.manage` | same | none | same | none |
| `GET /api/v1/gst/validation/masters` | `taxation.settings.manage` | same | none | same | none |
| `GET /api/v1/stock-transfers/{id}/tax-invoice` | `inventory.transfer.view` | same | none | same | none |
| `POST /api/v1/stock-transfers/{id}/tax-invoice` | `inventory.transfer.manage` | same | none | same | none |
| `POST /api/v1/stock-transfers/{id}/tax-invoice/cancel` | `inventory.transfer.manage` | same | same | same | none |

### GST returns, credit, reconciliation, reverse charge and annual figures: moved

| Method and path | Permission | Path | Request JSON | Response JSON | Web change needed |
|---|---|---|---|---|---|
| `GET /api/v1/gst/returns/summary` | `taxation.report.view` | same | same | same | none |
| `POST /api/v1/gst/returns/filings` | `taxation.return.manage` | same | same | same | none |
| `GET /api/v1/gst/returns/gstr1` | `taxation.report.view` | same | same | same | none |
| `GET /api/v1/gst/returns/gstr1/export` | `taxation.report.view` | same | same | same | none |
| `GET /api/v1/gst/returns/gstr3b` | `taxation.report.view` | same | same | same | none |
| `GET /api/v1/gst/returns/gstr3b/export` | `taxation.report.view` | same | same | same | none |
| `GET /api/v1/gst/returns/itc` | `taxation.report.view` | same | same | same | none |
| `PUT /api/v1/gst/returns/itc` | `taxation.return.manage` | same | same | same | none |
| `GET /api/v1/gst/returns/reconciliation` | `taxation.report.view` | same | same | same | none |
| `POST /api/v1/gst/returns/reconciliation` | `taxation.return.manage` | same | same | same | none |
| `GET /api/v1/gst/rcm` | `taxation.report.view` | same | same | same | none |
| `POST /api/v1/gst/rcm` | `taxation.return.manage` | same | same | same | none |
| `POST /api/v1/gst/rcm/{id}/cancel` | `taxation.return.manage` | same | same | same | none |
| `GET /api/v1/gst/ims` | `taxation.report.view` | same | same | same | none |
| `PUT /api/v1/gst/ims` | `taxation.return.manage` | same | same | same | none |
| `GET /api/v1/gst/gstr9` | `taxation.report.view` | same | same | same | none |
| `GET /api/v1/gst/gstr9/export` | `taxation.report.view` | same | same | same | none |
| `GET /api/v1/gst/composition` | `taxation.report.view` | same | same | same | none |
| `GET /api/v1/gst/composition/export` | `taxation.report.view` | same | same | same | none |

What a caller can notice in this module:

- Recording a filing needs only `taxation.return.manage`; before, a person without `taxation.report.view` was refused too.

The tax arithmetic, the GSTR files, the OpenAPI schema names and the operation ids are unchanged, so `packages/api-client`
should not change.
