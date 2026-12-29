-- Which pages were left out; null in the documents indexed before this column, which only have the count.
ALTER TABLE knowledge_documents ADD COLUMN skipped_page_numbers integer[];
