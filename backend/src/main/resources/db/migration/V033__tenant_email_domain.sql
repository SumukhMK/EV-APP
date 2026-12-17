-- The login page resolves a fleet from the email domain before the password
-- is typed, so tenants carry the domain their staff sign in with. Nullable:
-- only fleets that want the shortcut set it. The unique partial index keeps
-- two fleets from claiming the same domain; the lookup query matches on
-- lower(domain), so the index is on lower(domain) too.
ALTER TABLE tenants ADD COLUMN domain VARCHAR(160);

CREATE UNIQUE INDEX idx_tenants_domain ON tenants (lower(domain)) WHERE domain IS NOT NULL;