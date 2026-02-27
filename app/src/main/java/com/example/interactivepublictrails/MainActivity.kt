package com.example.interactivepublictrails

import android.Manifest
import android.content.DialogInterface
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import com.example.interactivepublictrails.domain.model.Trail
import com.example.interactivepublictrails.ui.theme.InteractivePublicTrailsTheme
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.withContext
import mil.nga.geopackage.BoundingBox
import mil.nga.geopackage.GeoPackage
import mil.nga.geopackage.GeoPackageFactory
import mil.nga.geopackage.GeoPackageManager
import mil.nga.geopackage.features.index.FeatureIndexManager
import mil.nga.geopackage.features.index.FeatureIndexType
import mil.nga.geopackage.features.user.FeatureDao
import mil.nga.proj.ProjectionFactory
import mil.nga.sf.GeometryType
import mil.nga.sf.LineString
import mil.nga.sf.MultiLineString
import mil.nga.sf.MultiPoint
import mil.nga.sf.MultiPolygon
import mil.nga.sf.Point
import mil.nga.sf.Polygon
import mil.nga.sf.proj.GeometryTransform
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import android.app.AlertDialog as PlatformAlertDialog

const val LOCATION_PERMISSION_REQUEST_CODE = 99

@OptIn(kotlinx.coroutines.FlowPreview::class)
class MainActivity : ComponentActivity() {

    companion object {
        val columnDisplayNames = mapOf(
            "trail_name" to "Trail Name",
            "prgm_prj" to "Program/Project",
            "alt_name" to "Alternate Name",
            "treadway" to "Treadway",
            "road_name" to "Road Name",
            "public_use" to "Public Use",
            "spur" to "Spur",
            "service_rd" to "Service Road",
            "use_hike" to "Hiking",
            "use_hiking" to "Hiking (Alt)",
            "use_selfgu" to "Self-Guided",
            "use_accpat" to "Accessible Path",
            "use_horse" to "Horseback Riding",
            "use_bike" to "Biking",
            "use_mntbik" to "Mountain Biking",
            "use_inline" to "Inline Skating",
            "use_wntrhi" to "Winter Hiking",
            "use_snosho" to "Snowshoeing",
            "use_sleddo" to "Sled Dog",
            "use_atvcl1" to "ATV Class 1",
            "use_atvcl2" to "ATV Class 2",
            "use_ohm" to "Off-Highway Motorcycle",
            "use_wcftm" to "Watercraft Motorized",
            "use_wcftnm" to "Watercraft Non-Motorized",
            "use_abando" to "Abandoned",
            "use_orv" to "Off-Road Vehicle",
            "other_com" to "Other Comments",
            "interp" to "Interpretive",
            "surfacetyp" to "Surface Type",
            "width" to "Width",
            "lengthmile" to "Length (Miles)",
            "Shape_Leng" to "Shape Length",
        )

        val useColumns = listOf(
            "use_hike", "use_hiking", "use_selfgu", "use_accpat", "use_horse",
            "use_bike", "use_mntbik", "use_inline", "use_wntrhi", "use_snosho",
            "use_sleddo", "use_atvcl1", "use_atvcl2", "use_ohm", "use_wcftm",
            "use_wcftnm", "use_abando", "use_orv",
        )
    }

    private lateinit var geoPackage: GeoPackage
    private lateinit var featureDao: FeatureDao
    private lateinit var indexManager: FeatureIndexManager

