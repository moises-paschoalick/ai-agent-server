-- YouTube videos: a file with source_url and no bytes waits for its text. source_id is the id of the video,
-- source_language the caption asked for (null: the video's own), and fetch_run_id the request already made for the
-- text, followed again after a restart instead of paying for another one.
ALTER TABLE knowledge_files
    ADD COLUMN source_url      text,
    ADD COLUMN source_id       text,
    ADD COLUMN source_language text,
    ADD COLUMN fetch_run_id    text;
