ALTER TABLE todos MODIFY COLUMN detail LONGTEXT NULL;

CREATE TABLE IF NOT EXISTS merge_history (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    target_id BIGINT NOT NULL,
    source_id BIGINT NOT NULL,
    merged_by BIGINT NOT NULL,
    target_before LONGTEXT NOT NULL,
    source_before LONGTEXT NOT NULL,
    merged_after LONGTEXT NOT NULL,
    merged_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_merge_history_source UNIQUE (source_id)
);
