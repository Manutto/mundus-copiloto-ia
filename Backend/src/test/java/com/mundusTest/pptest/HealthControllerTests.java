package com.mundusTest.pptest;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.mundusTest.pptest.controller.HealthController;
import com.mundusTest.pptest.repository.HealthRepository;
import com.mundusTest.pptest.service.HealthService;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;

class HealthControllerTests {
  @Test
  void responde503CuandoLaBaseNoEstaDisponible() {
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    when(jdbc.queryForObject("SELECT 1", Integer.class))
        .thenThrow(new DataAccessResourceFailureException("detalle privado"));
    var response = new HealthController(new HealthService(new HealthRepository(jdbc))).health();
    assertEquals(503, response.getStatusCode().value());
    assertEquals("DOWN", response.getBody().get("status"));
    assertFalse(response.getBody().toString().contains("detalle privado"));
  }

  @Test
  void responde200ConBaseDisponible() {
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    when(jdbc.queryForObject("SELECT 1", Integer.class)).thenReturn(1);
    assertEquals(
        200,
        new HealthController(new HealthService(new HealthRepository(jdbc)))
            .health()
            .getStatusCode()
            .value());
  }
}