    private val toLatLng = GeometryTransform(
        ProjectionFactory.getProjection(26915),
        ProjectionFactory.getProjection(4326)
    )
    private val toUtm = GeometryTransform(
        ProjectionFactory.getProjection(4326),
        ProjectionFactory.getProjection(26915)
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val gpkgFileName = "trans_state_park_trails_roads"
        val gpkgFile = File(filesDir, "$gpkgFileName.gpkg")

        val manager: GeoPackageManager = GeoPackageFactory.getManager(this)

        if (!manager.databases().contains(gpkgFileName)) {
            copyGeoPackageToInternalStorage("$gpkgFileName.gpkg")
            manager.importGeoPackage(gpkgFile)
        }

        geoPackage = manager.open(gpkgFileName)
        val featureTable: String = geoPackage.featureTables[0]

        checkLocationPermission()

        featureDao = geoPackage.getFeatureDao(featureTable)
        indexManager = FeatureIndexManager(this, geoPackage, featureDao)
        indexManager.indexLocation = FeatureIndexType.GEOPACKAGE
        indexManager.index()

        // Center the map on the park (approx center of hardcoded bbox)
        val parkCenter = LatLng(44.359, -95.923)

        setContent {
            InteractivePublicTrailsTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val cameraPositionState = rememberCameraPositionState {
                        position = CameraPosition.fromLatLngZoom(parkCenter, 14f)
                    }

                    val rawTrails = remember { mutableStateListOf<Trail>() }
                    var selectedTrail by remember { mutableStateOf<Trail?>(null) }
                    var showFilterDialog by remember { mutableStateOf(false) }
                    var activeFilters by remember { mutableStateOf(setOf<String>()) }

                    val displayedTrails: List<Trail> = if (activeFilters.isEmpty()) {
                        rawTrails
                    } else {
                        val activeDisplayNames = activeFilters.mapNotNull { columnDisplayNames[it] }.toSet()
                        rawTrails.filter { trail -> trail.allowedUses.any { it in activeDisplayNames } }
                    }

                    LaunchedEffect(cameraPositionState) {
                        snapshotFlow { cameraPositionState.isMoving }
                            .debounce(300)
                            .collectLatest { isMoving ->
                                if (!isMoving) {
                                    if (cameraPositionState.position.zoom < 8f) {
                                        rawTrails.clear()
                                        return@collectLatest
                                    }
                                    val bounds = cameraPositionState.projection?.visibleRegion?.latLngBounds ?: return@collectLatest
                                    val results = withContext(Dispatchers.IO) {
                                        queryTrails(
                                            bounds.southwest.latitude,
                                            bounds.southwest.longitude,
                                            bounds.northeast.latitude,
                                            bounds.northeast.longitude
                                        )
                                    }
                                    rawTrails.clear()
                                    rawTrails.addAll(results)
                                }
                            }
                    }

                    Box(Modifier.fillMaxSize()) {
                        GoogleMap(
                            modifier = Modifier.fillMaxSize(),
                            cameraPositionState = cameraPositionState
                        ) {
                            for (trail in displayedTrails) {
                                Polyline(
                                    points = trail.points,
                                    color = Color.Red,
                                    width = 5f,
                                    clickable = true,
                                    onClick = { selectedTrail = trail }
                                )
                            }
                        }

                        FloatingActionButton(
                            onClick = { showFilterDialog = true },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(16.dp)
                        ) {
                            val label = if (activeFilters.isEmpty()) "Filter" else "Filter (${activeFilters.size})"
                            Text(label, modifier = Modifier.padding(horizontal = 8.dp))
                        }

                        if (showFilterDialog) {
                            AlertDialog(
                                onDismissRequest = { showFilterDialog = false },
                                title = { Text("Filter Trails by Activity") },
                                text = {
                                    Column(Modifier.verticalScroll(rememberScrollState())) {
                                        for (col in useColumns) {
                                            val displayName = columnDisplayNames[col] ?: col
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Checkbox(
                                                    checked = col in activeFilters,
                                                    onCheckedChange = { checked ->
                                                        activeFilters = if (checked) {
                                                            activeFilters + col
                                                        } else {
                                                            activeFilters - col
                                                        }
                                                    }
                                                )
                                                Text(displayName)
                                            }
                                        }
                                    }
                                },
                                confirmButton = {
                                    TextButton(onClick = { showFilterDialog = false }) {
                                        Text("Done")
                                    }
                                },
                                dismissButton = {
                                    TextButton(onClick = {
                                        activeFilters = emptySet()
                                        showFilterDialog = false
                                    }) {
                                        Text("Clear All")
                                    }
                                }
                            )
                        }

                        selectedTrail?.let { trail ->
                            AlertDialog(
                                onDismissRequest = { selectedTrail = null },
                                title = { Text(trail.name ?: "Unknown Trail") },
                                text = {
                                    Column(Modifier.verticalScroll(rememberScrollState())) {
                                        if (trail.lengthMiles != null) {
                                            Text(
                                                "Length: %.2f miles".format(trail.lengthMiles),
                                                modifier = Modifier.padding(bottom = 8.dp)
                                            )
                                        }
                                        if (trail.allowedUses.isNotEmpty()) {
                                            Text(
                                                "Allowed Uses:",
                                                style = MaterialTheme.typography.labelLarge,
                                                modifier = Modifier.padding(bottom = 4.dp)
                                            )
                                            for (use in trail.allowedUses) {
                                                Text("- $use")
                                            }
                                        }
                                    }
                                },
                                confirmButton = {
                                    TextButton(onClick = { selectedTrail = null }) {
                                        Text("Close")
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    private fun queryTrails(
        minLat: Double, minLng: Double,
        maxLat: Double, maxLng: Double
    ): List<Trail> {
        // Convert the map's lat/lng bounding box to UTM for the GeoPackage query
        val swUtm = toUtm.transform(Point(minLng, minLat))
        val neUtm = toUtm.transform(Point(maxLng, maxLat))
        val boundingBox = BoundingBox(swUtm.x, swUtm.y, neUtm.x, neUtm.y)

        val results = mutableListOf<Trail>()
        val indexResults = indexManager.query(boundingBox)
        try {
            for (featureRow in indexResults) {
                val geometryData = featureRow.geometry ?: continue
                if (geometryData.isEmpty) continue

                val name = featureRow.getValue("trail_name") as? String
                    ?: featureRow.getValue("road_name") as? String
                val lengthMiles = featureRow.getValue("lengthmile") as? Double

                val allowedUses = useColumns.mapNotNull { col ->
                    val value = featureRow.getValue(col)
                    val isTrue = when (value) {
                        is Number -> value.toLong() == 1L
                        else -> false
                    }
                    if (isTrue) columnDisplayNames[col] else null
                }

                val transformed = toLatLng.transform(geometryData.geometry)
                val polylines = mutableListOf<List<LatLng>>()

                when (transformed.geometryType) {
                    GeometryType.POINT -> {
                        val p = transformed as Point
                        polylines.add(listOf(LatLng(p.y, p.x)))
                    }
                    GeometryType.MULTIPOINT -> {
                        for (p in (transformed as MultiPoint).points) {
                            polylines.add(listOf(LatLng(p.y, p.x)))
                        }
                    }
                    GeometryType.LINESTRING -> {
                        polylines.add((transformed as LineString).points.map { LatLng(it.y, it.x) })
                    }
                    GeometryType.MULTILINESTRING -> {
                        for (ls in (transformed as MultiLineString).lineStrings) {
                            polylines.add(ls.points.map { LatLng(it.y, it.x) })
                        }
                    }
                    GeometryType.POLYGON -> {
                        for (ring in (transformed as Polygon).rings) {
                            polylines.add(ring.points.map { LatLng(it.y, it.x) })
                        }
                    }
                    GeometryType.MULTIPOLYGON -> {
                        for (polygon in (transformed as MultiPolygon).polygons) {
                            for (ring in polygon.rings) {
                                polylines.add(ring.points.map { LatLng(it.y, it.x) })
                            }
                        }
                    }
                    else -> {}
                }
                for (points in polylines) {
                    results.add(Trail(points, name, lengthMiles, allowedUses))
                }
            }
        } finally {
            indexResults.close()
        }
        return results
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::indexManager.isInitialized) indexManager.close()
        if (::geoPackage.isInitialized) geoPackage.close()
    }


    private fun copyGeoPackageToInternalStorage(fileName: String) {
        val inputStream: InputStream = assets.open(fileName)
        val outFile = File(filesDir, fileName)
        val outputStream = FileOutputStream(outFile)

        inputStream.use { input ->
            outputStream.use { output ->
                input.copyTo(output)
            }
        }
    }

    private fun checkLocationPermission() {
        if (ActivityCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED) {
            if (ActivityCompat.shouldShowRequestPermissionRationale(
                    this,
                    Manifest.permission.ACCESS_FINE_LOCATION
                )) {
                PlatformAlertDialog.Builder(this)
                    .setTitle("Location Permission Needed")
                    .setMessage("This app needs Location permission, please accept to use location functionality")
                    .setPositiveButton(
                        "OK"
                    ) { _: DialogInterface?, _: Int -> requestLocationPermission() }
                    .create()
                    .show()
            } else {
                requestLocationPermission()
            }
        }
    }

    private fun requestLocationPermission() {
        ActivityCompat.requestPermissions(
            this, arrayOf(Manifest.permission.ACCESS_FINE_LOCATION),
            LOCATION_PERMISSION_REQUEST_CODE
        )
    }
}

