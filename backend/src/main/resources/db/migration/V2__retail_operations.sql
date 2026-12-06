ALTER TABLE users ADD CONSTRAINT users_business_id_unique UNIQUE(business_id,id);
ALTER TABLE users ADD COLUMN branch_id uuid;
ALTER TABLE users ADD CONSTRAINT user_branch_tenant FOREIGN KEY(business_id,branch_id) REFERENCES branches(business_id,id);
CREATE TABLE categories(id uuid PRIMARY KEY,business_id uuid NOT NULL REFERENCES businesses(id),name varchar(120) NOT NULL,UNIQUE(business_id,id),UNIQUE(business_id,name));
CREATE TABLE brands(id uuid PRIMARY KEY,business_id uuid NOT NULL REFERENCES businesses(id),name varchar(120) NOT NULL,UNIQUE(business_id,id),UNIQUE(business_id,name));
CREATE TABLE products(
 id uuid PRIMARY KEY,business_id uuid NOT NULL REFERENCES businesses(id),category_id uuid,brand_id uuid,
 name varchar(180) NOT NULL,sku varchar(80) NOT NULL,barcode varchar(120),unit varchar(20) NOT NULL DEFAULT 'piece',
 selling_price numeric(16,2) NOT NULL CHECK(selling_price>=0),purchase_price numeric(16,4) NOT NULL CHECK(purchase_price>=0),
 tax_rate numeric(6,3) NOT NULL DEFAULT 0 CHECK(tax_rate>=0 AND tax_rate<=100),minimum_stock numeric(16,3) NOT NULL DEFAULT 0 CHECK(minimum_stock>=0),
 attributes jsonb NOT NULL DEFAULT '{}',parent_id uuid,archived boolean NOT NULL DEFAULT false,version bigint NOT NULL DEFAULT 1,
 created_at timestamptz NOT NULL DEFAULT now(),updated_at timestamptz NOT NULL DEFAULT now(),UNIQUE(business_id,id),UNIQUE(business_id,sku),UNIQUE(business_id,barcode),
 FOREIGN KEY(business_id,category_id) REFERENCES categories(business_id,id),FOREIGN KEY(business_id,brand_id) REFERENCES brands(business_id,id),FOREIGN KEY(business_id,parent_id) REFERENCES products(business_id,id)
);
CREATE INDEX products_search_idx ON products(business_id,archived,name);
CREATE TABLE inventory(
 business_id uuid NOT NULL,branch_id uuid NOT NULL,product_id uuid NOT NULL,quantity numeric(16,3) NOT NULL DEFAULT 0 CHECK(quantity>=0),average_cost numeric(16,4) NOT NULL DEFAULT 0 CHECK(average_cost>=0),version bigint NOT NULL DEFAULT 0,
 PRIMARY KEY(business_id,branch_id,product_id),FOREIGN KEY(business_id,branch_id) REFERENCES branches(business_id,id),FOREIGN KEY(business_id,product_id) REFERENCES products(business_id,id)
);
CREATE TABLE stock_movements(
 id uuid PRIMARY KEY,business_id uuid NOT NULL,branch_id uuid NOT NULL,product_id uuid NOT NULL,quantity numeric(16,3) NOT NULL CHECK(quantity<>0),unit_cost numeric(16,4) NOT NULL CHECK(unit_cost>=0),kind varchar(30) NOT NULL,reference_id uuid NOT NULL,reason varchar(240) NOT NULL,actor_id uuid NOT NULL REFERENCES users(id),created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(business_id,branch_id,product_id) REFERENCES inventory(business_id,branch_id,product_id)
);
CREATE INDEX movements_tenant_idx ON stock_movements(business_id,branch_id,created_at DESC);
CREATE TABLE customers(id uuid PRIMARY KEY,business_id uuid NOT NULL REFERENCES businesses(id),name varchar(140) NOT NULL,phone varchar(40) NOT NULL DEFAULT '',credit_limit numeric(16,2) NOT NULL DEFAULT 0 CHECK(credit_limit>=0),created_at timestamptz NOT NULL DEFAULT now(),UNIQUE(business_id,id));
CREATE TABLE suppliers(id uuid PRIMARY KEY,business_id uuid NOT NULL REFERENCES businesses(id),name varchar(140) NOT NULL,phone varchar(40) NOT NULL DEFAULT '',created_at timestamptz NOT NULL DEFAULT now(),UNIQUE(business_id,id));
CREATE SEQUENCE invoice_sequence;
CREATE TABLE sales(
 id uuid PRIMARY KEY,business_id uuid NOT NULL,branch_id uuid NOT NULL,customer_id uuid,invoice_number varchar(60) NOT NULL UNIQUE,
 subtotal numeric(16,2) NOT NULL,discount numeric(16,2) NOT NULL,tax numeric(16,2) NOT NULL,total numeric(16,2) NOT NULL CHECK(total>=0),cogs numeric(16,2) NOT NULL CHECK(cogs>=0),paid numeric(16,2) NOT NULL CHECK(paid>=0 AND paid<=total),
 actor_id uuid NOT NULL REFERENCES users(id),device_id uuid,occurred_at timestamptz NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),UNIQUE(business_id,id),
 FOREIGN KEY(business_id,branch_id) REFERENCES branches(business_id,id),FOREIGN KEY(business_id,customer_id) REFERENCES customers(business_id,id)
);
CREATE INDEX sales_tenant_time_idx ON sales(business_id,branch_id,created_at DESC);
CREATE TABLE sale_items(
 id uuid PRIMARY KEY,business_id uuid NOT NULL,sale_id uuid NOT NULL,product_id uuid NOT NULL,name varchar(180) NOT NULL,unit varchar(20) NOT NULL,quantity numeric(16,3) NOT NULL CHECK(quantity>0),unit_price numeric(16,2) NOT NULL,unit_cost numeric(16,4) NOT NULL,subtotal numeric(16,2) NOT NULL,discount numeric(16,2) NOT NULL,tax numeric(16,2) NOT NULL,total numeric(16,2) NOT NULL,cogs numeric(16,2) NOT NULL,
 UNIQUE(business_id,id),UNIQUE(sale_id,product_id),FOREIGN KEY(business_id,sale_id) REFERENCES sales(business_id,id),FOREIGN KEY(business_id,product_id) REFERENCES products(business_id,id)
);
CREATE TABLE payments(id uuid PRIMARY KEY,business_id uuid NOT NULL,sale_id uuid NOT NULL,method varchar(20) NOT NULL CHECK(method IN('CASH','CARD','BANK','OTHER')),amount numeric(16,2) NOT NULL CHECK(amount>0),created_at timestamptz NOT NULL DEFAULT now(),FOREIGN KEY(business_id,sale_id) REFERENCES sales(business_id,id));
CREATE TABLE returns(id uuid PRIMARY KEY,business_id uuid NOT NULL,sale_id uuid NOT NULL,branch_id uuid NOT NULL,reason varchar(240) NOT NULL,total numeric(16,2) NOT NULL CHECK(total>=0),cogs numeric(16,2) NOT NULL,refund numeric(16,2) NOT NULL CHECK(refund>=0 AND refund<=total),method varchar(20) NOT NULL CHECK(method IN('CASH','CARD','BANK','OTHER')),actor_id uuid NOT NULL REFERENCES users(id),created_at timestamptz NOT NULL DEFAULT now(),UNIQUE(business_id,id),FOREIGN KEY(business_id,sale_id) REFERENCES sales(business_id,id),FOREIGN KEY(business_id,branch_id) REFERENCES branches(business_id,id));
CREATE TABLE return_items(id uuid PRIMARY KEY,business_id uuid NOT NULL,return_id uuid NOT NULL,sale_item_id uuid NOT NULL,quantity numeric(16,3) NOT NULL CHECK(quantity>0),total numeric(16,2) NOT NULL,cogs numeric(16,2) NOT NULL,restock boolean NOT NULL,FOREIGN KEY(business_id,return_id) REFERENCES returns(business_id,id),FOREIGN KEY(business_id,sale_item_id) REFERENCES sale_items(business_id,id),UNIQUE(return_id,sale_item_id));
CREATE TABLE customer_ledger(id uuid PRIMARY KEY,business_id uuid NOT NULL,customer_id uuid NOT NULL,branch_id uuid NOT NULL,reference_id uuid NOT NULL,kind varchar(30) NOT NULL,amount numeric(16,2) NOT NULL,method varchar(20),note varchar(240) NOT NULL DEFAULT '',created_at timestamptz NOT NULL DEFAULT now(),FOREIGN KEY(business_id,customer_id) REFERENCES customers(business_id,id),FOREIGN KEY(business_id,branch_id) REFERENCES branches(business_id,id));
CREATE INDEX customer_ledger_idx ON customer_ledger(business_id,customer_id,created_at);
CREATE TABLE purchases(id uuid PRIMARY KEY,business_id uuid NOT NULL,branch_id uuid NOT NULL,supplier_id uuid NOT NULL,invoice_number varchar(120) NOT NULL,total numeric(16,2) NOT NULL CHECK(total>0),paid numeric(16,2) NOT NULL CHECK(paid>=0 AND paid<=total),actor_id uuid NOT NULL REFERENCES users(id),created_at timestamptz NOT NULL DEFAULT now(),UNIQUE(business_id,id),FOREIGN KEY(business_id,branch_id) REFERENCES branches(business_id,id),FOREIGN KEY(business_id,supplier_id) REFERENCES suppliers(business_id,id),UNIQUE(business_id,supplier_id,invoice_number));
CREATE TABLE purchase_items(id uuid PRIMARY KEY,business_id uuid NOT NULL,purchase_id uuid NOT NULL,product_id uuid NOT NULL,quantity numeric(16,3) NOT NULL CHECK(quantity>0),unit_cost numeric(16,4) NOT NULL CHECK(unit_cost>=0),total numeric(16,2) NOT NULL,FOREIGN KEY(business_id,purchase_id) REFERENCES purchases(business_id,id),FOREIGN KEY(business_id,product_id) REFERENCES products(business_id,id),UNIQUE(purchase_id,product_id));
CREATE TABLE supplier_ledger(id uuid PRIMARY KEY,business_id uuid NOT NULL,supplier_id uuid NOT NULL,branch_id uuid NOT NULL,reference_id uuid NOT NULL,kind varchar(30) NOT NULL,amount numeric(16,2) NOT NULL,method varchar(20),created_at timestamptz NOT NULL DEFAULT now(),FOREIGN KEY(business_id,supplier_id) REFERENCES suppliers(business_id,id),FOREIGN KEY(business_id,branch_id) REFERENCES branches(business_id,id));
CREATE TABLE expenses(id uuid PRIMARY KEY,business_id uuid NOT NULL,branch_id uuid NOT NULL,category varchar(80) NOT NULL,note varchar(240) NOT NULL,amount numeric(16,2) NOT NULL CHECK(amount>0),method varchar(20) NOT NULL CHECK(method IN('CASH','CARD','BANK','OTHER')),expense_date date NOT NULL,actor_id uuid NOT NULL REFERENCES users(id),created_at timestamptz NOT NULL DEFAULT now(),FOREIGN KEY(business_id,branch_id) REFERENCES branches(business_id,id));
CREATE TABLE cash_movements(id uuid PRIMARY KEY,business_id uuid NOT NULL,branch_id uuid NOT NULL,reference_id uuid NOT NULL,kind varchar(30) NOT NULL,amount numeric(16,2) NOT NULL,actor_id uuid NOT NULL REFERENCES users(id),created_at timestamptz NOT NULL DEFAULT now(),FOREIGN KEY(business_id,branch_id) REFERENCES branches(business_id,id));
CREATE TABLE sync_devices(id uuid PRIMARY KEY,business_id uuid NOT NULL,user_id uuid NOT NULL,name varchar(120) NOT NULL,revoked boolean NOT NULL DEFAULT false,last_seen_at timestamptz NOT NULL DEFAULT now(),UNIQUE(business_id,id),FOREIGN KEY(business_id,user_id) REFERENCES users(business_id,id));
CREATE TABLE idempotency_records(business_id uuid NOT NULL REFERENCES businesses(id),key uuid NOT NULL,request_hash char(64) NOT NULL,response jsonb NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),PRIMARY KEY(business_id,key));
CREATE TABLE conflict_records(id uuid PRIMARY KEY,business_id uuid NOT NULL REFERENCES businesses(id),device_id uuid,request_id uuid NOT NULL,reason varchar(240) NOT NULL,resolved boolean NOT NULL DEFAULT false,created_at timestamptz NOT NULL DEFAULT now());
