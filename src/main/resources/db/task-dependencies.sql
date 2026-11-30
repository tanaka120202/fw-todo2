CREATE TABLE IF NOT EXISTS task_dependencies (
    task_id BIGINT NOT NULL,
    prerequisite_id BIGINT NOT NULL,
    PRIMARY KEY (task_id, prerequisite_id),
    CONSTRAINT fk_dependencies_task FOREIGN KEY (task_id) REFERENCES todos(id) ON DELETE CASCADE,
    CONSTRAINT fk_dependencies_prerequisite FOREIGN KEY (prerequisite_id) REFERENCES todos(id) ON DELETE CASCADE,
    CONSTRAINT chk_dependencies_distinct CHECK (task_id <> prerequisite_id)
);
