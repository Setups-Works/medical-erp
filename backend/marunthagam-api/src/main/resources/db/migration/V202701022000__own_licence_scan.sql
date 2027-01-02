-- AUT-07 / MOB-12: a photo or PDF of each of the firm's own licences. Row Level Security on licence and stored_file already applies.
alter table licence add column scan_file_id uuid references stored_file (id);
