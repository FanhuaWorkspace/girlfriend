-- 审计修复：HTTP 方法+路径可能超过 64 字符，写入失败会污染业务事务
ALTER TABLE audit_logs
    MODIFY COLUMN action VARCHAR(255) NOT NULL,
    MODIFY COLUMN target_id VARCHAR(255) NULL;
