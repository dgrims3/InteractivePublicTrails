# Interactive Public Trails

An Android app that displays Minnesota state park trails on an interactive map, built with Jetpack Compose and Google Maps.

## Features

- Displays trail and road geometries from a GeoPackage dataset
- Tap any trail to see its name, length, and allowed activities
- Filter trails by activity type (hiking, biking, horseback riding, snowshoeing, etc.)
- Efficient spatial querying with R-tree indexing — only loads trails visible on screen

## Setup

1. Clone the repo
2. Get a [Google Maps API key](https://developers.google.com/maps/documentation/android-sdk/get-api-key)
3. Create a `secrets.properties` file in the project root:
   ```
   MAPS_API_KEY=YOUR_KEY_HERE
   ```
4. Build and run

## Data

Trail data is sourced from Minnesota state park GIS data stored in a GeoPackage file (`trans_state_park_trails_roads.gpkg`). Geometries are stored in EPSG:26915 (UTM Zone 15N) and reprojected to WGS84 for display.

## Tech Stack

- Kotlin + Jetpack Compose
- Google Maps Compose
- NGA GeoPackage Android library
