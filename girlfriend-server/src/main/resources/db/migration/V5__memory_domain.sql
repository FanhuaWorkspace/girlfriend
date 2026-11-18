-- Project Memory —— 领域表（P2）
-- 只新增表，不修改任何现有表。命名统一 memory_ 前缀。
-- 约定：InnoDB / utf8mb4_0900_ai_ci / DATETIME(3) 存 UTC / BIGINT UNSIGNED 自增主键。

-- ---------------------------------------------------------------------------
-- 1. 记忆记录（当前生效版本）
--    owner_id 对应 users.id；scope_id 对应 users.public_id（见 P1 A2/A10 决策）
-- ---------------------------------------------------------------------------
CREATE TABLE memory_records (
    id               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id        CHAR(26)        NOT NULL,
    scope_id         CHAR(26)        NOT NULL,
    owner_id         BIGINT UNSIGNED NOT NULL,
    category         VARCHAR(32)     NOT NULL,
    title            VARCHAR(200)        NULL,
    content          TEXT            NOT NULL,
    status           VARCHAR(32)     NOT NULL DEFAULT 'pending_review',
    importance       DECIMAL(3, 2)   NOT NULL DEFAULT 0.50,
    confidence       DECIMAL(3, 2)   NOT NULL DEFAULT 0.50,
    current_version  INT             NOT NULL DEFAULT 1,
    lock_version     INT             NOT NULL DEFAULT 0,
    valid_from       DATETIME(3)         NULL,
    valid_until      DATETIME(3)         NULL,
    source_type      VARCHAR(32)     NOT NULL DEFAULT 'conversation',
    created_at       DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at       DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    archived_at      DATETIME(3)         NULL,
    deleted_at       DATETIME(3)         NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_memory_records_public (public_id),
    KEY idx_memory_records_scope_owner (scope_id, owner_id, status),
    KEY idx_memory_records_scope_category (scope_id, category, status),
    KEY idx_memory_records_updated (updated_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- ---------------------------------------------------------------------------
-- 2. 版本（不可变，追加写入）
-- ---------------------------------------------------------------------------
CREATE TABLE memory_versions (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    memory_id       BIGINT UNSIGNED NOT NULL,
    version_number  INT             NOT NULL,
    content         TEXT            NOT NULL,
    category        VARCHAR(32)     NOT NULL,
    change_type     VARCHAR(32)     NOT NULL,
    change_reason   TEXT                NULL,
    actor_type      VARCHAR(16)     NOT NULL,
    actor_id        VARCHAR(64)         NULL,
    approval_status VARCHAR(32)     NOT NULL,
    created_at      DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    approved_at     DATETIME(3)         NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_memory_versions (memory_id, version_number),
    CONSTRAINT fk_memory_versions_record FOREIGN KEY (memory_id) REFERENCES memory_records (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- ---------------------------------------------------------------------------
-- 3. 证据（最小摘录 + 来源引用）
--    message_id 用 BIGINT 以对齐现有 messages.id（偏离原文档的 VARCHAR，理由见 schema 文档）
-- ---------------------------------------------------------------------------
CREATE TABLE memory_evidence (
    id                 BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    memory_id          BIGINT UNSIGNED NOT NULL,
    version_id         BIGINT UNSIGNED     NULL,
    conversation_id    CHAR(26)            NULL,
    message_id         BIGINT UNSIGNED     NULL,
    source_type        VARCHAR(32)     NOT NULL DEFAULT 'conversation',
    evidence_excerpt   VARCHAR(500)        NULL,
    evidence_hash      CHAR(64)            NULL,
    created_at         DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_memory_evidence_memory (memory_id),
    KEY idx_memory_evidence_source (conversation_id, message_id),
    CONSTRAINT fk_memory_evidence_record FOREIGN KEY (memory_id) REFERENCES memory_records (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- ---------------------------------------------------------------------------
-- 4. 审核记录（只追加）
-- ---------------------------------------------------------------------------
CREATE TABLE memory_reviews (
    id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    memory_id   BIGINT UNSIGNED NOT NULL,
    version_id  BIGINT UNSIGNED     NULL,
    reviewer_id VARCHAR(64)     NOT NULL,
    decision    VARCHAR(16)     NOT NULL,
    reason      TEXT                NULL,
    created_at  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_memory_reviews_memory (memory_id, created_at),
    CONSTRAINT fk_memory_reviews_record FOREIGN KEY (memory_id) REFERENCES memory_records (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- ---------------------------------------------------------------------------
-- 5. 反馈
-- ---------------------------------------------------------------------------
CREATE TABLE memory_feedback (
    id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    memory_id     BIGINT UNSIGNED NOT NULL,
    version_id    BIGINT UNSIGNED     NULL,
    actor_id      VARCHAR(64)         NULL,
    feedback_type VARCHAR(32)     NOT NULL,
    content       TEXT                NULL,
    status        VARCHAR(32)     NOT NULL DEFAULT 'open',
    created_at    DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    processed_at  DATETIME(3)         NULL,
    PRIMARY KEY (id),
    KEY idx_memory_feedback_memory (memory_id, status),
    CONSTRAINT fk_memory_feedback_record FOREIGN KEY (memory_id) REFERENCES memory_records (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- ---------------------------------------------------------------------------
-- 6. 出箱（MySQL → Qdrant 异步同步）
-- ---------------------------------------------------------------------------
CREATE TABLE memory_outbox (
    id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    event_id      CHAR(36)        NOT NULL,
    aggregate_id  VARCHAR(64)     NOT NULL,
    event_type    VARCHAR(32)     NOT NULL,
    payload       JSON                NULL,
    status        VARCHAR(16)     NOT NULL DEFAULT 'pending',
    retry_count   INT             NOT NULL DEFAULT 0,
    next_retry_at DATETIME(3)         NULL,
    last_error    TEXT                NULL,
    created_at    DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    processed_at  DATETIME(3)         NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_memory_outbox_event (event_id),
    KEY idx_memory_outbox_due (status, next_retry_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- ---------------------------------------------------------------------------
-- 7. 删除任务（幂等、可重试）
-- ---------------------------------------------------------------------------
CREATE TABLE memory_deletion_jobs (
    id                       BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    memory_id                BIGINT UNSIGNED NOT NULL,
    requested_by             VARCHAR(64)     NOT NULL,
    authorization_reference  VARCHAR(128)        NULL,
    status                   VARCHAR(16)     NOT NULL DEFAULT 'pending',
    mysql_completed          TINYINT(1)      NOT NULL DEFAULT 0,
    qdrant_completed         TINYINT(1)      NOT NULL DEFAULT 0,
    mem0_completed           TINYINT(1)      NOT NULL DEFAULT 0,
    created_at               DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    completed_at             DATETIME(3)         NULL,
    PRIMARY KEY (id),
    KEY idx_memory_deletion_status (status, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- ---------------------------------------------------------------------------
-- 8. 索引状态（embedding 模型/维度/重建时间）
-- ---------------------------------------------------------------------------
CREATE TABLE memory_index_state (
    id               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    collection_name  VARCHAR(64)     NOT NULL,
    embedding_model  VARCHAR(128)    NOT NULL,
    dimensions       INT             NOT NULL,
    status           VARCHAR(16)     NOT NULL DEFAULT 'ready',
    last_rebuild_at  DATETIME(3)         NULL,
    note             VARCHAR(255)        NULL,
    created_at       DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at       DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_memory_index_collection (collection_name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
