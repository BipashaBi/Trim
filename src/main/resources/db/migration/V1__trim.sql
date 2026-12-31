CREATE TABLE users (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 name varchar(80) NOT NULL CHECK (length(trim(name))>0),
 email varchar(254) NOT NULL UNIQUE CHECK (email=lower(email)),
 password_hash varchar(100) NOT NULL,
 role varchar(10) NOT NULL CHECK(role IN ('USER','ADMIN')),
 enabled boolean NOT NULL DEFAULT true,
 created_at timestamptz NOT NULL DEFAULT now(),
 updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE short_urls (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 original_url varchar(2048) NOT NULL CHECK (original_url ~* '^https?://'),
 short_code varchar(32) COLLATE "C" NOT NULL UNIQUE CHECK(short_code ~ '^[a-zA-Z0-9_-]{3,32}$'),
 owner_id bigint REFERENCES users,
 is_private boolean NOT NULL DEFAULT false CHECK (NOT is_private OR owner_id IS NOT NULL),
 is_active boolean NOT NULL DEFAULT true,
 blocked boolean NOT NULL DEFAULT false,
 version bigint NOT NULL DEFAULT 0,
 expires_at timestamptz,
 created_at timestamptz NOT NULL DEFAULT now(),
 updated_at timestamptz NOT NULL DEFAULT now(),
 deleted_at timestamptz
);
CREATE INDEX url_owner_date ON short_urls(owner_id,created_at DESC,id DESC) WHERE deleted_at IS NULL;
CREATE INDEX url_date ON short_urls(created_at DESC,id DESC) WHERE deleted_at IS NULL;
CREATE INDEX url_expiry ON short_urls(expires_at) WHERE expires_at IS NOT NULL;
CREATE TABLE click_events (
 event_id uuid PRIMARY KEY,
 short_url_id bigint NOT NULL REFERENCES short_urls,
 clicked_at timestamptz NOT NULL,
 referrer_domain varchar(253),
 browser_family varchar(32) NOT NULL,
 device_type varchar(32) NOT NULL,
 country_code char(2)
);
CREATE INDEX event_url_time ON click_events(short_url_id,clicked_at);
CREATE INDEX event_time ON click_events(clicked_at);
CREATE TABLE daily_url_statistics (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 short_url_id bigint NOT NULL REFERENCES short_urls,
 event_date date NOT NULL,
 click_count bigint NOT NULL CHECK(click_count>=0),
 UNIQUE(short_url_id,event_date)
);
CREATE TABLE audit_logs (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 actor_id bigint REFERENCES users,
 action varchar(40) NOT NULL,
 resource_type varchar(16) NOT NULL,
 resource_id bigint NOT NULL,
 created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX audit_time ON audit_logs(created_at DESC);
CREATE TABLE outbox_events (
 event_id uuid PRIMARY KEY,
 payload text NOT NULL,
 created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX outbox_time ON outbox_events(created_at);
