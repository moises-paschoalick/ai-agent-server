-- Cost in US$ of a model call (ai-finops), with the price at the time of the call; null when unknown.
ALTER TABLE audit_events ADD COLUMN cost_usd numeric(20, 10);
ALTER TABLE audit_events ADD COLUMN input_cost_usd numeric(20, 10);
ALTER TABLE audit_events ADD COLUMN output_cost_usd numeric(20, 10);
