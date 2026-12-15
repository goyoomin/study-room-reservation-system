package com.studyroom.common.config;

public record BookingPolicy(String timezone, String businessOpen, String businessClose,
                            int slotMinutes, int minReservationMinutes,
                            int maxReservationMinutes, int bookingWindowDays) {}
