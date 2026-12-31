package com.hostel.foodmanagement.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;

public record FoodEntry(@NotNull @Positive Long session, @NotNull LocalDate date,
                        @NotNull @PositiveOrZero Long revision,
                        @NotNull @PositiveOrZero @Digits(integer=7,fraction=3) BigDecimal prepared,
                        @NotNull @PositiveOrZero @Digits(integer=7,fraction=3) BigDecimal distributed,
                        @Size(max=500) String remarks) {}
