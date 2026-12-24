-- notification: clearer ready-made wording. A bill now goes with its PDF, and a statement with its PDF.
-- A linked phone's copy that still has the old ready-made words is emptied so it follows the library again; wording a
-- business wrote itself, and every Cloud API template (registered with Meta as it is), is left alone.
update whatsapp_template t set body = null, updated_at = now()
  from whatsapp_library_template l
 where l.name = t.name
   and exists (select 1 from whatsapp_channel c where c.tenant_id = t.tenant_id and c.provider = 'LINKED_DEVICE')
   and (t.body like replace(l.body, '{{shop}}', '%') and l.body <> '{{message}}'
        or t.body in (
            'Hello {{1}}, your bill {{2}} for Rs {{3}} is ready. Thank you for shopping with us.',
            'Hello {{1}}, your bill {{2}} for Rs {{3}} is ready. Please tell us how we did: {{4}} Thank you.',
            'Hello {{1}}, {{2}} that you asked for is now available at {{3}}. Please visit us.',
            'Reminder: bill {{1}} has Rs {{2}} to be paid, due on {{3}}. Please ignore this if you have already paid.',
            'Hello {{1}}, your account statement for {{2}} shows a closing balance of {{3}}. Thank you.',
            'Hello {{1}}, it may be time for your refill. Please visit us or reply to this message.',
            'Hello {{1}}, a reminder to take {{2}} at {{3}}. Stay well.',
            'Happy birthday {{1}}! Wishing you good health from all of us.',
            'Happy anniversary {{1}}! Warm wishes from all of us.',
            'Hello {{1}}, warm festival wishes to you and your family from all of us.',
            'Hello {{1}}, we have new offers at our shop. Visit us to know more. Reply STOP to stop these messages.'));

update whatsapp_library_template set body =
'Hello {{1}},

Thank you for shopping with {{shop}}.

Bill no: {{2}}
Amount: Rs {{3}}

Please find your bill attached. We wish you good health.'
 where code = 'BILL';
update whatsapp_library_template set body =
'Hello {{1}},

Thank you for shopping with {{shop}}.

Bill no: {{2}}
Amount: Rs {{3}}

Please find your bill attached.
Tell us how we did: {{4}}'
 where code = 'BILL_FEEDBACK';
update whatsapp_library_template set body =
'Hello {{1}},

Please find attached your account statement from {{shop}}.

Period: {{2}}
Closing balance: {{3}}

Please contact us if anything looks different. Thank you.'
 where code = 'ACCOUNT_STATEMENT';
