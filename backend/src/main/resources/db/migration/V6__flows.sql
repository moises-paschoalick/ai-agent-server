-- Tool flows: the flow (draft and published versions inside body), the connections of its nodes
-- (secret encrypted inside body) and the record of each execution.
CREATE TABLE flows (
    id         text   PRIMARY KEY,
    seq        bigint GENERATED ALWAYS AS IDENTITY,
    created_at bigint NOT NULL,
    body       json   NOT NULL
);

CREATE TABLE flow_connections (
    id         text   PRIMARY KEY,
    seq        bigint GENERATED ALWAYS AS IDENTITY,
    name       text   NOT NULL UNIQUE,
    created_at bigint NOT NULL,
    body       json   NOT NULL
);

-- flow_version null: a test of the draft. Executions go away with their flow and with their thread.
CREATE TABLE flow_executions (
    seq          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    id           text   NOT NULL UNIQUE,
    flow_id      text   NOT NULL REFERENCES flows (id) ON DELETE CASCADE,
    flow_version integer,
    thread_id    text   REFERENCES threads (id) ON DELETE CASCADE,
    run_id       text,
    tool_call_id text,
    status       text   NOT NULL,
    started_at   bigint NOT NULL,
    body         json   NOT NULL
);
CREATE INDEX flow_executions_flow ON flow_executions (flow_id, seq);
CREATE INDEX flow_executions_thread ON flow_executions (thread_id);
CREATE INDEX flow_executions_tool_call ON flow_executions (run_id, tool_call_id);
CREATE INDEX flow_executions_started ON flow_executions (started_at);
