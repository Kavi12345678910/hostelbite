package com.hostel.foodmanagement.repository;

import com.hostel.foodmanagement.entity.MealType;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MealTypeRepository extends JpaRepository<MealType, Long> {
}
