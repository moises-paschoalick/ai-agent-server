-- Knowledge bases (also the vector stores of /v1). Apart from db/migration because it needs the extension "vector":
-- without it the server runs, only with the bases unavailable.
CREATE TABLE knowledge_bases (
    id              text    PRIMARY KEY,
    seq             bigint  GENERATED ALWAYS AS IDENTITY,
    name            text    NOT NULL,
    description     text,
    embedding_model text    NOT NULL,
    dimensions      integer NOT NULL,
    metadata        json    NOT NULL,
    created_at      bigint  NOT NULL
);

-- origin: panel (deleted with the last base that uses it) or v1 (kept until DELETE /v1/files/{id}).
CREATE TABLE knowledge_files (
    id         text    PRIMARY KEY,
    seq        bigint  GENERATED ALWAYS AS IDENTITY,
    name       text    NOT NULL,
    mime_type  text    NOT NULL,
    size       integer NOT NULL,
    bytes      bytea   NOT NULL,
    origin     text    NOT NULL,
    created_at bigint  NOT NULL
);

-- A file in a base. attempts: indexings started and not finished, saved before each one starts.
CREATE TABLE knowledge_documents (
    base_id       text    NOT NULL REFERENCES knowledge_bases (id) ON DELETE CASCADE,
    file_id       text    NOT NULL REFERENCES knowledge_files (id) ON DELETE CASCADE,
    seq           bigint  GENERATED ALWAYS AS IDENTITY,
    status        text    NOT NULL,
    error_code    text,
    error         text,
    attempts      integer NOT NULL DEFAULT 0,
    skipped_pages integer NOT NULL DEFAULT 0,
    chunks        integer NOT NULL DEFAULT 0,
    tokens        integer NOT NULL DEFAULT 0,
    chunk_size    integer NOT NULL,
    chunk_overlap integer NOT NULL,
    batch_id      text,
    created_at    bigint  NOT NULL,
    PRIMARY KEY (base_id, file_id)
);
CREATE INDEX knowledge_documents_file ON knowledge_documents (file_id);
CREATE INDEX knowledge_documents_batch ON knowledge_documents (batch_id);

-- embedding has no fixed size: each base has its own model. The primary key also finds the chunks of a base.
-- MAIN keeps the vector in the row, while the text goes out of it: the exact search reads every vector of the bases,
-- and out of the row that took many times longer.
CREATE TABLE knowledge_chunks (
    base_id   text    NOT NULL,
    file_id   text    NOT NULL,
    position  integer NOT NULL,
    page      integer,
    content   text    NOT NULL,
    embedding halfvec STORAGE MAIN NOT NULL,
    PRIMARY KEY (base_id, file_id, position),
    FOREIGN KEY (base_id, file_id) REFERENCES knowledge_documents (base_id, file_id) ON DELETE CASCADE
);
