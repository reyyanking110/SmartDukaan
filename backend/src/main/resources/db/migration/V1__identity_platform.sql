CREATE TABLE businesses (
 id uuid PRIMARY KEY, name varchar(160) NOT NULL, owner_name varchar(120) NOT NULL,
 contact varchar(40) NOT NULL, category varchar(80) NOT NULL,
 status varchar(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','SUSPENDED')),
 currency char(3) NOT NULL DEFAULT 'PKR', created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE branches (
 id uuid PRIMARY KEY, business_id uuid NOT NULL REFERENCES businesses(id),
 name varchar(120) NOT NULL, created_at timestamptz NOT NULL DEFAULT now(), UNIQUE(business_id,id)
);
CREATE TABLE users (
 id uuid PRIMARY KEY, business_id uuid REFERENCES businesses(id), email varchar(254) NOT NULL UNIQUE,
 name varchar(120) NOT NULL, password_hash text NOT NULL,
 role varchar(24) NOT NULL CHECK(role IN ('SUPER_ADMIN','OWNER','MANAGER','CASHIER','INVENTORY','ACCOUNTANT')),
 must_change_password boolean NOT NULL DEFAULT true, active boolean NOT NULL DEFAULT true,
 created_at timestamptz NOT NULL DEFAULT now(),
 CHECK ((role='SUPER_ADMIN' AND business_id IS NULL) OR (role<>'SUPER_ADMIN' AND business_id IS NOT NULL))
);
CREATE TABLE subscription_plans (
 id uuid PRIMARY KEY, name varchar(80) NOT NULL UNIQUE, monthly_price numeric(14,2) NOT NULL CHECK(monthly_price>=0),
 max_branches integer NOT NULL CHECK(max_branches>0), max_devices integer NOT NULL CHECK(max_devices>0)
);
INSERT INTO subscription_plans VALUES
 ('10000000-0000-0000-0000-000000000001','Essential',1499,1,2),
 ('10000000-0000-0000-0000-000000000002','Business',3499,3,8),
 ('10000000-0000-0000-0000-000000000003','Scale',6999,10,25);
CREATE TABLE subscriptions (
 id uuid PRIMARY KEY, business_id uuid NOT NULL UNIQUE REFERENCES businesses(id),
 plan_id uuid NOT NULL REFERENCES subscription_plans(id), expires_at timestamptz NOT NULL,
 updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE sessions (
 token_hash char(64) PRIMARY KEY, user_id uuid NOT NULL REFERENCES users(id),
 csrf_token varchar(64) NOT NULL, expires_at timestamptz NOT NULL, created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX sessions_user_idx ON sessions(user_id);
CREATE INDEX sessions_expiry_idx ON sessions(expires_at);
CREATE TABLE audit_logs (
 id uuid PRIMARY KEY, actor_id uuid REFERENCES users(id), business_id uuid REFERENCES businesses(id),
 action varchar(80) NOT NULL, details jsonb NOT NULL DEFAULT '{}', created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX audit_business_time_idx ON audit_logs(business_id,created_at DESC);
CREATE INDEX businesses_created_idx ON businesses(created_at DESC);
CREATE INDEX subscriptions_expiry_idx ON subscriptions(expires_at);
CREATE TABLE login_attempts (
 identity_hash char(64) PRIMARY KEY, attempts integer NOT NULL, window_start timestamptz NOT NULL
);
