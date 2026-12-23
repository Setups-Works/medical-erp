# Module `hospital` — AGENTS.md

**Features:** INT-07, INT-08 (received e-prescriptions), INT-09, INT-14 (hospital / IP pharmacy), INT-13 (payers, co-pay, claims). Screens `/admin/integrations/hospital` and `/admin/integrations/prescriptions`.

## Rules
1. This module never changes stock or posts money. Ward issues are counter bills, put on an admission through `sales::api AdmissionBills`; ward returns are sales returns, netted from that bill.
2. A discharge freezes the statement; later returns do not change it.
3. Patient details are sealed (`SensitiveFieldCipher`, vault `HOSPITAL`); never log them.
4. Received prescriptions are a work list only: billing applies its own prescription and schedule checks.
5. External programs use API keys (`developer` module scopes); replays by IP number, indent number or source + reference add nothing.
