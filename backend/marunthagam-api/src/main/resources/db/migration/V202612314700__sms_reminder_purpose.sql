-- The payment reminder now uses the pharmacy's registered template, so say which variables it fills (NTF-04).
update lookup_option set label = 'Payment reminder (bill number, amount, due date)' where list_code = 'sms_purpose' and code = 'PAYMENT_REMINDER';
