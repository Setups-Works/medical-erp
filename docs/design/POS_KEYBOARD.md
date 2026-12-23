# POS keyboard map (draft — Meyyarivu finalises in P0, Prakalya validates with pharmacists)

| Key | Action | Notes |
|---|---|---|
| `F2` | Focus item search | Default focus after every action |
| `F3` | Select / add customer | Phone number search first; an unknown 10-digit mobile offers "Add as new customer" (POS-31) |
| `Alt+N` | New customer dialog | Saves to the customer master and selects it on the bill; `Ctrl+S` / `Enter` saves, `Esc` closes (POS-31) |
| `F4` | Doctor & prescription | Mandatory dialog for H1/X items |
| `F6` | Hold bill | |
| `F7` | Recall held bill | |
| `Alt+R` | Repeat the customer's last bill | Needs a chosen customer and an empty bill (POS-17) |
| `F8` | Bill discount | Limited by role |
| `F9` | Payment panel | Split payments |
| `F10` | Save & print | Idempotent: double press never creates two bills |
| `F12` | Sales return mode | |
| `Enter` | Confirm / open batch picker | |
| `Esc` | Close dialog / cancel current line edit | |
| `Ctrl+Del` | Remove line | Confirm if bill is from recall |
| `↑ ↓` | Move between lines | |
| `+` / `-` | Qty up / down on current line | |
| `Ctrl+L` | Loose quantity entry | |
| `?` | Shortcut help sheet | |

Barcode scanners act as keyboards ending with `Enter`; the search input detects a scan (fast keystrokes) and adds the item directly.
