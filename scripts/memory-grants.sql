-- Project Memory —— 独立数据库账号与最小权限（P2）
-- 由运维手工执行；代码与迁移都不会自动执行本文件。
--
-- 用法：
--   1) 把 CHANGE_ME_STRONG_PASSWORD 换成强随机密码（>= 24 位）
--   2) sudo docker compose exec -T mysql mysql -uroot -p"$DB_ROOT_PASSWORD" < scripts/memory-grants.sql
--   3) 把同一密码写入服务器 .env 的 MEMORY_DB_PASSWORD
--
-- 权限边界：
--   * 只能读写 8 张 memory_* 表，不能碰 users / messages / conversations 等业务表
--   * 没有任何 DDL 权限（迁移由 Girlfriend 的 Flyway 执行）

CREATE USER IF NOT EXISTS 'memory_service'@'%' IDENTIFIED BY 'CHANGE_ME_STRONG_PASSWORD';

GRANT SELECT, INSERT, UPDATE, DELETE ON `girlfriend`.`memory_records`        TO 'memory_service'@'%';
GRANT SELECT, INSERT, UPDATE, DELETE ON `girlfriend`.`memory_versions`       TO 'memory_service'@'%';
GRANT SELECT, INSERT, UPDATE, DELETE ON `girlfriend`.`memory_evidence`       TO 'memory_service'@'%';
GRANT SELECT, INSERT, UPDATE, DELETE ON `girlfriend`.`memory_reviews`        TO 'memory_service'@'%';
GRANT SELECT, INSERT, UPDATE, DELETE ON `girlfriend`.`memory_feedback`       TO 'memory_service'@'%';
GRANT SELECT, INSERT, UPDATE, DELETE ON `girlfriend`.`memory_outbox`         TO 'memory_service'@'%';
GRANT SELECT, INSERT, UPDATE, DELETE ON `girlfriend`.`memory_deletion_jobs`  TO 'memory_service'@'%';
GRANT SELECT, INSERT, UPDATE, DELETE ON `girlfriend`.`memory_index_state`    TO 'memory_service'@'%';

FLUSH PRIVILEGES;

-- 核对（应只列出上表 8 行）：
-- SHOW GRANTS FOR 'memory_service'@'%';
