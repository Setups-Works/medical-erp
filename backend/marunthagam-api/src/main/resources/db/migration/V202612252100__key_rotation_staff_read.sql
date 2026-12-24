-- SEC-03: MENO staff see when keys were last rotated. The rows hold ids and counts, never key material.
create policy key_rotation_platform_read on key_rotation for select using (app_platform());
