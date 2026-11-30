package com.pingine.fleetpulse.service.trip;

import com.pingine.fleetpulse.domain.Trip;
import com.pingine.fleetpulse.persistence.mongo.TelemetryPoint;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Splits a stream of telemetry points into completed trips.
 * A trip starts on ignition=true and ends on the next ignition=false.
 * Input contains points for one vehicle; timestamps are interpreted as UTC.
 * Points are sorted without modifying the input. For duplicate timestamps,
 * the first point in input order wins. Idle points and an unfinished trip are ignored.
 * Distance includes the closing point; average speed is distance / elapsed hours,
 * including stops with ignition on.
 */
@Component
public class TripDetector {

    public List<Trip> detect(List<TelemetryPoint> points) {
        List<TelemetryPoint> ordered = new ArrayList<>(points);
        ordered.sort(Comparator.comparing(TelemetryPoint::getTs));

        List<Trip> trips = new ArrayList<>();
        List<Trip.TripPoint> route = new ArrayList<>();
        LocalDateTime previousTimestamp = null;
        String vehicleId = null;
        for (TelemetryPoint point : ordered) {
            if (point.getTs().equals(previousTimestamp)) {
                continue;
            }
            previousTimestamp = point.getTs();
            if (route.isEmpty()) {
                if (!point.isIgnition()) {
                    continue;
                }
                vehicleId = point.getVehicleId();
            }
            route.add(Trip.TripPoint.builder()
                    .ts(point.getTs().toInstant(ZoneOffset.UTC))
                    .lat(point.getLat())
                    .lon(point.getLon())
                    .speedKph(point.getSpeed())
                    .build());
            if (!point.isIgnition()) {
                trips.add(completedTrip(vehicleId, route));
                route.clear();
            }
        }
        return trips;
    }

    private Trip completedTrip(String vehicleId, List<Trip.TripPoint> route) {
        double distanceKm = 0;
        for (int i = 1; i < route.size(); i++) {
            Trip.TripPoint previous = route.get(i - 1);
            Trip.TripPoint current = route.get(i);
            distanceKm += GeoDistance.haversineKm(
                    previous.getLat(), previous.getLon(), current.getLat(), current.getLon());
        }
        Duration duration = Duration.between(route.get(0).getTs(), route.get(route.size() - 1).getTs());
        double hours = (duration.getSeconds() + duration.getNano() / 1_000_000_000.0) / 3600;
        return Trip.builder()
                .vehicleId(vehicleId)
                .startedAt(route.get(0).getTs())
                .endedAt(route.get(route.size() - 1).getTs())
                .distanceKm(distanceKm)
                .avgSpeedKph(distanceKm / hours)
                .points(List.copyOf(route))
                .build();
    }
}
