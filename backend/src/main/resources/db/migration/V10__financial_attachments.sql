CREATE TABLE journal_attachments (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    farm_id bigint NOT NULL REFERENCES farms,
    journal_id bigint NOT NULL,
    filename varchar(150) NOT NULL,
    content_type varchar(30) NOT NULL CHECK(content_type IN ('application/pdf','image/jpeg','image/png')),
    content bytea NOT NULL CHECK(octet_length(content) BETWEEN 8 AND 5242880),
    uploaded_by bigint NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY(farm_id,journal_id) REFERENCES business_journals(farm_id,id),
    FOREIGN KEY(farm_id,uploaded_by) REFERENCES users(farm_id,id)
);
CREATE INDEX journal_attachments_parent ON journal_attachments(farm_id,journal_id,id);
