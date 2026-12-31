# ADR-0034: Offline numbers, credit, returns and held bills

- Status: Accepted
- Date: 2026-12-31
- Deciders: AI agent, asked for by Nitheesh (for review). Extends ADR-0029, which kept no customer data on the computer.

## Context
A counter without a connection could sell only to walk-ins, had no number to print, and could not take goods back or hold a
bill. The owner asked for all four.

## Decision
- **Numbers.** Each registered computer gets its own series per document type and financial year (`number_series.device_id`).
  The server makes it with the next free prefix (`meno.numbering.device`: D for bills, R for credit notes) where the branch
  has a series of that type. The desktop app hands out numbers; the server records them and never gives them out again.
  Several series in a year are allowed by CGST Rule 46(b): each number is unique for the year and at most 16 characters.
- **Customers on the computer.** Name, phone, credit left and discount cap only, encrypted like the rest, only for a person
  who may see customers, and erased when the computer is retired. Customers with a health record are left out without saying
  why, because their medicines must be checked against it.
- **An offline credit bill past the limit is posted** and reported, not refused: the goods and the debt are real.
- **Returns** travel as signed documents through the bill endpoint and are posted by the ordinary return services. The money
  goes back in cash, so only bills paid in money qualify. The counter refuses a value above the approval rule.
- **Held bills** are not signed: they move no stock or money. They wait on the computer and go through the ordinary
  held-bill endpoint.
- Every part is optional in the contract: an older server, web page or desktop app keeps working without it.

## Consequences
+ The slip carries the number the bill keeps.
- A retired computer's series ends where it stopped; a computer registered again starts a new one.
- A document set aside by a manager leaves a gap in that computer's numbers, with its reason in the offline bills list.
- Customer names and phones are now on counter PCs: retire a lost computer at once (Devices).
- Two computers can each give a customer the credit that is left; the second is reported when it arrives.
