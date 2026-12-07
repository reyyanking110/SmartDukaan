package com.smartdukaan.pos;

import java.net.URI;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;

/** Fail closed before accepting staging traffic. Never include connection secrets in errors. */
@Configuration
@Profile("staging")
class StagingGuard {

  static void validate(String url, String runtime, String migration) {
    try {
      URI uri = URI.create(url.substring("jdbc:".length()));
      String query = uri.getQuery();
      java.util.Set<String> allowed = java.util.Set.of(
        "sslmode",
        "sslrootcert",
        "currentSchema",
        "connectTimeout",
        "socketTimeout",
        "tcpKeepAlive",
        "ApplicationName"
      );
      if (
        query != null &&
        java.util.Arrays.stream(query.split("&")).anyMatch(
          p -> !allowed.contains(p.split("=", 2)[0])
        )
      ) throw new IllegalArgumentException();
      if (
        !url.startsWith("jdbc:postgresql://") ||
        uri.getHost() == null ||
        uri.getUserInfo() != null ||
        query == null ||
        !java.util.Arrays.asList(query.split("&")).contains(
          "sslmode=verify-full"
        ) ||
        java.util.Arrays.stream(query.split("&"))
          .filter(p -> p.startsWith("sslmode="))
          .count() != 1 ||
        runtime.isBlank() ||
        runtime.equals("postgres") ||
        runtime.equals(migration)
      ) throw new IllegalArgumentException();
    } catch (RuntimeException e) {
      throw new IllegalStateException(
        "Staging requires verified PostgreSQL TLS and distinct non-superuser runtime/migration identities."
      );
    }
  }

  @Bean
  SmartInitializingSingleton verifyStagingDatabase(
    JdbcTemplate db,
    @Value("${spring.datasource.url}") String url,
    @Value("${spring.datasource.username}") String runtime,
    @Value("${spring.flyway.user}") String migration,
    @Value("${spring.flyway.default-schema}") String schema
  ) {
    return () -> {
      validate(url, runtime, migration);
      if (
        !schema.equals(
          db.queryForObject("select current_schema()", String.class)
        )
      ) throw new IllegalStateException(
        "Staging runtime and migration schemas must match."
      );
      Boolean unsafe = db.queryForObject(
        "select rolsuper or rolcreatedb or rolcreaterole or rolbypassrls from pg_roles where rolname=current_user",
        Boolean.class
      );
      Boolean ownsSchema = db.queryForObject(
        "select has_schema_privilege(current_user,current_schema(),'CREATE')",
        Boolean.class
      );
      if (
        !Boolean.FALSE.equals(unsafe) || !Boolean.FALSE.equals(ownsSchema)
      ) throw new IllegalStateException(
        "Staging runtime database permissions are excessive."
      );
    };
  }
}
