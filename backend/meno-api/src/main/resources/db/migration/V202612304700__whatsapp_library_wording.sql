-- notification: friendlier ready-made wording, signed with the business's name. {{shop}} is replaced by that name when
-- the library is read or copied, so it is never one of the numbered values a message fills. Templates a business has
-- already copied are theirs and are not touched.
update whatsapp_library_template set body =
'Hello {{1}},

Thank you for shopping with {{shop}}. Your bill {{2}} for Rs {{3}} is ready.

We wish you good health.'
 where code = 'BILL';
update whatsapp_library_template set body =
'Hello {{1}},

Thank you for shopping with {{shop}}. Your bill {{2}} for Rs {{3}} is ready.

Please tell us how we did: {{4}}

Thank you.'
 where code = 'BILL_FEEDBACK';
update whatsapp_library_template set body =
'Hello {{1}},

Good news: {{2}} that you asked for is now available at {{3}}. Please visit us soon.

Thank you.'
 where code = 'STOCK_AVAILABLE';
update whatsapp_library_template set body =
'Hello,

A friendly reminder from {{shop}}: Rs {{2}} is to be paid on bill {{1}}, due on {{3}}.

Please ignore this if you have already paid. Thank you.'
 where code = 'PAYMENT_REMINDER';
update whatsapp_library_template set body =
'Hello {{1}},

Your account statement from {{shop}} for {{2}} shows a closing balance of {{3}}.

Please contact us if anything looks different. Thank you.'
 where code = 'ACCOUNT_STATEMENT';
update whatsapp_library_template set body =
'Hello {{1}},

It may be time for your refill. Visit {{shop}} or reply to this message and we will help you.

Take care.'
 where code = 'REFILL';
update whatsapp_library_template set body =
'Hello {{1}},

A gentle reminder to take {{2}} at {{3}}.

Stay well,
{{shop}}'
 where code = 'DOSE';
update whatsapp_library_template set body =
'Happy birthday, {{1}}!

Wishing you a healthy and happy year ahead.

Warm wishes from {{shop}}.'
 where code = 'BIRTHDAY';
update whatsapp_library_template set body =
'Happy anniversary, {{1}}!

Wishing you many more happy and healthy years together.

Warm wishes from {{shop}}.'
 where code = 'ANNIVERSARY';
update whatsapp_library_template set body =
'Hello {{1}},

Warm festival wishes to you and your family.

From all of us at {{shop}}.'
 where code = 'FESTIVAL';
update whatsapp_library_template set body =
'Hello {{1}},

We have new offers at {{shop}}. Visit us to know more.

Reply STOP to stop these messages.'
 where code = 'CAMPAIGN';
