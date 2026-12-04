package com.mundusTest.pptest;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Evita que nuevas funcionalidades vuelvan a mezclar HTTP, negocio y persistencia. */
class ArquitecturaCapasTests {
  @Test
  void accesoSqlPermaneceEnRepositoryYControllersDeleganAServices() throws Exception {
    Path source = Path.of("src/main/java/com/mundusTest/pptest");
    try (var files = Files.walk(source)) {
      for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
        String text = Files.readString(file);
        String relative = source.relativize(file).toString().replace('\\', '/');
        if (!relative.startsWith("repository/")) {
          assertFalse(text.contains("JdbcTemplate"), relative + " no debe ejecutar JDBC");
          assertFalse(
              text.matches("(?s).*\\b(?:SELECT|INSERT INTO|UPDATE|DELETE FROM)\\s+.*"),
              relative + " no debe contener consultas SQL");
        }
        if (relative.startsWith("controller/")) {
          assertFalse(
              text.contains("import com.mundusTest.pptest.repository"),
              relative + " debe delegar al servicio");
        }
        if (relative.startsWith("repository/")) {
          assertFalse(
              text.contains("import com.mundusTest.pptest.service"),
              relative + " no debe depender de la capa superior");
        }
      }
    }
  }
}
