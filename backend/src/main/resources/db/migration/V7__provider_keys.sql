-- API keys of the LLM providers saved from the playground, encrypted with the secrets key (AES-GCM, the provider id
-- as associated data). A key set by an environment variable is never stored here.
CREATE TABLE provider_keys (
    provider_id   text   PRIMARY KEY,
    encrypted_key text   NOT NULL,
    updated_at    bigint NOT NULL
);
