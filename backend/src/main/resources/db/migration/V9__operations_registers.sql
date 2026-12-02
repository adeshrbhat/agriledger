CREATE TABLE plantation_assets (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    farm_id bigint NOT NULL REFERENCES farms,
    name varchar(120) NOT NULL,
    category varchar(80) NOT NULL,
    serial_number varchar(100) NOT NULL DEFAULT '',
    plantation_id bigint,
    acquired_on date NOT NULL,
    cost numeric(20,2) NOT NULL CHECK(cost>=0),
    lifespan_months integer CHECK(lifespan_months BETWEEN 1 AND 1200),
    condition varchar(60) NOT NULL DEFAULT '',
    journal_id bigint,
    request_key uuid NOT NULL,
    request_hash text NOT NULL,
    UNIQUE(farm_id,id),UNIQUE(farm_id,request_key),UNIQUE(farm_id,journal_id),
    FOREIGN KEY(farm_id,plantation_id) REFERENCES plantations(farm_id,id),
    FOREIGN KEY(farm_id,journal_id) REFERENCES business_journals(farm_id,id)
);
CREATE TABLE asset_services (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    farm_id bigint NOT NULL REFERENCES farms,
    asset_id bigint NOT NULL,
    serviced_on date NOT NULL,
    next_service date CHECK(next_service>=serviced_on),
    description varchar(500) NOT NULL,
    cost numeric(20,2) NOT NULL CHECK(cost>=0),
    journal_id bigint,
    request_key uuid NOT NULL,
    request_hash text NOT NULL,
    UNIQUE(farm_id,request_key),UNIQUE(farm_id,journal_id),
    FOREIGN KEY(farm_id,asset_id) REFERENCES plantation_assets(farm_id,id),
    FOREIGN KEY(farm_id,journal_id) REFERENCES business_journals(farm_id,id)
);
CREATE INDEX asset_services_due ON asset_services(farm_id,asset_id,serviced_on,id);
CREATE TABLE farm_observations (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    farm_id bigint NOT NULL REFERENCES farms,
    plantation_id bigint,
    block_id bigint,
    observed_on date NOT NULL,
    kind varchar(20) NOT NULL CHECK(kind IN ('ACTIVITY','IRRIGATION','RAINFALL','CROP_HEALTH','MARKET_PRICE')),
    title varchar(120) NOT NULL,
    measured numeric(18,3) CHECK(measured>=0),
    unit varchar(40),
    source varchar(160),
    notes varchar(500) NOT NULL DEFAULT '',
    recorded_by bigint NOT NULL,
    CHECK(block_id IS NULL OR plantation_id IS NOT NULL),
    FOREIGN KEY(farm_id,plantation_id) REFERENCES plantations(farm_id,id),
    FOREIGN KEY(farm_id,plantation_id,block_id) REFERENCES plantation_blocks(farm_id,plantation_id,id),
    FOREIGN KEY(farm_id,recorded_by) REFERENCES users(farm_id,id)
);
CREATE INDEX farm_observations_date ON farm_observations(farm_id,observed_on,id);
