package com.hostel.foodmanagement.dto;

import java.time.LocalDate;
import java.util.List;

// Parallel form fields describe only the open meals displayed for one date.
public record SelectionForm(LocalDate date, List<Long> session, List<String> original, List<String> decision) {}
