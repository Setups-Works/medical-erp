import type { Warehouse, WarehouseBranchSetting, WarehouseRequest, WarehouseSettingRequest } from "@marunthagam/api-client";
import { NO_WAREHOUSE, type WarehouseForm, type WarehouseSettingForm } from "@marunthagam/validation";

export const emptyWarehouseForm: WarehouseForm = { branchId: "", code: "", name: "", coldRoom: false, active: true };

export const warehouseToForm = (w: Warehouse): WarehouseForm => ({ branchId: w.branchId ?? "", code: w.code ?? "", name: w.name ?? "", coldRoom: Boolean(w.coldRoom), active: Boolean(w.active) });

export const formToWarehouseRequest = (v: WarehouseForm): WarehouseRequest => ({ branchId: v.branchId, code: v.code.trim(), name: v.name.trim(), coldRoom: v.coldRoom, active: v.active });

export const settingToForm = (s: WarehouseBranchSetting): WarehouseSettingForm => ({ defaultInWarehouseId: s.defaultInWarehouseId ?? NO_WAREHOUSE, defaultOutWarehouseId: s.defaultOutWarehouseId ?? NO_WAREHOUSE });

const orNone = (v: string) => (v === NO_WAREHOUSE ? undefined : v);
export const formToSettingRequest = (v: WarehouseSettingForm): WarehouseSettingRequest => ({ defaultInWarehouseId: orNone(v.defaultInWarehouseId), defaultOutWarehouseId: orNone(v.defaultOutWarehouseId) });
