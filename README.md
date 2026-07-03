# Charting Four Years of Home Electricity with GridDB and Java

Companion code for the blog post *What Four Years of a Home's Electricity Use Reveals*.
It reads the UCI *Individual Household Electric Power Consumption* dataset (resampled
hourly) from a GridDB TIME_SERIES container and renders five charts of four years of
demand with JFreeChart. GridDB is the datastore; the analysis and visuals are Java.

## What it does

| Class | What it does |
|-------|--------------|
| `LoadData`     | Create the `home_power_hourly` container and bulk-load `data/household_power_hourly.csv`. |
| `EnergyCharts` | Read the series back from GridDB, compute the aggregates (plus a TQL `TIME_AVG`), and write five charts to `images/`. |

## Prerequisites

- Java 17+
- Maven 3.8+
- A free [GridDB Cloud](https://www.griddb.net/) account (Web API)

## Setup

```bash
git clone https://github.com/radiantmind125/griddb-energy-java.git
cd griddb-energy-java
cp .env.example .env      # then fill in GRIDDB_WEBAPI_URL / GRIDDB_USER / GRIDDB_PASSWORD
```

## Run

```bash
bash run.sh LoadData      # load the CSV into GridDB (run once)
bash run.sh               # EnergyCharts: generate the charts into images/
```

On Windows use `.\run.ps1 LoadData` then `.\run.ps1`. Or call Maven directly once the
environment variables are set:

```bash
mvn -q compile exec:java -Dexec.mainClass=com.example.energy.LoadData
mvn -q compile exec:java   # EnergyCharts is the default main class
```

## Notes

- **Free tier uses the Web API.** Java's built-in `HttpClient` sends REST + JSON; no GridDB driver needed.
- **Timestamps** are stored as the meter's local clock time (marked UTC) so hour-of-day analysis stays meaningful.
- The committed `data/household_power_hourly.csv` was resampled from the raw ~2.08M-row UCI dataset; the blog post covers that ETL step.
- **Data**: [UCI Machine Learning Repository](https://archive.ics.uci.edu/dataset/235/individual+household+electric+power+consumption).
