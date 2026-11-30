package com.pingine.fleetpulse.service;

import com.pingine.fleetpulse.api.dto.TripResponse;
import com.pingine.fleetpulse.api.dto.VehicleResponse;
import com.pingine.fleetpulse.persistence.mongo.TelemetryPoint;
import com.pingine.fleetpulse.persistence.mongo.TelemetryRepository;
import com.pingine.fleetpulse.service.trip.TripDetector;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TripServiceImplTest {

    @Mock
    private TelemetryRepository telemetryRepository;
    @Mock
    private VehicleService vehicleService;

    private TripService service() {
        return new TripServiceImpl(telemetryRepository, new TripDetector(), vehicleService);
    }

    @Test
    void returnsLatestCompletedTripWithMetadataAndAllPointFields() {
        when(telemetryRepository.findByVehicleIdOrderByTsAscIdAsc("v1")).thenReturn(List.of(
                point(0, 0, true), point(1, 1, false),
                point(2, 2, true), point(3, 3, false),
                point(4, 4, true)
        ));
        VehicleResponse vehicle = VehicleResponse.builder().id("v1")
                .licensePlate("B-PG-1001").model("Mercedes Actros")
                .vin("TESTVIN0000000001").driverName("Driver One").build();
        when(vehicleService.getById("v1")).thenReturn(vehicle);

        TripResponse response = service().getLastTrip("v1");

        assertThat(response.getVehicle()).isEqualTo(vehicle);
        assertThat(response.getStartedAt()).isEqualTo(Instant.parse("2026-04-27T10:00:00Z"));
        assertThat(response.getEndedAt()).isEqualTo(Instant.parse("2026-04-27T11:00:00Z"));
        assertThat(response.getDistanceKm()).isCloseTo(111.194927, within(0.000001));
        assertThat(response.getAvgSpeedKph()).isCloseTo(111.194927, within(0.000001));
        assertThat(response.getPointCount()).isEqualTo(2);
        assertThat(response.getPoints()).containsExactly(
                TripResponse.PointDto.builder().ts(response.getStartedAt()).lat(0).lon(2).speedKph(40).build(),
                TripResponse.PointDto.builder().ts(response.getEndedAt()).lat(0).lon(3).speedKph(0).build()
        );
    }

    @Test
    void throwsNotFoundWhenTelemetryIsEmpty() {
        when(telemetryRepository.findByVehicleIdOrderByTsAscIdAsc("v1")).thenReturn(List.of());

        assertThatThrownBy(() -> service().getLastTrip("v1"))
                .isInstanceOf(TripNotFoundException.class)
                .hasMessage("Completed trip not found for vehicle: v1");
        verifyNoInteractions(vehicleService);
    }

    @Test
    void throwsNotFoundWhenOnlyAnUnfinishedTripExists() {
        when(telemetryRepository.findByVehicleIdOrderByTsAscIdAsc("v1"))
                .thenReturn(List.of(point(0, 0, true), point(1, 1, true)));

        assertThatThrownBy(() -> service().getLastTrip("v1"))
                .isInstanceOf(TripNotFoundException.class);
        verifyNoInteractions(vehicleService);
    }

    @Test
    void propagatesMissingVehicleEvenIfTelemetryExists() {
        when(telemetryRepository.findByVehicleIdOrderByTsAscIdAsc("v1"))
                .thenReturn(List.of(point(0, 0, true), point(1, 1, false)));
        when(vehicleService.getById("v1")).thenThrow(new VehicleNotFoundException("v1"));

        assertThatThrownBy(() -> service().getLastTrip("v1"))
                .isInstanceOf(VehicleNotFoundException.class);
    }

    private static TelemetryPoint point(int hourOffset, double lon, boolean ignition) {
        TelemetryPoint point = new TelemetryPoint();
        point.setVehicleId("v1");
        point.setTs(LocalDateTime.parse("2026-04-27T08:00:00").plusHours(hourOffset));
        point.setLat(0);
        point.setLon(lon);
        point.setSpeed(ignition ? 40 : 0);
        point.setIgnition(ignition);
        return point;
    }
}
