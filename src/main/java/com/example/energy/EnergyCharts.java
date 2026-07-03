package com.example.energy;

import com.fasterxml.jackson.databind.JsonNode;
import org.jfree.chart.ChartFactory;
import org.jfree.chart.ChartUtils;
import org.jfree.chart.JFreeChart;
import org.jfree.chart.axis.NumberAxis;
import org.jfree.chart.axis.NumberTickUnit;
import org.jfree.chart.plot.PlotOrientation;
import org.jfree.chart.plot.XYPlot;
import org.jfree.chart.renderer.PaintScale;
import org.jfree.chart.renderer.xy.XYBlockRenderer;
import org.jfree.chart.ui.RectangleAnchor;
import org.jfree.data.category.DefaultCategoryDataset;
import org.jfree.data.time.Month;
import org.jfree.data.time.TimeSeries;
import org.jfree.data.time.TimeSeriesCollection;
import org.jfree.data.xy.DefaultXYZDataset;
import org.jfree.data.xy.XYSeries;
import org.jfree.data.xy.XYSeriesCollection;

import java.awt.Color;
import java.awt.Paint;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Reads the hourly series from GridDB and renders five charts of four years of
 * household electricity use. GridDB is the datastore: the data is queried back
 * out with SQL and one TQL TIME_AVG; the rest is plain Java + JFreeChart.
 */
public class EnergyCharts {

    static final String CONTAINER = "home_power_hourly";
    static final Path IMG = Path.of("images");

    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");
        Files.createDirectories(IMG);

        GridDbCloudClient client = new GridDbCloudClient(
                env("GRIDDB_WEBAPI_URL"), env("GRIDDB_USER"), env("GRIDDB_PASSWORD"));

        List<Reading> readings = client.fetchAll(CONTAINER);
        System.out.println("Fetched " + readings.size() + " rows from GridDB");
        double timeAvg = client.tql(CONTAINER, "select TIME_AVG(active_power_kw)")
                .get(0).get("results").get(0).get(0).asDouble();
        System.out.printf("GridDB TIME_AVG(active_power_kw) = %.3f kW%n", timeAvg);

