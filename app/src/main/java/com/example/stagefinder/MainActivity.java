package com.example.stagefinder;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.OnMapReadyCallback;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.BitmapDescriptorFactory;
import com.google.android.gms.maps.model.Circle;
import com.google.android.gms.maps.model.CircleOptions;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.Marker;
import com.google.android.gms.maps.model.MarkerOptions;
import com.google.android.gms.maps.model.Polyline;
import com.google.android.gms.maps.model.PolylineOptions;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends FragmentActivity implements OnMapReadyCallback {

    // Dedan Kimathi University of Technology main campus (Nyeri), used as the default camera position.
    private static final LatLng CAMPUS_CENTER = new LatLng(-0.3965882581107222, 36.96117818406931);

    private GoogleMap map;
    private TextView statusText;
    private TextView nearestText;
    private EditText searchInput;
    private Button searchButton;
    private Button mapTypeButton;

    private FusedLocationProviderClient fusedClient;
    private final ExecutorService geocodeExecutor = Executors.newSingleThreadExecutor();

    private final List<Stage> stages = new ArrayList<>();
    private Marker searchMarker;
    private Circle accuracyCircle;
    private Polyline nearestLine;
    private Stage currentNearest;
    private int mapTypeIndex = 0;
    private boolean locationPermissionGranted = false;

    private final ActivityResultLauncher<String[]> locationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(),
                    result -> {
                        boolean fine = Boolean.TRUE.equals(
                                result.get(Manifest.permission.ACCESS_FINE_LOCATION));
                        boolean coarse = Boolean.TRUE.equals(
                                result.get(Manifest.permission.ACCESS_COARSE_LOCATION));
                        if (fine || coarse) {
                            locationPermissionGranted = true;
                            enableLocationFeatures(fine);
                        } else {
                            locationPermissionGranted = false;
                            statusText.setText("Location permission denied. Showing stages only; "
                                    + "nearest-stage feature is off.");
                            nearestText.setText("Nearest stage: unavailable without location permission");
                        }
                    });

    private final LocationCallback locationCallback = new LocationCallback() {
        @Override
        public void onLocationResult(@NonNull LocationResult result) {
            Location location = result.getLastLocation();
            if (location != null) {
                updateNearestStage(location);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        statusText = findViewById(R.id.statusText);
        nearestText = findViewById(R.id.nearestText);
        searchInput = findViewById(R.id.searchInput);
        searchButton = findViewById(R.id.searchButton);
        mapTypeButton = findViewById(R.id.mapTypeButton);

        fusedClient = LocationServices.getFusedLocationProviderClient(this);
        buildStages();

        mapTypeButton.setOnClickListener(v -> cycleMapType());
        searchButton.setOnClickListener(v -> searchPlace());

        SupportMapFragment mapFragment = (SupportMapFragment)
                getSupportFragmentManager().findFragmentById(R.id.map);
        if (mapFragment != null) {
            mapFragment.getMapAsync(this);
        }
    }

    @Override
    public void onMapReady(@NonNull GoogleMap googleMap) {
        map = googleMap;
        map.getUiSettings().setZoomControlsEnabled(true);
        map.getUiSettings().setCompassEnabled(true);
        // Leave room for the bottom info panel.
        map.setPadding(0, 0, 0, 260);

        addStageMarkers();
        map.moveCamera(CameraUpdateFactory.newLatLngZoom(CAMPUS_CENTER, 15f));

        // Request both fine and coarse so the user can choose approximate or precise location.
        locationPermissionLauncher.launch(new String[]{
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        startLocationUpdates();
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Stop updates when the screen is not visible to avoid draining the battery.
        fusedClient.removeLocationUpdates(locationCallback);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        geocodeExecutor.shutdownNow();
    }

    private void buildStages() {
        // Coordinates collected around Dedan Kimathi University of Technology (Nyeri).
        stages.add(new Stage("DeKUT Main Gate",
                Arrays.asList("Nyeri Town", "King'ong'o", "Mweiga", "Kamakwa"),
                new LatLng(-0.3965882581107222, 36.96117818406931)));
        stages.add(new Stage("Bomas Stage",
                Arrays.asList("Nyeri Town", "King'ong'o", "DeKUT"),
                new LatLng(-0.3927424, 36.9633868)));
        stages.add(new Stage("King'ong'o Stage",
                Arrays.asList("Nyeri Town", "DeKUT", "Kamakwa"),
                new LatLng(-0.4155517, 36.9546803)));
        stages.add(new Stage("Nyeri Town Main Stage",
                Arrays.asList("Nairobi", "Karatina", "Nanyuki", "King'ong'o"),
                new LatLng(-0.4249492, 36.9548213)));
        stages.add(new Stage("Katikati (Kimathi Way) Stage",
                Arrays.asList("DeKUT", "King'ong'o", "Mweiga", "Embassy"),
                new LatLng(-0.4220080, 36.9518400)));
    }

    private void addStageMarkers() {
        for (Stage stage : stages) {
            Marker marker = map.addMarker(new MarkerOptions()
                    .position(stage.getLocation())
                    .title(stage.getName())
                    .snippet(stage.getRoutesLabel())
                    .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_RED)));
            stage.setMarker(marker);
        }
    }

    private boolean hasLocationPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressLint("MissingPermission")
    private void enableLocationFeatures(boolean precise) {
        if (map == null || !hasLocationPermission()) {
            return;
        }
        map.setMyLocationEnabled(true);
        statusText.setText(precise ? "Precise location enabled. Finding nearest stage..."
                : "Approximate location enabled. Finding nearest stage...");

        // Get one quick fix so the UI responds immediately, then rely on live updates.
        fusedClient.getLastLocation().addOnSuccessListener(location -> {
            if (location != null) {
                updateNearestStage(location);
            }
        });

        startLocationUpdates();
    }

    @SuppressLint("MissingPermission")
    private void startLocationUpdates() {
        if (!hasLocationPermission() || fusedClient == null) {
            return;
        }
        LocationRequest request = new LocationRequest.Builder(
                Priority.PRIORITY_HIGH_ACCURACY, 10_000L)
                .setMinUpdateIntervalMillis(5_000L)
                .build();
        fusedClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper());
    }

    private void updateNearestStage(@NonNull Location location) {
        if (map == null || stages.isEmpty()) {
            return;
        }

        LatLng here = new LatLng(location.getLatitude(), location.getLongitude());
        drawAccuracyCircle(here, location.getAccuracy());

        Stage nearest = null;
        float nearestDistance = Float.MAX_VALUE;
        for (Stage stage : stages) {
            float[] result = new float[1];
            Location.distanceBetween(
                    here.latitude, here.longitude,
                    stage.getLocation().latitude, stage.getLocation().longitude,
                    result);
            if (result[0] < nearestDistance) {
                nearestDistance = result[0];
                nearest = stage;
            }
        }

        if (nearest == null) {
            return;
        }

        // Reset the previous nearest marker back to red before highlighting the new one.
        if (currentNearest != null && currentNearest.getMarker() != null
                && currentNearest != nearest) {
            currentNearest.getMarker().setIcon(
                    BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_RED));
        }
        if (nearest.getMarker() != null) {
            nearest.getMarker().setIcon(
                    BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN));
        }
        currentNearest = nearest;

        drawNearestLine(here, nearest.getLocation());
        statusText.setText(String.format(Locale.getDefault(),
                "You are here (accurate to about %.0f m)", location.getAccuracy()));
        nearestText.setText(String.format(Locale.getDefault(),
                "Nearest stage: %s, %.0f m away", nearest.getName(), nearestDistance));
    }

    private void drawAccuracyCircle(LatLng center, float accuracyMeters) {
        if (accuracyCircle != null) {
            accuracyCircle.remove();
        }
        accuracyCircle = map.addCircle(new CircleOptions()
                .center(center)
                .radius(Math.max(accuracyMeters, 20))
                .strokeColor(Color.BLUE)
                .strokeWidth(2f)
                .fillColor(0x220000FF));
    }

    private void drawNearestLine(LatLng from, LatLng to) {
        if (nearestLine != null) {
            nearestLine.remove();
        }
        nearestLine = map.addPolyline(new PolylineOptions()
                .add(from, to)
                .width(8f)
                .color(Color.parseColor("#2E7D32")));
    }

    private void searchPlace() {
        String query = searchInput.getText().toString().trim();
        if (query.isEmpty()) {
            Toast.makeText(this, "Type a place name to search", Toast.LENGTH_SHORT).show();
            return;
        }

        statusText.setText("Searching for \"" + query + "\"...");
        Geocoder geocoder = new Geocoder(this, Locale.getDefault());

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            geocoder.getFromLocationName(query, 1, addresses ->
                    runOnUiThread(() -> showSearchResult(query, addresses)));
        } else {
            // Geocoder network calls must not run on the main thread.
            geocodeExecutor.execute(() -> {
                List<Address> addresses = searchByNameLegacy(geocoder, query);
                runOnUiThread(() -> showSearchResult(query, addresses));
            });
        }
    }

    @SuppressWarnings("deprecation")
    private List<Address> searchByNameLegacy(Geocoder geocoder, String query) {
        try {
            return geocoder.getFromLocationName(query, 1);
        } catch (IOException e) {
            return null;
        }
    }

    private void showSearchResult(String query, List<Address> addresses) {
        if (addresses == null || addresses.isEmpty()) {
            statusText.setText("Place not found");
            Toast.makeText(this, "Place not found", Toast.LENGTH_SHORT).show();
            return;
        }

        Address address = addresses.get(0);
        LatLng found = new LatLng(address.getLatitude(), address.getLongitude());
        String label = address.getAddressLine(0) != null ? address.getAddressLine(0) : query;

        if (searchMarker != null) {
            searchMarker.remove();
        }
        searchMarker = map.addMarker(new MarkerOptions()
                .position(found)
                .title(label)
                .snippet("Search result")
                .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_VIOLET)));
        if (searchMarker != null) {
            searchMarker.showInfoWindow();
        }

        map.animateCamera(CameraUpdateFactory.newLatLngZoom(found, 16f));
        statusText.setText("Found: " + label);
    }

    private void cycleMapType() {
        if (map == null) {
            return;
        }
        mapTypeIndex = (mapTypeIndex + 1) % 4;
        String label;
        switch (mapTypeIndex) {
            case 1:
                map.setMapType(GoogleMap.MAP_TYPE_SATELLITE);
                label = "Satellite";
                break;
            case 2:
                map.setMapType(GoogleMap.MAP_TYPE_HYBRID);
                label = "Hybrid";
                break;
            case 3:
                map.setMapType(GoogleMap.MAP_TYPE_TERRAIN);
                label = "Terrain";
                break;
            default:
                map.setMapType(GoogleMap.MAP_TYPE_NORMAL);
                label = "Normal";
                break;
        }
        mapTypeButton.setText("Map: " + label);
    }
}
