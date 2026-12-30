package com.hostel.foodmanagement.dto;

import jakarta.validation.constraints.*;

public record PersonForm(
        @NotBlank @Size(max=150) String fullName,
        @NotBlank @Email @Size(max=254) String email,
        @NotBlank @Pattern(regexp="\\+?[0-9]{7,15}") String phone,
        @NotBlank @Size(max=50) String code,
        @Size(max=100) String department, @Size(max=30) String year,
        @Size(max=100) String hostel, @Size(max=20) String room,
        @Size(max=100) String designation,
        @NotNull com.hostel.foodmanagement.entity.Account.Status status) {}
