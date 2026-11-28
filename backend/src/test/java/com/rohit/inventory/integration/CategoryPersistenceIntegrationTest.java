package com.rohit.inventory.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Runs only when explicitly enabled against a disposable database named inventory_test. */
@EnabledIfEnvironmentVariable(named = "RUN_INTEGRATION_TESTS", matches = "true")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "eureka.client.enabled=false", "spring.cloud.config.enabled=false", "app.events.kafka-enabled=false",
    "app.cors.allowed-origin=http://localhost:5173",
    "spring.jpa.open-in-view=false", "spring.jpa.hibernate.ddl-auto=validate"
})
class CategoryPersistenceIntegrationTest {
    @Autowired TestRestTemplate http;
    @Autowired JdbcTemplate jdbc;

    @DynamicPropertySource
    static void isolatedDatabase(DynamicPropertyRegistry properties) {
        String url = System.getenv("INTEGRATION_DB_URL");
        if (url == null || !url.matches("jdbc:postgresql://[^/]+/inventory_test(\\?.*)?"))
            throw new IllegalStateException("INTEGRATION_DB_URL must point to an isolated inventory_test database");
        properties.add("spring.datasource.url", () -> url);
        properties.add("spring.datasource.username", () -> "inventory_test");
        properties.add("spring.datasource.password", () -> "inventory-test-password");
    }

    @Test void rejectsMissingTokenAndInvalidCredentials() {
        assertThat(http.getForEntity("/api/v1/categories", JsonNode.class).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        var badLogin = http.postForEntity("/api/v1/auth/login",
            Map.of("email", "admin@inventory.local", "password", "wrong-password"), JsonNode.class);
        assertThat(badLogin.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test void authenticatedCrudPersistsAndSoftDeletesInPostgres() {
        var login = http.postForEntity("/api/v1/auth/login",
            Map.of("email", "admin@inventory.local", "password", "Inventory@2026"), JsonNode.class);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        String token = login.getBody().path("data").path("accessToken").asText();
        assertThat(token).isNotBlank();
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);

        String name = "Integration " + UUID.randomUUID();
        var created = request(HttpMethod.POST, "/api/v1/categories", headers, Map.of("name", name));
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.OK);
        UUID id = UUID.fromString(created.getBody().path("data").path("id").asText());
        assertThat(jdbc.queryForObject("select name from categories where id = ?", String.class, id)).isEqualTo(name);

        var read = request(HttpMethod.GET, "/api/v1/categories/" + id, headers, null);
        assertThat(read.getBody().path("data").path("name").asText()).isEqualTo(name);
        var updated = request(HttpMethod.PUT, "/api/v1/categories/" + id, headers, Map.of("name", name + " updated"));
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(jdbc.queryForObject("select name from categories where id = ?", String.class, id)).isEqualTo(name + " updated");

        var deleted = request(HttpMethod.DELETE, "/api/v1/categories/" + id, headers, null);
        assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(jdbc.queryForObject("select status from categories where id = ?", String.class, id)).isEqualTo("INACTIVE");

        var invalid = request(HttpMethod.POST, "/api/v1/categories", headers, Map.of("name", ""));
        assertThat(invalid.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test void stockMovementPersistsAndInsufficientStockDoesNotChangeInventory() {
        UUID warehouse = UUID.randomUUID(), zone = UUID.randomUUID(), category = UUID.randomUUID(), product = UUID.randomUUID();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        jdbc.update("insert into warehouses(id, code, name) values (?, ?, ?)", warehouse, "W-" + suffix, "Test warehouse");
        jdbc.update("insert into warehouse_zones(id, warehouse_id, code, name) values (?, ?, ?, ?)", zone, warehouse, "Z-" + suffix, "Test zone");
        jdbc.update("insert into categories(id, name) values (?, ?)", category, "Stock test " + suffix);
        jdbc.update("insert into products(id, sku, name, category_id) values (?, ?, ?, ?)", product, "SKU-" + suffix, "Test product", category);
        var login = http.postForEntity("/api/v1/auth/login",
            Map.of("email", "admin@inventory.local", "password", "Inventory@2026"), JsonNode.class);
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(login.getBody().path("data").path("accessToken").asText());
        var in = request(HttpMethod.POST, "/api/v1/inventory/stock-in", headers,
            Map.of("warehouseId", warehouse, "zoneId", zone, "productId", product, "quantity", 3, "reason", "Integration test"));
        assertThat(in.getStatusCode()).isEqualTo(HttpStatus.OK);
        var out = request(HttpMethod.POST, "/api/v1/inventory/stock-out", headers,
            Map.of("warehouseId", warehouse, "zoneId", zone, "productId", product, "quantity", 4, "reason", "Integration test"));
        assertThat(out.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        BigDecimal quantity = jdbc.queryForObject("select on_hand_quantity from inventory where warehouse_id = ? and zone_id = ? and product_id = ?", BigDecimal.class, warehouse, zone, product);
        assertThat(quantity).isEqualByComparingTo("3");
    }

    private ResponseEntity<JsonNode> request(HttpMethod method, String path, HttpHeaders headers, Object body) {
        return http.exchange(path, method, new HttpEntity<>(body, headers), JsonNode.class);
    }
}
