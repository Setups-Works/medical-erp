-- The product is called Marunthagam. Texts that people read were seeded with its earlier name, MENO; only that word changes.
-- Codes stay as they are: order_source 'MENO', license keys (MENO-…) and WhatsApp template names are stored or known outside.
update permission set description = regexp_replace(description, '\mMENO\M', 'Marunthagam', 'g') where description ~ '\mMENO\M';
update platform_permission set label = regexp_replace(label, '\mMENO\M', 'Marunthagam', 'g') where label ~ '\mMENO\M';
update lookup_option set label = regexp_replace(label, '\mMENO\M', 'Marunthagam', 'g') where label ~ '\mMENO\M';
update alert_rule_type set description = regexp_replace(description, '\mMENO\M', 'Marunthagam', 'g') where description ~ '\mMENO\M';
update onboarding_nudge_template
   set subject = regexp_replace(subject, '\mMENO\M', 'Marunthagam', 'g'), body = regexp_replace(body, '\mMENO\M', 'Marunthagam', 'g')
 where subject ~ '\mMENO\M' or body ~ '\mMENO\M';
update ai_notice set body = regexp_replace(body, '\mMENO\M', 'Marunthagam', 'g') where body ~ '\mMENO\M';
update api_scope set description = regexp_replace(description, '\mMENO\M', 'Marunthagam', 'g') where description ~ '\mMENO\M';
update api_scope_endpoint set summary = regexp_replace(summary, '\mMENO\M', 'Marunthagam', 'g') where summary ~ '\mMENO\M';
-- The lessons say the same, so nobody has to take one again: their version stays.
update training_lesson
   set title = regexp_replace(title, '\mMENO\M', 'Marunthagam', 'g'), summary = regexp_replace(summary, '\mMENO\M', 'Marunthagam', 'g'),
       steps = array(select regexp_replace(s, '\mMENO\M', 'Marunthagam', 'g') from unnest(steps) with ordinality as t (s, n) order by n)
 where concat_ws(' ', title, summary, array_to_string(steps, ' ')) ~ '\mMENO\M';
update training_question
   set question = regexp_replace(question, '\mMENO\M', 'Marunthagam', 'g'), explanation = regexp_replace(explanation, '\mMENO\M', 'Marunthagam', 'g'),
       options = array(select regexp_replace(s, '\mMENO\M', 'Marunthagam', 'g') from unnest(options) with ordinality as t (s, n) order by n)
 where concat_ws(' ', question, explanation, array_to_string(options, ' ')) ~ '\mMENO\M';