        dailyLoadCurve(readings);
        weekdayVsWeekend(readings);
        monthlyTrend(readings);
        hourMonthHeatmap(readings);
        subMeteringByHour(readings);
        printKeyFigures(readings);
    }

    // --- 1. average daily load curve ------------------------------------------
    private static void dailyLoadCurve(List<Reading> rs) throws Exception {
        double[] mean = meanByHour(rs, Reading::activePowerKw);
        XYSeries s = new XYSeries("Mean active power");
        for (int h = 0; h < 24; h++) s.add(h, mean[h]);
        JFreeChart chart = ChartFactory.createXYLineChart(
                "Average electricity demand by hour of day", "Hour of day",
                "Mean active power (kW)", new XYSeriesCollection(s),
                PlotOrientation.VERTICAL, false, false, false);
        style(chart);
        save(chart, "daily_load_curve.png", 800, 450);
    }

    // --- 2. weekday vs weekend -------------------------------------------------
    private static void weekdayVsWeekend(List<Reading> rs) throws Exception {
        double[] wd = meanByHour(rs, Reading::activePowerKw, r -> !isWeekend(r));
        double[] we = meanByHour(rs, Reading::activePowerKw, EnergyCharts::isWeekend);
        XYSeries weekday = new XYSeries("Weekday");
        XYSeries weekend = new XYSeries("Weekend");
        for (int h = 0; h < 24; h++) {
            weekday.add(h, wd[h]);
            weekend.add(h, we[h]);
        }
        XYSeriesCollection ds = new XYSeriesCollection();
        ds.addSeries(weekday);
        ds.addSeries(weekend);
        JFreeChart chart = ChartFactory.createXYLineChart(
                "Weekday vs weekend demand", "Hour of day", "Mean active power (kW)",
                ds, PlotOrientation.VERTICAL, true, false, false);
        style(chart);
        save(chart, "weekday_vs_weekend.png", 800, 450);
    }

    // --- 3. monthly average (seasonality) -------------------------------------
    private static void monthlyTrend(List<Reading> rs) throws Exception {
        TimeSeries ts = new TimeSeries("Monthly mean");
        monthlyMeans(rs).forEach((ym, v) ->
                ts.add(new Month(ym.getMonthValue(), ym.getYear()), v));
        JFreeChart chart = ChartFactory.createTimeSeriesChart(
                "Monthly average demand (seasonality)", "Month", "Mean active power (kW)",
                new TimeSeriesCollection(ts), false, false, false);
        style(chart);
        save(chart, "monthly_trend.png", 900, 450);
    }

    // --- 4. hour x month heatmap ----------------------------------------------
    private static void hourMonthHeatmap(List<Reading> rs) throws Exception {
        double[][] sum = new double[12][24];
        int[][] cnt = new int[12][24];
        for (Reading r : rs) {
            ZonedDateTime z = z(r);
            sum[z.getMonthValue() - 1][z.getHour()] += r.activePowerKw();
            cnt[z.getMonthValue() - 1][z.getHour()]++;
        }
        double[][] xyz = new double[3][12 * 24];
        double min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
        int i = 0;
        for (int m = 0; m < 12; m++) {
            for (int h = 0; h < 24; h++) {
                double v = cnt[m][h] > 0 ? sum[m][h] / cnt[m][h] : 0;
                xyz[0][i] = m + 1;
                xyz[1][i] = h;
                xyz[2][i] = v;
                min = Math.min(min, v);
                max = Math.max(max, v);
                i++;
            }
        }
        DefaultXYZDataset ds = new DefaultXYZDataset();
        ds.addSeries("power", xyz);
        NumberAxis xAxis = new NumberAxis("Month");
        xAxis.setRange(0.5, 12.5);
        xAxis.setTickUnit(new NumberTickUnit(1));
        NumberAxis yAxis = new NumberAxis("Hour of day");
        yAxis.setRange(-0.5, 23.5);
        XYBlockRenderer renderer = new XYBlockRenderer();
        renderer.setBlockAnchor(RectangleAnchor.CENTER);
        renderer.setPaintScale(new SpectrumPaintScale(min, max));
        XYPlot plot = new XYPlot(ds, xAxis, yAxis, renderer);
        plot.setBackgroundPaint(Color.WHITE);
        JFreeChart chart = new JFreeChart("Mean active power (kW) by hour and month",
                JFreeChart.DEFAULT_TITLE_FONT, plot, false);
        chart.setBackgroundPaint(Color.WHITE);
        save(chart, "hour_month_heatmap.png", 850, 500);
    }

    // --- 5. sub-metering by hour (stacked) ------------------------------------
    private static void subMeteringByHour(List<Reading> rs) throws Exception {
        double[] kitchen = meanByHour(rs, Reading::subKitchenWh, r -> true);
        double[] laundry = meanByHour(rs, Reading::subLaundryWh, r -> true);
        double[] climate = meanByHour(rs, Reading::subClimateWh, r -> true);
        DefaultCategoryDataset ds = new DefaultCategoryDataset();
        for (int h = 0; h < 24; h++) {
            String col = String.valueOf(h);
            ds.addValue(kitchen[h], "Kitchen", col);
            ds.addValue(laundry[h], "Laundry", col);
            ds.addValue(climate[h], "Water-heater / AC", col);
        }
        JFreeChart chart = ChartFactory.createStackedBarChart(
                "Average sub-metered energy by hour of day", "Hour of day",
                "Mean energy per hour (Wh)", ds, PlotOrientation.VERTICAL, true, false, false);
        chart.getCategoryPlot().setBackgroundPaint(Color.WHITE);
        chart.setBackgroundPaint(Color.WHITE);
        save(chart, "submetering_by_hour.png", 900, 450);
    }

    // --- key figures for the article ------------------------------------------
    private static void printKeyFigures(List<Reading> rs) {
        double[] byHour = meanByHour(rs, Reading::activePowerKw, r -> true);
        int peak = argmax(byHour), trough = argmin(byHour);
        double[] wd = meanByHour(rs, Reading::activePowerKw, r -> !isWeekend(r));
        double[] we = meanByHour(rs, Reading::activePowerKw, EnergyCharts::isWeekend);
        Map<YearMonth, Double> monthly = monthlyMeans(rs);
        double winter = seasonMean(monthly, 12, 1, 2), summer = seasonMean(monthly, 6, 7, 8);
        double globalWh = 0, subWh = 0, kWh = 0, lWh = 0, cWh = 0;
        for (Reading r : rs) {
            globalWh += r.activePowerKw() * 1000;
            kWh += r.subKitchenWh();
            lWh += r.subLaundryWh();
            cWh += r.subClimateWh();
        }
        subWh = kWh + lWh + cWh;
        double metered = subWh / globalWh;

        System.out.println("\n--- key figures ---");
        System.out.printf("peak hour %d:00 = %.2f kW; trough hour %d:00 = %.2f kW%n",
                peak, byHour[peak], trough, byHour[trough]);
        System.out.printf("weekday peak %.2f kW @ %d:00; weekend peak %.2f kW @ %d:00%n",
                wd[argmax(wd)], argmax(wd), we[argmax(we)], argmax(we));
        System.out.printf("winter avg %.2f kW vs summer avg %.2f kW (%.2fx)%n",
                winter, summer, winter / summer);
        System.out.printf("sub-meters cover %.1f%% of total; 'other' = %.1f%%%n",
                metered * 100, (1 - metered) * 100);
        System.out.printf("sub totals (kWh): kitchen %.0f, laundry %.0f, climate %.0f%n",
                kWh / 1000, lWh / 1000, cWh / 1000);
    }

    // --- helpers --------------------------------------------------------------
    private interface ToDouble {
        double apply(Reading r);
    }

    private interface Filter {
        boolean test(Reading r);
    }

    private static double[] meanByHour(List<Reading> rs, ToDouble f) {
        return meanByHour(rs, f, r -> true);
    }

    private static double[] meanByHour(List<Reading> rs, ToDouble f, Filter keep) {
        double[] sum = new double[24];
        int[] cnt = new int[24];
        for (Reading r : rs) {
            if (!keep.test(r)) continue;
            int h = z(r).getHour();
            sum[h] += f.apply(r);
            cnt[h]++;
        }
        double[] mean = new double[24];
        for (int h = 0; h < 24; h++) mean[h] = cnt[h] > 0 ? sum[h] / cnt[h] : 0;
        return mean;
    }

    private static Map<YearMonth, Double> monthlyMeans(List<Reading> rs) {
        Map<YearMonth, double[]> acc = new TreeMap<>();
        for (Reading r : rs) {
            YearMonth ym = YearMonth.from(z(r));
            double[] a = acc.computeIfAbsent(ym, k -> new double[2]);
            a[0] += r.activePowerKw();
            a[1]++;
        }
        Map<YearMonth, Double> out = new TreeMap<>();
        acc.forEach((ym, a) -> out.put(ym, a[0] / a[1]));
        return out;
    }

    private static double seasonMean(Map<YearMonth, Double> monthly, int... months) {
        double sum = 0;
        int n = 0;
        for (Map.Entry<YearMonth, Double> e : monthly.entrySet()) {
            for (int m : months) {
                if (e.getKey().getMonthValue() == m) {
                    sum += e.getValue();
                    n++;
                }
            }
        }
        return sum / n;
    }

    private static ZonedDateTime z(Reading r) {
        return r.timestamp().atZone(ZoneOffset.UTC);
    }

    private static boolean isWeekend(Reading r) {
        DayOfWeek d = z(r).getDayOfWeek();
        return d == DayOfWeek.SATURDAY || d == DayOfWeek.SUNDAY;
    }

    private static int argmax(double[] a) {
        int best = 0;
        for (int i = 1; i < a.length; i++) if (a[i] > a[best]) best = i;
        return best;
    }

    private static int argmin(double[] a) {
        int best = 0;
        for (int i = 1; i < a.length; i++) if (a[i] < a[best]) best = i;
        return best;
    }

    private static void style(JFreeChart chart) {
        chart.setBackgroundPaint(Color.WHITE);
        XYPlot plot = chart.getXYPlot();
        plot.setBackgroundPaint(Color.WHITE);
        plot.setDomainGridlinePaint(Color.LIGHT_GRAY);
        plot.setRangeGridlinePaint(Color.LIGHT_GRAY);
    }

    private static void save(JFreeChart chart, String name, int w, int h) throws Exception {
        ChartUtils.saveChartAsPNG(new File(IMG.toFile(), name), chart, w, h);
        System.out.println("wrote images/" + name);
    }

    private static String env(String key) {
        String v = System.getenv(key);
        if (v == null || v.isBlank()) {
            throw new IllegalStateException("Missing required environment variable: " + key);
        }
        return v;
    }

    /** Blue (low) to red (high) heat colour scale for the heatmap blocks. */
    private static final class SpectrumPaintScale implements PaintScale {
        private final double lower, upper;

        SpectrumPaintScale(double lower, double upper) {
            this.lower = lower;
            this.upper = upper;
        }

        public double getLowerBound() {
            return lower;
        }

        public double getUpperBound() {
            return upper;
        }

        public Paint getPaint(double value) {
            double f = (value - lower) / (upper - lower);
            f = Math.max(0, Math.min(1, f));
            float hue = (float) (0.66 - 0.66 * f);
            return Color.getHSBColor(hue, 0.85f, (float) (0.35 + 0.6 * f));
        }
    }
}
