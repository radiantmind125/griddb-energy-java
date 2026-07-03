package com.example.energy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Loads data/household_power_hourly.csv into the GridDB TIME_SERIES container
 * {@code home_power_hourly}. Run this once before {@link EnergyCharts} to
 * populate your own GridDB Cloud instance. Creation is idempotent and the
 * timestamp rowkey makes re-loading an upsert, so it is safe to run repeatedly.
 */
public class LoadData {

    static final String CONTAINER = "home_power_hourly";
    static final Path CSV = Path.of("data", "household_power_hourly.csv");
    static final DateTimeFormatter CSV_TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    static final DateTimeFormatter GRIDDB_TS = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.000'Z'");

    public static void main(String[] args) throws Exception {
        GridDbCloudClient client = new GridDbCloudClient(
                env("GRIDDB_WEBAPI_URL"), env("GRIDDB_USER"), env("GRIDDB_PASSWORD"));

        boolean created = client.createTimeSeriesContainer(CONTAINER, List.of(
                new GridDbCloudClient.Column("ts", "TIMESTAMP"),
                new GridDbCloudClient.Column("active_power_kw", "DOUBLE"),
                new GridDbCloudClient.Column("voltage_v", "DOUBLE"),
                new GridDbCloudClient.Column("intensity_a", "DOUBLE"),
                new GridDbCloudClient.Column("sub_kitchen_wh", "DOUBLE"),
                new GridDbCloudClient.Column("sub_laundry_wh", "DOUBLE"),
                new GridDbCloudClient.Column("sub_climate_wh", "DOUBLE")));
        System.out.println("Container '" + CONTAINER + "': " + (created ? "created" : "already exists"));

        List<String> lines = Files.readAllLines(CSV);
        List<List<Object>> rows = new ArrayList<>(lines.size());
        for (int i = 1; i < lines.size(); i++) {   // skip header
            String[] f = lines.get(i).split(",");
            String ts = LocalDateTime.parse(f[0], CSV_TS).format(GRIDDB_TS);
            rows.add(List.of(ts,
                    Double.parseDouble(f[1]), Double.parseDouble(f[2]), Double.parseDouble(f[3]),
                    Double.parseDouble(f[4]), Double.parseDouble(f[5]), Double.parseDouble(f[6])));
        }
        client.putRows(CONTAINER, rows, 2000);
        System.out.println("Loaded " + rows.size() + " rows into '" + CONTAINER + "'");
    }

    private static String env(String key) {
        String v = System.getenv(key);
        if (v == null || v.isBlank()) {
            throw new IllegalStateException("Missing required environment variable: " + key);
        }
        return v;
    }
}
