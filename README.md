# TFP2 - The Final Project - Vaadin Integration and Final Submission

HillPark helps a University of Arkansas student pick where to park for each class day, based on their schedule and permit.

## Running it

1. Open the `TFP2` folder in IntelliJ IDEA (the repo root is not a Gradle project).
2. Use JDK 21.
3. Run `edu.uark.hillpark.Application`.
4. The app opens at http://localhost:8080.

The screenshot reader and the home address lookup need an internet connection. Everything else runs offline once the project has built once.

## Data sources

- Parking counts and lot sizes in `Parking_Data_for_INEG_Optimization.xlsx` come from UA Transit & Parking, shared with our team for this class (internal, not public).
- Parking lots and campus buildings (`lots.json`, `buildings.csv`) come from the University of Arkansas campus map, https://campusmaps.uark.edu
- The base map and walking paths (`campus_base.json`) come from OpenStreetMap, https://www.openstreetmap.org (© OpenStreetMap contributors, ODbL).
- Bus routes and times (`gtfs/`) come from the Razorback Transit public GTFS feed, https://parking.uark.edu/transit/routes-and-schedules.php
- Road speeds (`tomtom_flow.csv`) come from the TomTom Traffic Flow API, https://developer.tomtom.com, logged every 30 minutes from Sep 28 to Oct 13, 2026.
- Peak lot use estimates (`lot_peak_use.csv`) come from the INEG 26103 parking project model.
- Home addresses are looked up with Nominatim, https://nominatim.org

All data files are in `src/main/resources/data`. They are kept in the repo because the app loads them when it starts and will not run without them.
