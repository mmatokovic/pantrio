# Oracle pooled sequence upgrade

Run this deployment in a maintenance window when upgrading an existing schema with data.

1. Stop all old Pantrio JVMs and any other writers to the affected tables. Stop scheduled and manually launched batch jobs too: a running JVM can still hold IDs from a previously allocated block.
2. Take a recoverable Oracle backup using your normal procedure.
3. Run the new image's [one-off migration command](https://github.com/mmatokovic/pantrio/wiki/Deployment#one-off-migrations) while writers are stopped. Start the new version only after the migration succeeds. Before restoring traffic and batch, create an item, a storage, and a stock entry in an upgraded test or staging environment.

The migration advances `ITEMS_SEQ`, `STORAGE_SEQ`, and `ITEM_INSTANCE_SEQ` only forward. It skips empty tables. Oracle does not return discarded sequence values on rollback; gaps in IDs are expected.

If Liquibase reports that a sequence **is too far behind**, keep writers stopped. The bounded check could not advance it past the table's existing IDs. Have the DBA check the current sequence position and highest existing ID, move the sequence only forward so Hibernate's next 50-ID block starts above existing IDs, and preserve the increment of 50. Do not rewind a sequence or mark the changeset as applied; retry the migration after the sequence position is corrected.
