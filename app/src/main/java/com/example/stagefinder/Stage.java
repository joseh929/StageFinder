package com.example.stagefinder;

import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.Marker;

import java.util.List;

public class Stage {
    private final String name;
    private final List<String> routes;
    private final LatLng location;
    private Marker marker;

    public Stage(String name, List<String> routes, LatLng location) {
        this.name = name;
        this.routes = routes;
        this.location = location;
    }

    public String getName() {
        return name;
    }

    public List<String> getRoutes() {
        return routes;
    }

    public LatLng getLocation() {
        return location;
    }

    public String getRoutesLabel() {
        StringBuilder builder = new StringBuilder("Routes: ");
        for (int i = 0; i < routes.size(); i++) {
            builder.append(routes.get(i));
            if (i < routes.size() - 1) {
                builder.append(", ");
            }
        }
        return builder.toString();
    }

    public Marker getMarker() {
        return marker;
    }

    public void setMarker(Marker marker) {
        this.marker = marker;
    }
}
