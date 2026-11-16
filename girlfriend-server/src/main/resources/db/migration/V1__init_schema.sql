-- Project Girlfriend — 初始 Schema
-- 依据 docs/DATABASE.md v1.0.0
-- 约定：InnoDB / utf8mb4 / 时间统一 UTC / DATETIME(3)

CREATE TABLE users (
    id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id     CHAR(26)        NOT NULL,
    channel       VARCHAR(64)     NOT NULL,
    external_id   VARCHAR(128)    NOT NULL,
    display_name  VARCHAR(64)         NULL,
    created_at    DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at    DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_users_public_id (public_id),
    UNIQUE KEY uk_users_channel_external (channel, external_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE personas (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id       CHAR(26)        NOT NULL,
    name            VARCHAR(64)     NOT NULL,
    config          JSON            NOT NULL,
    current_version INT             NOT NULL DEFAULT 1,
    enabled         TINYINT(1)      NOT NULL DEFAULT 1,
    created_at      DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at      DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_personas_public_id (public_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE persona_versions (
    id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    persona_id  BIGINT UNSIGNED NOT NULL,
    version     INT             NOT NULL,
    config      JSON            NOT NULL,
    change_note VARCHAR(255)        NULL,
    created_at  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_persona_versions (persona_id, version),
    CONSTRAINT fk_persona_versions_persona FOREIGN KEY (persona_id) REFERENCES personas (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE conversations (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id       CHAR(26)        NOT NULL,
    user_id         BIGINT UNSIGNED NOT NULL,
    persona_id      BIGINT UNSIGNED NOT NULL,
    channel         VARCHAR(32)     NOT NULL,
    status          VARCHAR(32)     NOT NULL DEFAULT 'ACTIVE',
    last_message_at DATETIME(3)         NULL,
    created_at      DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at      DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_conversations_public_id (public_id),
    KEY idx_conversations_user_last (user_id, last_message_at DESC),
    CONSTRAINT fk_conversations_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_conversations_persona FOREIGN KEY (persona_id) REFERENCES personas (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE messages (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    conversation_id BIGINT UNSIGNED NOT NULL,
    role            VARCHAR(32)     NOT NULL,
    content         TEXT            NOT NULL,
    external_id     VARCHAR(128)        NULL,
    channel         VARCHAR(32)         NULL,
    send_status     VARCHAR(32)     NOT NULL DEFAULT 'PENDING',
    metadata        JSON                NULL,
    occurred_at     DATETIME(3)     NOT NULL,
    created_at      DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_messages_external (channel, external_id),
    KEY idx_messages_conv_time (conversation_id, occurred_at DESC),
    CONSTRAINT fk_messages_conversation FOREIGN KEY (conversation_id) REFERENCES conversations (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE conversation_summaries (
    id                    BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    conversation_id       BIGINT UNSIGNED NOT NULL,
    summary               TEXT            NOT NULL,
    covered_message_count INT             NOT NULL DEFAULT 0,
    token_count           INT             NOT NULL DEFAULT 0,
    created_at            DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at            DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_summaries_conversation (conversation_id),
    CONSTRAINT fk_summaries_conversation FOREIGN KEY (conversation_id) REFERENCES conversations (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE memories (
    id                 BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id          CHAR(26)        NOT NULL,
    user_id            BIGINT UNSIGNED NOT NULL,
    conversation_id    BIGINT UNSIGNED     NULL,
    type               VARCHAR(32)     NOT NULL,
    content            VARCHAR(1000)   NOT NULL,
    importance         DECIMAL(3, 2)   NOT NULL DEFAULT 0.50,
    confidence         DECIMAL(3, 2)   NOT NULL DEFAULT 0.50,
    status             VARCHAR(32)     NOT NULL DEFAULT 'PENDING',
    enabled            TINYINT(1)      NOT NULL DEFAULT 1,
    is_sensitive       TINYINT(1)      NOT NULL DEFAULT 0,
    source_message_ids JSON                NULL,
    expires_at         DATETIME(3)         NULL,
    version            INT             NOT NULL DEFAULT 0,
    created_at         DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at         DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    deleted_at         DATETIME(3)         NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_memories_public_id (public_id),
    KEY idx_memories_user_status (user_id, status, enabled),
    KEY idx_memories_type (type),
    CONSTRAINT fk_memories_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE memory_relations (
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    from_memory_id BIGINT UNSIGNED NOT NULL,
    to_memory_id   BIGINT UNSIGNED NOT NULL,
    relation_type  VARCHAR(32)     NOT NULL,
    created_at     DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_memory_relations (from_memory_id, to_memory_id, relation_type),
    KEY idx_memory_relations_to (to_memory_id),
    CONSTRAINT fk_memory_relations_from FOREIGN KEY (from_memory_id) REFERENCES memories (id) ON DELETE CASCADE,
    CONSTRAINT fk_memory_relations_to FOREIGN KEY (to_memory_id) REFERENCES memories (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE emotion_states (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    conversation_id BIGINT UNSIGNED NOT NULL,
    emotion         VARCHAR(32)     NOT NULL DEFAULT 'NEUTRAL',
    intensity       DECIMAL(3, 2)   NOT NULL DEFAULT 0.50,
    updated_at      DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_emotion_conversation (conversation_id),
    CONSTRAINT fk_emotion_conversation FOREIGN KEY (conversation_id) REFERENCES conversations (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE scheduled_tasks (
    id               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id        CHAR(26)        NOT NULL,
    user_id          BIGINT UNSIGNED NOT NULL,
    type             VARCHAR(32)     NOT NULL,
    cron_expr        VARCHAR(128)        NULL,
    run_at           DATETIME(3)         NULL,
    timezone         VARCHAR(64)     NOT NULL DEFAULT 'Asia/Shanghai',
    message_template TEXT            NOT NULL,
    enabled          TINYINT(1)      NOT NULL DEFAULT 1,
    paused           TINYINT(1)      NOT NULL DEFAULT 0,
    next_run_at      DATETIME(3)         NULL,
    last_run_at      DATETIME(3)         NULL,
    created_at       DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at       DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_tasks_public_id (public_id),
    KEY idx_tasks_due (enabled, paused, next_run_at),
    CONSTRAINT fk_tasks_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE scheduled_task_logs (
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    task_id      BIGINT UNSIGNED NOT NULL,
    scheduled_at DATETIME(3)     NOT NULL,
    status       VARCHAR(32)     NOT NULL,
    reason       VARCHAR(255)        NULL,
    message_id   BIGINT UNSIGNED     NULL,
    created_at   DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_task_logs_slot (task_id, scheduled_at),
    CONSTRAINT fk_task_logs_task FOREIGN KEY (task_id) REFERENCES scheduled_tasks (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE llm_providers (
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id      CHAR(26)        NOT NULL,
    name           VARCHAR(64)     NOT NULL,
    provider_type  VARCHAR(32)     NOT NULL DEFAULT 'OPENAI_COMPATIBLE',
    base_url       VARCHAR(255)    NOT NULL,
    model          VARCHAR(128)    NOT NULL,
    api_key_cipher VARCHAR(512)        NULL,
    timeout_ms     INT             NOT NULL DEFAULT 30000,
    max_retries    INT             NOT NULL DEFAULT 1,
    enabled        TINYINT(1)      NOT NULL DEFAULT 1,
    created_at     DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at     DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_providers_public_id (public_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE llm_usage_logs (
    id                BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    provider_id       BIGINT UNSIGNED NOT NULL,
    conversation_id   BIGINT UNSIGNED     NULL,
    prompt_tokens     INT             NOT NULL DEFAULT 0,
    completion_tokens INT             NOT NULL DEFAULT 0,
    total_tokens      INT             GENERATED ALWAYS AS (prompt_tokens + completion_tokens) STORED,
    latency_ms        INT             NOT NULL DEFAULT 0,
    status            VARCHAR(32)     NOT NULL,
    error_code        VARCHAR(64)         NULL,
    created_at        DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_usage_time (created_at),
    CONSTRAINT fk_usage_provider FOREIGN KEY (provider_id) REFERENCES llm_providers (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE system_configs (
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    config_key   VARCHAR(128)    NOT NULL,
    config_value TEXT            NOT NULL,
    value_type   VARCHAR(32)     NOT NULL DEFAULT 'STRING',
    description  VARCHAR(255)        NULL,
    updated_at   DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_system_configs_key (config_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE audit_logs (
    id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    actor_user_id BIGINT UNSIGNED     NULL,
    action        VARCHAR(64)     NOT NULL,
    target_type   VARCHAR(64)         NULL,
    target_id     VARCHAR(64)         NULL,
    detail        JSON                NULL,
    result        VARCHAR(32)     NOT NULL,
    ip            VARCHAR(45)         NULL,
    created_at    DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_audit_time (created_at),
    KEY idx_audit_target (target_type, target_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
