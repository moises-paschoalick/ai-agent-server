-- MCP servers the assistants may use: address, reviewed tools and, encrypted inside body, the credential.
CREATE TABLE mcp_servers (
    id         text   PRIMARY KEY,
    seq        bigint GENERATED ALWAYS AS IDENTITY,
    name       text   NOT NULL UNIQUE,
    created_at bigint NOT NULL,
    body       json   NOT NULL
);
