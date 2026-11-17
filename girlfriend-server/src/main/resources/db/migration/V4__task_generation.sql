-- 主动任务：支持 AI 生成消息
ALTER TABLE scheduled_tasks
    ADD COLUMN generation_mode VARCHAR(16) NOT NULL DEFAULT 'TEMPLATE' AFTER message_template,
    ADD COLUMN ai_prompt VARCHAR(255) NULL AFTER generation_mode;
