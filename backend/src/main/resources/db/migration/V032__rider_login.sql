ALTER TABLE users DROP CONSTRAINT chk_user_role;
ALTER TABLE users ADD CONSTRAINT chk_user_role
  CHECK (role IN ('SUPER_ADMIN', 'FLEET_ADMIN', 'FLEET_STAFF', 'SERVICE_MANAGER', 'RIDER'));
ALTER TABLE users ADD CONSTRAINT uq_users_tenant_id UNIQUE (tenant_id, id);

ALTER TABLE riders ADD COLUMN login_user_id UUID UNIQUE;
ALTER TABLE riders ADD CONSTRAINT fk_rider_login
  FOREIGN KEY (tenant_id, login_user_id) REFERENCES users (tenant_id, id);
