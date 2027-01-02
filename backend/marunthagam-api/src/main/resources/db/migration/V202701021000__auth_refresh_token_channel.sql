-- auth: who holds a refresh token (MF-03). WEB = the HttpOnly cookie of a browser or the desktop app, APP = the phone's
-- secure store. A token works only the way it was given out. Every token that exists today is a browser's.
alter table refresh_token
    add column channel varchar(10) not null default 'WEB',
    add constraint ck_refresh_token_channel check (channel in ('WEB', 'APP'));
