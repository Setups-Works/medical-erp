-- GST-07: whether the tax on this document is input tax credit (true) or cost (a composition or unregistered company).
-- Set when the document is posted. Earlier documents stay as they were booked.
alter table purchase_invoice add column input_credit boolean not null default true;
alter table gst_rcm_supply add column input_credit boolean not null default true;
