# Endpoint changes: move to the DTO, mapper and JPA request flow

Every endpoint moved to the flow below, and what a caller will notice. Update it in the same PR as the code.

```
JSON -> Request DTO -> Controller -> Service -> Mapper -> Entity -> Repository -> PostgreSQL
JSON <- Response DTO <- Controller <- Service <- Mapper <- Entity or projection
```

**Status:** compiled only. The automated tests run once every module has moved, so nothing here is verified yet.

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

Side effect on another endpoint: `POST /api/v1/items` and `PUT /api/v1/items/{id}` add the brand a medicine names. If two
people add the same new brand at the same moment, the second save is now refused with 409 `CATALOG_BRAND_NAME_TAKEN` and
works when repeated. Before, it carried on with the brand the other person had just added.

### Not moved yet

Barcodes, bulk updates, bundles, categories, cold chain, compositions, drug schedules, items (including search,
discontinuation and images), manufacturers, medicine reference, racks, salts, storage conditions, units and unit
conversions.
