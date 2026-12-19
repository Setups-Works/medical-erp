-- compliance: the retail patient profile grows (PTY-30): date of birth, chronic conditions, regular doctor and ABHA
-- number join the encrypted payload (no column needed: they are inside the ciphertext), and the patient's consent is
-- recorded in the clear, because who agreed to what, when, is not itself health data.
-- ⚠ Researched, awaiting sign-off (RESEARCHED_ANSWERS R-63): DPDP Act 2023 s.5 notice before the request for consent and
-- s.6 consent that is free, specific, informed, unconditional and given by a clear affirmative action, withdrawable as
-- easily as it was given. The wording below is the builder's, a lawyer to confirm. Withdrawing erases the profile.

-- A consent notice is longer than a menu label.
alter table lookup_option alter column label type varchar(600);

insert into lookup_option (list_code, code, label, sort_order) values
    ('patient_consent', 'V1',
     'I agree that this pharmacy may record my health details (age, gender, allergies, long-term conditions, regular doctor and ABHA number) to dispense medicines safely. Only people at the pharmacy with permission can see them, every look is recorded, and I can ask for them to be erased at any time.', 1);

alter table customer_health
    add column consent_at      timestamptz,
    add column consent_by      uuid,
    add column consent_version varchar(20),
    -- The three belong together; a row from before consent existed has none.
    add constraint ck_customer_health_consent check ((consent_at is null) = (consent_version is null)
        and (consent_at is null) = (consent_by is null));
