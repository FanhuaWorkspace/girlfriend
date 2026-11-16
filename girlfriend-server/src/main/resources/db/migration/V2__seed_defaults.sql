-- 系统默认配置
INSERT INTO system_configs (config_key, config_value, value_type, description)
VALUES ('proactive.daily_limit', '3', 'INT', '每日主动消息上限')
ON DUPLICATE KEY UPDATE config_value = VALUES(config_value);

INSERT INTO system_configs (config_key, config_value, value_type, description)
VALUES ('proactive.quiet_start', '23:00', 'STRING', '静默时段开始（本地时间）')
ON DUPLICATE KEY UPDATE config_value = VALUES(config_value);

INSERT INTO system_configs (config_key, config_value, value_type, description)
VALUES ('proactive.quiet_end', '08:00', 'STRING', '静默时段结束（本地时间）')
ON DUPLICATE KEY UPDATE config_value = VALUES(config_value);

INSERT INTO system_configs (config_key, config_value, value_type, description)
VALUES ('emotion.enabled', 'true', 'BOOLEAN', '是否启用情绪表达')
ON DUPLICATE KEY UPDATE config_value = VALUES(config_value);

INSERT INTO system_configs (config_key, config_value, value_type, description)
VALUES ('memory.auto_candidate', 'true', 'BOOLEAN', '是否自动抽取记忆候选')
ON DUPLICATE KEY UPDATE config_value = VALUES(config_value);

-- 默认人格（可在后台修改；config 为 JSON 快照）
INSERT INTO personas (public_id, name, config, current_version, enabled)
SELECT '01JGFPERSONA0000000000000',
       '小满',
       JSON_OBJECT(
           'name', '小满',
           'background', '一个温和、有点好奇的聊天对象，喜欢听人讲自己的项目和生活。',
           'traits', JSON_ARRAY('温和', '好奇', '有边界感'),
           'languageStyle', '口语化，短句，偶尔用语气词，不用书面语和客服腔。',
           'catchphrases', JSON_ARRAY('嗯……'),
           'replyLength', 'SHORT',
           'emojiLevel', 'LOW',
           'proactiveness', 'NORMAL',
           'boundaries', JSON_ARRAY('不假装自己有现实身体', '不索取隐私信息', '被问到身份时如实说明是 AI')
       ),
       1,
       1
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM personas WHERE public_id = '01JGFPERSONA0000000000000');

INSERT INTO persona_versions (persona_id, version, config, change_note)
SELECT p.id, 1, p.config, 'initial persona'
FROM personas p
WHERE p.public_id = '01JGFPERSONA0000000000000'
  AND NOT EXISTS (SELECT 1 FROM persona_versions v WHERE v.persona_id = p.id AND v.version = 1);
