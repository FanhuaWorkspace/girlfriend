-- 角色定义接收层（Character Definition Ingestion）
-- 1) personas 补充角色类型与描述
-- 2) 新增定义版本表（原文 + 哈希 + 状态机）
-- 3) 新增章节表（保留未知章节）
ALTER TABLE personas
    ADD COLUMN character_type VARCHAR(32) NULL AFTER name,
    ADD COLUMN description VARCHAR(500) NULL AFTER character_type;

CREATE TABLE persona_definition_versions (
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    public_id      CHAR(26)        NOT NULL,
    persona_id     BIGINT UNSIGNED NOT NULL,
    version_number INT             NOT NULL,
    source_format  VARCHAR(16)     NOT NULL,
    raw_content    LONGTEXT        NOT NULL,
    normalized     JSON                NULL,
    content_hash   CHAR(64)        NOT NULL,
    status         VARCHAR(16)     NOT NULL DEFAULT 'PENDING',
    note           VARCHAR(255)        NULL,
    created_at     DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    activated_at   DATETIME(3)         NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_pdv_public (public_id),
    UNIQUE KEY uk_pdv_version (persona_id, version_number),
    KEY idx_pdv_hash (persona_id, content_hash),
    KEY idx_pdv_status (persona_id, status),
    CONSTRAINT fk_pdv_persona FOREIGN KEY (persona_id) REFERENCES personas (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE persona_definition_sections (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    version_id      BIGINT UNSIGNED NOT NULL,
    section_key     VARCHAR(64)     NOT NULL,
    section_title   VARCHAR(200)        NULL,
    section_content MEDIUMTEXT      NOT NULL,
    section_order   INT             NOT NULL DEFAULT 0,
    is_known        TINYINT(1)      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_pds_version (version_id, section_order),
    CONSTRAINT fk_pds_version FOREIGN KEY (version_id) REFERENCES persona_definition_versions (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
