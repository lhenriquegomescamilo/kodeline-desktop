# ADR 0001 — Persistência local com SQLDelight numa tabela `contribution`

**Estado:** aceite · **Data:** 2026-09-19

## Contexto

O `:infrastructure:persistence` guarda contribuições, tickets, sprints, o developer, as
definições e o registo da última sincronização em SQLite, em `~/.performance-tracker/perf.db`.
`Contribution` é uma hierarquia sealed com três variantes (commit, merge request, review) e
o `ARCHITECTURE.md` deixa em aberto uma tabela única com discriminador ou três tabelas.

## Decisão

- Uma tabela `contribution` com coluna `kind` e colunas nulas por variante. Todas as
  leituras do domínio são por janela temporal e ordenadas por `occurred_at`, iguais para
  as três variantes; uma tabela dá uma query, um índice e um `upsert` idempotente por `id`.
- Filtros já expressos no domínio (`ContributionFilter`) correm em Kotlin sobre as linhas
  da janela; a base é local e de um único utilizador.
- `SyncError` de uma sincronização falhada guarda-se numa coluna de texto através de
  `SyncErrorCodec`, exaustivo nos dois sentidos.
- O `VelocityReport` não é persistido em SQL: deriva das sprints e é guardado em memória
  (`InMemoryVelocityReportRepository`) e recalculado no arranque.
- Esquema versionado por `PRAGMA user_version` (gerido pelo `JdbcSqliteDriver`); migrações
  futuras em `src/commonMain/sqldelight/migrations/<n>.sqm`.

## Consequências

- Adicionar uma variante de contribuição = novas colunas nulas + um ramo no `when`.
- Se o volume crescer ao ponto de o filtro em Kotlin pesar, passam-se os critérios de
  `ContributionFilter` para a query; a port não muda.
