package com.hostel.foodmanagement.dto;

import jakarta.validation.constraints.*;

public final class DiningForms {
    private DiningForms() {}

    public record Complaint(@NotBlank String category, @NotBlank @Size(max=200) String subject,
                            @NotBlank @Size(max=3000) String description) {}

    public record Response(@NotNull Long revision, @NotBlank String status, Long assigned,
                           @NotBlank @Size(max=2000) String response) {}

    public record Review(@NotNull @Positive Long session, @NotNull @Min(1) @Max(5) Integer rating,
                         @Size(max=1500) String comments) {}
}
