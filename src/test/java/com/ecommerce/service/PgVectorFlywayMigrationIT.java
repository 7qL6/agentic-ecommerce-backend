package com.ecommerce.service;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
class PgVectorFlywayMigrationIT {

    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("multi_agent_ecommerce")
            .withUsername("ecommerce")
            .withPassword("ecommerce");

    @Test
    void postgresMigrationCreatesPgVectorKnowledgeSchema() throws Exception {
        Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/postgresql/migration")
                .load()
                .migrate();

        try (Connection connection = DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
             Statement statement = connection.createStatement()) {
            ResultSet extension = statement.executeQuery("select extname from pg_extension where extname = 'vector'");
            assertThat(extension.next()).isTrue();

            ResultSet column = statement.executeQuery("""
                    select udt_name
                    from information_schema.columns
                    where table_name = 'rag_knowledge_chunk'
                      and column_name = 'embedding'
                    """);
            assertThat(column.next()).isTrue();
            assertThat(column.getString("udt_name")).isEqualTo("vector");

            ResultSet harnessTable = statement.executeQuery("""
                    select table_name
                    from information_schema.tables
                    where table_name = 'harness_run_record'
                    """);
            assertThat(harnessTable.next()).isTrue();
        }
    }
}
