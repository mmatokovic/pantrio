# Pantrio tests

Run tests from the repository root with JDK 25. Integration tests need a running Docker engine.

```bash
./mvnw test             # Unit and ArchUnit tests across the reactor
./mvnw clean verify     # Also run Oracle integration tests and the OpenAPI compatibility check
```

- **Unit tests** (`*Should`): use Mockito for external collaborators. Use real generated mappers in service tests and assert the resulting values.
- **Integration tests** (`*IT`): extend `BaseIntegrationTest` for the HTTP API. It starts the app on a random port with Oracle Free 23 in Testcontainers and WireMock for external HTTP. Keep the application transaction boundaries and seed and clean up records using the test `JdbcTemplate`; don't wrap the test class in a rollback transaction.
- **Write operations**: assert the response and verify the committed result through a follow-up read or a database query. Include unchanged data when testing a failed operation.
- **API contract**: `ContractFreezeIT` exports the generated and frozen OpenAPI documents. The Maven verify phase fails on incompatible changes.

To focus on the two inventory API test classes:

```bash
./mvnw -pl pantrio-app -am verify -Dit.test=ItemControllerIT,StorageControllerIT,ContractFreezeIT
```

Include `ContractFreezeIT` in a targeted verify run because the OpenAPI diff reads the files it generates.
