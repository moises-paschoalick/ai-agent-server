-- Media files of the threads (images of user messages; audio and generated media later).
-- Written once, never updated; removed with their thread.
CREATE TABLE media (
    id         text    PRIMARY KEY,
    thread_id  text    NOT NULL REFERENCES threads (id) ON DELETE CASCADE,
    kind       text    NOT NULL,
    mime_type  text    NOT NULL,
    size       integer NOT NULL,
    bytes      bytea   NOT NULL,
    created_at bigint  NOT NULL
);

CREATE INDEX media_thread_id ON media (thread_id);
