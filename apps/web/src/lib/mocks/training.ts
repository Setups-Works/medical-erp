/** Three of Marunthagam's lessons for the mocks (ADM-13). The real ones are seeded by V202612302400. */
export type MockLesson = { code: string; title: string; summary: string; minutes: number; permission: string | null; route: string; steps: string[]; questions: { question: string; options: string[]; answer: number; explanation: string }[] };

export const MOCK_LESSONS: MockLesson[] = [
  {
    "code": "GETTING_STARTED",
    "title": "Finding your way around Marunthagam",
    "summary": "Sign-in, branch, search and keys.",
    "minutes": 4,
    "permission": null,
    "route": "/dashboard",
    "steps": [
      "Sign in with your own email or mobile number. What you see depends on the permissions the owner gave you, so your menu can be shorter than a colleague's.",
      "If you work at more than one branch, check the branch before you start. Bills and stock belong to the branch you chose. Switch it from your name at the foot of the menu.",
      "Press Ctrl+K to search for a page, a medicine, a customer or a bill.",
      "Press Ctrl+/ to see the keys that work on the page you are on. Counter billing can be done without a mouse.",
      "You can read the screens in another language: open the menu under your name and choose it. Printed bills stay in English."
    ],
    "questions": [
      {
        "question": "A page your colleague uses isn't in your menu. What is the likely reason?",
        "options": [
          "The page is broken",
          "You don't have the permission for it",
          "You must sign out of all devices"
        ],
        "answer": 2,
        "explanation": "The menu shows only what your permissions allow. The owner can change them."
      },
      {
        "question": "You work at two branches. What do you check before billing?",
        "options": [
          "The branch that is chosen",
          "The colour of the screen",
          "The language"
        ],
        "answer": 1,
        "explanation": "Stock and bill numbers belong to the chosen branch."
      },
      {
        "question": "Which keys open search from any page?",
        "options": [
          "Ctrl+K",
          "Ctrl+P",
          "Alt+F4"
        ],
        "answer": 1,
        "explanation": "Ctrl+K searches pages, medicines, customers and bills."
      }
    ]
  },
  {
    "code": "COUNTER_BILLING",
    "title": "Billing at the counter",
    "summary": "From the first medicine to the printed bill.",
    "minutes": 6,
    "permission": "sales.bill.create",
    "route": "/sales/pos",
    "steps": [
      "Press F2 and scan the barcode, or type part of the medicine or salt name. Marunthagam picks the batch that expires first.",
      "Check the strip in your hand against the bill: name, strength, batch and expiry.",
      "Press F3 to add the customer. Their name on the bill makes returns and repeat purchases easier.",
      "Press F8 for a discount. If it is more than you may give, a manager has to approve it.",
      "Press F9 for payment, choose how the customer pays, and check the change to give.",
      "Press F10 to save and print. If the customer steps away, press F6 to hold the bill and F7 to bring it back.",
      "A medicine is never sold above the MRP on its pack, and an expired batch can't be billed."
    ],
    "questions": [
      {
        "question": "Which batch does Marunthagam choose first?",
        "options": [
          "The newest one",
          "The one that expires first",
          "The cheapest one"
        ],
        "answer": 2,
        "explanation": "First expiry, first out keeps stock from expiring on the shelf."
      },
      {
        "question": "The customer forgot their purse and will be back in ten minutes. What do you do?",
        "options": [
          "Hold the bill with F6",
          "Save it and hope",
          "Delete the medicines one by one"
        ],
        "answer": 1,
        "explanation": "A held bill comes back with F7."
      },
      {
        "question": "The pack shows MRP 50. What is the most you can charge for it?",
        "options": [
          "55, with service",
          "Whatever the customer accepts",
          "50"
        ],
        "answer": 3,
        "explanation": "The MRP includes GST and is the highest price allowed."
      },
      {
        "question": "Your discount is refused as too high. What now?",
        "options": [
          "Ask a manager to approve it",
          "Raise the price first, then give the discount",
          "Bill on a colleague's account"
        ],
        "answer": 1,
        "explanation": "The approval is recorded with the manager's name."
      }
    ]
  },
  {
    "code": "RETURNS",
    "title": "Taking back medicines",
    "summary": "Returns, checks and credit notes.",
    "minutes": 5,
    "permission": "returns.sales.manage",
    "route": "/sales/returns",
    "steps": [
      "Find the bill first. A return is made against it, so the price, GST and batch come from the bill.",
      "Check the strip: same batch as the bill, unopened, not damaged, not expired, and kept as the pack says.",
      "Choose honestly whether it can be sold again. A medicine in doubt is not put back on the shelf.",
      "Marunthagam makes a credit note. The bill itself is never edited or deleted.",
      "Give the money back, or keep it as credit, as your shop's policy says."
    ],
    "questions": [
      {
        "question": "The batch on the strip isn't the batch on the bill. What do you do?",
        "options": [
          "Accept it, the medicine is the same",
          "Don't accept it against that bill",
          "Change the bill"
        ],
        "answer": 2,
        "explanation": "It may not have been sold by your shop."
      },
      {
        "question": "An insulin pen comes back warm. Can it go back on the shelf?",
        "options": [
          "No",
          "Yes, after cooling it",
          "Yes, at a discount"
        ],
        "answer": 1,
        "explanation": "Nobody can tell whether it still works."
      },
      {
        "question": "What happens to the first bill?",
        "options": [
          "It is deleted",
          "It is edited",
          "It stays, and a credit note is added"
        ],
        "answer": 3,
        "explanation": "Saved bills never change."
      }
    ]
  }
];
