-- The number the new assistant will answer on, asked before it is created.
ALTER TABLE account_manager_links ADD COLUMN setup_number varchar(15);
