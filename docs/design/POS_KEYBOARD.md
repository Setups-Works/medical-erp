# POS keyboard map (draft — Meyyarivu finalises in P0, Prakalya validates with pharmacists)

| Key | Action | Notes |
|---|---|---|
| `F1` | Medicine information | Drug reference of the current line or search result; US label data, says so (CAT-21) |
| `F2` | Focus item search | Default focus after every action |
| `F3` | Select / add customer | Phone number search first; an unknown 10-digit mobile offers "Add as new customer" (POS-31) |
| `Alt+N` | New customer dialog | Saves to the customer master and selects it on the bill; `Ctrl+S` / `Enter` saves, `Esc` closes (POS-31) |
| `F4` | Doctor & prescription | Mandatory dialog for H1/X items |
| `F6` | Hold bill | |
| `F7` | Recall held bill | |
| `Alt+R` | Repeat the customer's last bill | Needs a chosen customer and an empty bill (POS-17) |
| `Alt+S` | Same-salt alternatives of the current line | Stock, expiry, margin by permission (POS-16, POS-24) |
| `Alt+G` | Lower-price equivalents for the bill | Nothing changes until a line is ticked (POS-23) |
| `Alt+V` | Services | Injection, BP check, delivery (POS-26) |
| `Ctrl+1` … `Ctrl+9` | Switch to another open bill, order or invoice | `9` is the last tab; each tab keeps what was typed |
| `Ctrl+Alt+N` / `Ctrl+Alt+W` | New bill tab / close this tab | Closing asks first when something was typed |
| `F8` | Bill discount | Limited by role |
| `F9` | Payment panel | Split payments |
| `F10` | Save & print | Idempotent: double press never creates two bills |
| `F12` | Sales return | Opens the return page; the bill must be held or empty first |
| `Enter` | Confirm / open batch picker | |
| `Esc` | Close dialog / cancel current line edit | |
| `Ctrl+Del` | Remove line | Confirm if bill is from recall |
| `↑ ↓` | Move between lines | |
| `+` / `-` | Qty up / down on current line | |
| `Ctrl+L` | Loose quantity entry | |
| `?` | Shortcut help sheet | Not while typing in a field |

Barcode scanners act as keyboards ending with `Enter`; the search input detects a scan (fast keystrokes) and adds the item directly.
