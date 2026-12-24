-- Substitute medicines (CAT-09): two medicines can replace each other when they carry the same salts at the same
-- strengths in the same dosage form. composition is free text ("Paracetamol 500mg + Caffeine 30mg"), so the comparison
-- key is its normalised form: lower case, brackets read as spaces, spaces collapsed, no space between a number and
-- its unit, parts split on "+"
-- and sorted (the order the salts are typed in does not matter). A generated column keeps the key right on every write
-- and lets the lookup use an index. The matching rule is the builder's, Prakalya to confirm (RULES_TO_CONFIRM.md).
create function item_composition_key(c text) returns text
    language sql immutable parallel safe as
$$
select string_agg(part, '+' order by part)
from (select regexp_replace(btrim(regexp_replace(regexp_replace(lower(p), '[()]', ' ', 'g'), '\s+', ' ', 'g')),
                           '(\d) ([a-zµ%])', '\1\2', 'g') as part
      from unnest(string_to_array(c, '+')) as p) s
where part <> ''
$$;

alter table item
    add column composition_key text generated always as (item_composition_key(composition)) stored;

create index ix_item_substitutes on item (tenant_id, composition_key, lower(dosage_form))
    where composition_key is not null and dosage_form is not null;
