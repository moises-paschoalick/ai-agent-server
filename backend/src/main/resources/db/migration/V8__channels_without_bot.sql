-- WhatsApp channels have no Telegram bot: bot_id is null for them (UNIQUE still allows many nulls).
ALTER TABLE channels ALTER COLUMN bot_id DROP NOT NULL;
