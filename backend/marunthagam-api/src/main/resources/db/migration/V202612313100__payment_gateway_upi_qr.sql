-- POS-08: a counter payment is either a Razorpay UPI QR (scanned inside any UPI app, live keys) or a payment link.
alter table payment_gateway_request add column kind varchar(8) not null default 'LINK';
alter table payment_gateway_request add constraint ck_payment_gateway_request_kind check (kind in ('LINK', 'UPI_QR'));
