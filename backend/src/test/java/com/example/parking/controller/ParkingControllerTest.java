package com.example.parking.controller;

import com.example.parking.domain.VehicleType;
import com.example.parking.dto.EntryRequest;
import com.example.parking.dto.ExitRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ParkingControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private String plate() {
        return "TEST-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    @Test
    void checkIn_returnsCreatedWithAssignedCompactSpot() throws Exception {
        String plate = plate();

        mockMvc.perform(post("/api/parking/entry")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new EntryRequest(plate, VehicleType.CAR))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.licensePlate").value(plate))
                .andExpect(jsonPath("$.vehicleType").value("CAR"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.spot.spotType").value("COMPACT"));
    }

    @Test
    void checkIn_duplicateVehicle_returnsConflict() throws Exception {
        String plate = plate();
        String body = objectMapper.writeValueAsString(new EntryRequest(plate, VehicleType.CAR));

        mockMvc.perform(post("/api/parking/entry")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/parking/entry")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void checkIn_blankLicensePlate_returnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/parking/entry")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"licensePlate\":\"\",\"vehicleType\":\"CAR\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void entryAndExit_freesSpotAndReturnsCompletedTicket() throws Exception {
        String plate = plate();

        mockMvc.perform(post("/api/parking/entry")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new EntryRequest(plate, VehicleType.CAR))))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/parking/exit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ExitRequest(plate))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.licensePlate").value(plate))
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.durationMinutes").exists());
    }

    @Test
    void checkOut_unknownVehicle_returnsNotFound() throws Exception {
        mockMvc.perform(post("/api/parking/exit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ExitRequest(plate()))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void availability_returnsSeededSpotCounts() throws Exception {
        mockMvc.perform(get("/api/parking/availability"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].floor").exists())
                .andExpect(jsonPath("$[0].spotType").exists())
                .andExpect(jsonPath("$[0].status").exists());
    }

    @Test
    void activeAndTicketEndpoints_reflectCheckedInVehicle() throws Exception {
        String plate = plate();

        String response = mockMvc.perform(post("/api/parking/entry")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new EntryRequest(plate, VehicleType.CAR))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        long ticketId = objectMapper.readTree(response).get("ticketId").asLong();

        mockMvc.perform(get("/api/parking/active"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.licensePlate == '" + plate + "')]").exists());

        mockMvc.perform(get("/api/parking/tickets/" + ticketId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.licensePlate").value(plate))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void getTicket_unknownId_returnsNotFound() throws Exception {
        mockMvc.perform(get("/api/parking/tickets/999999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }
}
