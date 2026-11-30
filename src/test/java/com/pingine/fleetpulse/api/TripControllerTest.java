package com.pingine.fleetpulse.api;

import com.pingine.fleetpulse.api.dto.TripResponse;
import com.pingine.fleetpulse.api.dto.VehicleResponse;
import com.pingine.fleetpulse.service.TripNotFoundException;
import com.pingine.fleetpulse.service.TripService;
import com.pingine.fleetpulse.service.VehicleNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TripController.class)
class TripControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockBean
    private TripService tripService;

    @Test
    void returnsTripAsJson() throws Exception {
        Instant start = Instant.parse("2026-04-27T08:00:00Z");
        Instant end = Instant.parse("2026-04-27T09:00:00Z");
        when(tripService.getLastTrip("v1")).thenReturn(TripResponse.builder()
                .vehicle(VehicleResponse.builder().id("v1").licensePlate("B-PG-1001")
                        .model("Mercedes Actros").vin("TESTVIN0000000001").driverName("Driver One").build())
                .startedAt(start).endedAt(end).distanceKm(12.5).avgSpeedKph(12.5).pointCount(2)
                .points(List.of(
                        TripResponse.PointDto.builder().ts(start).lat(52.52).lon(13.4).speedKph(30).build(),
                        TripResponse.PointDto.builder().ts(end).lat(52.6).lon(13.5).speedKph(0).build()))
                .build());

        mvc.perform(get("/api/v1/vehicles/v1/last-trip"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json("{"
                        + "\"vehicle\":{\"id\":\"v1\",\"licensePlate\":\"B-PG-1001\","
                        + "\"model\":\"Mercedes Actros\",\"vin\":\"TESTVIN0000000001\",\"driverName\":\"Driver One\"},"
                        + "\"startedAt\":\"2026-04-27T08:00:00Z\",\"endedAt\":\"2026-04-27T09:00:00Z\","
                        + "\"distanceKm\":12.5,\"avgSpeedKph\":12.5,\"pointCount\":2,\"points\":["
                        + "{\"ts\":\"2026-04-27T08:00:00Z\",\"lat\":52.52,\"lon\":13.4,\"speedKph\":30},"
                        + "{\"ts\":\"2026-04-27T09:00:00Z\",\"lat\":52.6,\"lon\":13.5,\"speedKph\":0}]}", true));
    }

    @Test
    void returns404WhenNoCompletedTripExists() throws Exception {
        when(tripService.getLastTrip("v1")).thenThrow(new TripNotFoundException("v1"));

        mvc.perform(get("/api/v1/vehicles/v1/last-trip"))
                .andExpect(status().isNotFound())
                .andExpect(content().json("{\"error\":\"Completed trip not found for vehicle: v1\"}", true));
    }

    @Test
    void returns404WhenVehicleDoesNotExist() throws Exception {
        when(tripService.getLastTrip("missing")).thenThrow(new VehicleNotFoundException("missing"));

        mvc.perform(get("/api/v1/vehicles/missing/last-trip"))
                .andExpect(status().isNotFound())
                .andExpect(content().json("{\"error\":\"Vehicle not found: missing\"}", true));
    }
}
