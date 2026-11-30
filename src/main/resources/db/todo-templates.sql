CREATE TABLE IF NOT EXISTS todo_templates (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(500) NOT NULL,
    CONSTRAINT fk_todo_templates_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS todo_template_items (
    template_id BIGINT NOT NULL,
    position INT NOT NULL,
    title VARCHAR(255) NOT NULL,
    PRIMARY KEY (template_id, position),
    CONSTRAINT fk_todo_template_items_template FOREIGN KEY (template_id) REFERENCES todo_templates(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
