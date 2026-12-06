-- Telegram channels: the bot (token encrypted inside body), the people talking to it and each message received.
CREATE TABLE channels (
    id         text   PRIMARY KEY,
    seq        bigint GENERATED ALWAYS AS IDENTITY,
    bot_id     bigint NOT NULL UNIQUE,
    created_at bigint NOT NULL,
    body       json   NOT NULL
);

CREATE TABLE channel_contacts (
    channel_id text NOT NULL REFERENCES channels (id) ON DELETE CASCADE,
    contact_id text NOT NULL,
    name       text NOT NULL,
    thread_id  text REFERENCES threads (id) ON DELETE SET NULL,
    PRIMARY KEY (channel_id, contact_id)
);
CREATE INDEX channel_contacts_thread ON channel_contacts (thread_id);

-- finished_at null = still being processed. Messages go away with their thread or channel.
CREATE TABLE channel_messages (
    seq         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    id          text   NOT NULL UNIQUE,
    channel_id  text   NOT NULL REFERENCES channels (id) ON DELETE CASCADE,
    contact_id  text   NOT NULL,
    bot_id      bigint NOT NULL,
    update_id   bigint NOT NULL,
    thread_id   text   REFERENCES threads (id) ON DELETE CASCADE,
    finished_at bigint,
    body        json   NOT NULL,
    UNIQUE (channel_id, bot_id, update_id)
);
CREATE INDEX channel_messages_channel ON channel_messages (channel_id, seq);
CREATE INDEX channel_messages_contact ON channel_messages (channel_id, contact_id, seq);
CREATE INDEX channel_messages_thread ON channel_messages (thread_id);
CREATE INDEX channel_messages_unfinished ON channel_messages (seq) WHERE finished_at IS NULL;
