package com.pingine.fleetpulse.service.trip;

import com.pingine.fleetpulse.domain.Trip;
import com.pingine.fleetpulse.persistence.mongo.TelemetryPoint;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class TripDetectorTest {

    private final TripDetector detector = new TripDetector();

    @Test
    void detectsSingleTripFromIgnitionOnToOff() {
        LocalDateTime t0 = LocalDateTime.parse("2026-04-27T08:00:00");
        List<TelemetryPoint> points = List.of(
                point("v1", t0,                 52.5200, 13.4050,  0.0, true),
                point("v1", t0.plusMinutes(5),  52.5300, 13.4200, 45.0, true),
                point("v1", t0.plusMinutes(10), 52.5450, 13.4400, 62.0, true),
                point("v1", t0.plusMinutes(20), 52.5600, 13.4700, 58.0, true),
                point("v1", t0.plusMinutes(30), 52.5700, 13.5000,  0.0, false)
        );

        List<Trip> trips = detector.detect(points);

        assertThat(trips).hasSize(1);
        Trip trip = trips.get(0);
        assertThat(trip.getVehicleId()).isEqualTo("v1");
        assertThat(trip.getPoints()).hasSize(5);
        assertThat(trip.getDistanceKm()).isGreaterThan(0.0);
        assertThat(trip.getAvgSpeedKph()).isGreaterThan(0.0);
    }

    @Test
    void handlesDuplicateTimestamps() {
        LocalDateTime t0 = LocalDateTime.parse("2026-04-27T08:00:00");
        List<TelemetryPoint> points = List.of(
                point("v1", t0,                 52.5200, 13.4050,  0.0, true),
                point("v1", t0.plusMinutes(5),  52.5300, 13.4200, 45.0, true),
                point("v1", t0.plusMinutes(5),  52.5300, 13.4200, 45.0, true),
                point("v1", t0.plusMinutes(10), 52.5450, 13.4400, 62.0, true),
                point("v1", t0.plusMinutes(20), 52.5700, 13.5000,  0.0, false)
        );

        List<Trip> trips = detector.detect(points);

        assertThat(trips).hasSize(1);
        Trip trip = trips.get(0);
        assertThat(trip.getPoints()).hasSize(4);
    }

    @Test
    void ignoresIdlePointsAndUnfinishedTrips() {
        LocalDateTime t0 = LocalDateTime.parse("2026-04-27T08:00:00");
        assertThat(detector.detect(List.of())).isEmpty();
        assertThat(detector.detect(List.of(
                point("v1", t0, 0, 0, 0, false),
                point("v1", t0.plusMinutes(1), 0, 0, 0, false)
        ))).isEmpty();
        assertThat(detector.detect(List.of(
                point("v1", t0, 0, 0, 0, false),
                point("v1", t0.plusMinutes(1), 0, 0, 0, true),
                point("v1", t0.plusMinutes(2), 0, 1, 50, true)
        ))).isEmpty();
    }

    @Test
    void sortsWithoutMutatingInputAndKeepsCompletedTripsIndependent() {
        LocalDateTime t0 = LocalDateTime.parse("2026-04-27T08:00:00");
        TelemetryPoint start = point("v1", t0, 0, 0, 0, true);
        TelemetryPoint end = point("v1", t0.plusMinutes(10), 0, 1, 0, false);
        TelemetryPoint secondStart = point("v1", t0.plusHours(1), 0, 2, 0, true);
        TelemetryPoint secondEnd = point("v1", t0.plusHours(2), 0, 3, 0, false);
        TelemetryPoint openStart = point("v1", t0.plusHours(3), 0, 4, 0, true);
        List<TelemetryPoint> points = List.of(secondEnd, end, openStart, start, secondStart);

        List<Trip> trips = detector.detect(points);

        assertThat(points).containsExactly(secondEnd, end, openStart, start, secondStart);
        assertThat(trips).hasSize(2);
        assertThat(trips.get(0).getStartedAt()).isEqualTo(t0.toInstant(ZoneOffset.UTC));
        assertThat(trips.get(0).getEndedAt()).isEqualTo(end.getTs().toInstant(ZoneOffset.UTC));
        assertThat(trips.get(0).getPoints()).extracting(Trip.TripPoint::getLon).containsExactly(0.0, 1.0);
        assertThat(trips.get(1).getPoints()).extracting(Trip.TripPoint::getLon).containsExactly(2.0, 3.0);
    }

    @Test
    void calculatesDistanceAlongRouteAndAverageSpeedOverElapsedTime() {
        LocalDateTime t0 = LocalDateTime.parse("2026-04-27T08:00:00");
        List<Trip> trips = detector.detect(List.of(
                point("v1", t0, 0, 0, 0, true),
                point("v1", t0.plusMinutes(15), 0, 1, 90, true),
                point("v1", t0.plusMinutes(30), 0, 0, 0, false)
        ));

        Trip trip = trips.get(0);
        // Two one-degree legs along the equator, not the zero-length start/end chord.
        assertThat(trip.getDistanceKm()).isCloseTo(222.389853, within(0.000001));
        assertThat(trip.getAvgSpeedKph()).isCloseTo(444.779707, within(0.000001));
        assertThat(trip.getPoints().get(1).getSpeedKph()).isEqualTo(90);
        assertThat(trip.getPoints().get(1).getTs()).isEqualTo(t0.plusMinutes(15).toInstant(ZoneOffset.UTC));
    }

    @Test
    void stationaryTripHasZeroDistanceAndSpeed() {
        LocalDateTime t0 = LocalDateTime.parse("2026-04-27T08:00:00");
        Trip trip = detector.detect(List.of(
                point("v1", t0, 52.52, 13.4, 0, true),
                point("v1", t0.plusSeconds(1), 52.52, 13.4, 0, false)
        )).get(0);

        assertThat(trip.getPoints()).hasSize(2);
        assertThat(trip.getDistanceKm()).isZero();
        assertThat(trip.getAvgSpeedKph()).isZero();
    }

    @Test
    void duplicateTimestampKeepsFirstPointWithoutAddingDistanceOrEndingTrip() {
        LocalDateTime t0 = LocalDateTime.parse("2026-04-27T08:00:00");
        Trip trip = detector.detect(List.of(
                point("v1", t0, 0, 0, 0, true),
                point("v1", t0, 0, 50, 0, false),
                point("v1", t0.plusHours(1), 0, 1, 0, false)
        )).get(0);

        assertThat(trip.getPoints()).hasSize(2);
        assertThat(trip.getDistanceKm()).isCloseTo(111.194927, within(0.000001));
        assertThat(trip.getEndedAt()).isEqualTo(t0.plusHours(1).toInstant(ZoneOffset.UTC));
    }

    private static TelemetryPoint point(String vehicleId, LocalDateTime ts,
                                        double lat, double lon, double speed, boolean ignition) {
        TelemetryPoint p = new TelemetryPoint();
        p.setVehicleId(vehicleId);
        p.setTs(ts);
        p.setLat(lat);
        p.setLon(lon);
        p.setSpeed(speed);
        p.setIgnition(ignition);
        return p;
    }
}
