package com.example.energy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;

/**
 * Thin wrapper over the GridDB Cloud Web API (REST). The data for this post is
 * already in a TIME_SERIES container, so the analysis only needs to read it back
 * out with SQL and run the occasional TQL aggregation.
 */
public class GridDbCloudClient {

    private final String baseUrl;
    private final String authHeader;
    private final HttpClient http;
    private final ObjectMapper mapper = new ObjectMapper();

    public GridDbCloudClient(String baseUrl, String user, String password) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        String token = Base64.getEncoder()
                .encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8));
        this.authHeader = "Basic " + token;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
    }

    /** Run a SQL SELECT; returns the parsed JSON response. */
    public JsonNode sqlSelect(String statement) throws Exception {
        ArrayNode body = mapper.createArrayNode();
        ObjectNode q = body.addObject();
        q.put("type", "sql-select");
        q.put("stmt", statement);
        return mapper.readTree(send("POST", "/sql", body.toString()));
    }

    /** Run a TQL statement against one container; returns the parsed JSON response. */
    public JsonNode tql(String container, String statement) throws Exception {
        ArrayNode body = mapper.createArrayNode();
        ObjectNode q = body.addObject();
        q.put("name", container);
        q.put("stmt", statement);
        q.putArray("columns");
        return mapper.readTree(send("POST", "/tql", body.toString()));
    }

    private String send(String method, String path, String jsonBody) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + path))
                .header("Authorization", authHeader)
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                .timeout(Duration.ofSeconds(120))
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        int code = response.statusCode();
        if (code < 200 || code >= 300) {
            throw new RuntimeException("GridDB Web API " + method + " " + path
                    + " failed: HTTP " + code + " -> " + response.body());
        }
        return response.body();
    }

    public boolean containerExists(String name) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/containers/" + name + "/info"))
                .header("Authorization", authHeader)
                .GET()
                .timeout(Duration.ofSeconds(30))
                .build();
        return http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() == 200;
    }

    /** Create a TIME_SERIES container, skipped if it already exists. */
    public boolean createTimeSeriesContainer(String name, List<Column> columns) throws Exception {
        if (containerExists(name)) {
            return false;
        }
        ObjectNode body = mapper.createObjectNode();
        body.put("container_name", name);
        body.put("container_type", "TIME_SERIES");
        body.put("rowkey", true);
        ArrayNode cols = body.putArray("columns");
        for (Column c : columns) {
            ObjectNode col = cols.addObject();
            col.put("name", c.name());
            col.put("type", c.type());
        }
        send("POST", "/containers", body.toString());
        return true;
    }

    /** Bulk-insert rows (values in column order) in batches. */
    public void putRows(String container, List<List<Object>> rows, int batch) throws Exception {
        for (int i = 0; i < rows.size(); i += batch) {
            List<List<Object>> chunk = rows.subList(i, Math.min(i + batch, rows.size()));
            send("PUT", "/containers/" + container + "/rows", mapper.valueToTree(chunk).toString());
        }
    }

    /** Column descriptor for container creation. */
    public record Column(String name, String type) {
    }

    /** Fetch every row of a container into a typed list of readings. */
    public List<Reading> fetchAll(String container) throws Exception {
        JsonNode results = sqlSelect("SELECT * FROM " + container + " ORDER BY ts").get(0).get("results");
        List<Reading> readings = new java.util.ArrayList<>(results.size());
        for (JsonNode r : results) {
            readings.add(new Reading(
                    java.time.Instant.parse(r.get(0).asText()),
                    r.get(1).asDouble(), r.get(2).asDouble(), r.get(3).asDouble(),
                    r.get(4).asDouble(), r.get(5).asDouble(), r.get(6).asDouble()));
        }
        return readings;
    }
}
