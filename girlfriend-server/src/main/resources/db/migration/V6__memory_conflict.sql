-- P8：冲突持久化。记录候选与哪条已有记忆可能冲突（相似度 0.80–0.92）
ALTER TABLE memory_records
    ADD COLUMN conflict_with BIGINT UNSIGNED NULL AFTER source_type,
    ADD KEY idx_memory_records_conflict (conflict_with);
