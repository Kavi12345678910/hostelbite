package com.hostel.foodmanagement.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "meal_types")
public class MealType {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long mealTypeId;

    @Column(nullable = false, unique = true, length = 50)
    private String mealName;

    protected MealType() {}

    public Long getMealTypeId() {
        return mealTypeId;
    }

    public String getMealName() {
        return mealName;
    }
}
