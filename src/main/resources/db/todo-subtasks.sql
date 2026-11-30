ALTER TABLE todos
    ADD COLUMN parent_id BIGINT NULL,
    ADD CONSTRAINT fk_todos_parent FOREIGN KEY (parent_id) REFERENCES todos(id) ON DELETE CASCADE;
