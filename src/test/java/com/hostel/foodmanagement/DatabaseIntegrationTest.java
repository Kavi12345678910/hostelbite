package com.hostel.foodmanagement;

import java.time.Clock;
import java.util.UUID;

import com.hostel.foodmanagement.entity.MealType;
import com.hostel.foodmanagement.repository.MealTypeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Transactional
class DatabaseIntegrationTest {
    @Autowired JdbcTemplate sql;
    @Autowired MealTypeRepository mealTypes;
    @Autowired Clock clock;

    @BeforeEach
    void requireTestDatabase() {
        assertThat(sql.queryForObject("SELECT DATABASE()", String.class))
                .isEqualTo("hostel_food_management_test");
    }

    @Test
    void loadsMealTypesAndUsesHostelTime() {
        assertThat(mealTypes.findAll()).extracting(MealType::getMealName)
                .contains("Breakfast", "Lunch", "Dinner");
        assertThat(clock.getZone().getId()).isEqualTo("Asia/Kolkata");
        assertThat(sql.queryForObject("SELECT @@session.time_zone", String.class)).isEqualTo("+05:30");
    }

    @Test
    void rejectsDuplicateMealSessions() {
        long type = mealTypes.findAll().getFirst().getMealTypeId();
        String insert = """
                INSERT INTO meal_sessions (meal_type_id,meal_date,start_time,end_time,
                    selection_deadline,qr_start_time,qr_end_time)
                VALUES (?,'2099-08-11','07:00','09:00','2099-08-10 21:00','07:00','09:00')
                """;
        sql.update(insert, type);
        assertThatThrownBy(() -> sql.update(insert, type)).isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void rejectsUnknownStudent() {
        assertThatThrownBy(() -> sql.update("""
                INSERT INTO complaints (student_id,category,subject,description)
                VALUES (-1,'Food','Test','Invalid student')
                """)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void preventsRepeatedScheduledEvent() {
        String key = UUID.randomUUID().toString();
        String insert = """
                INSERT INTO notifications (title,message,notification_type,event_key)
                VALUES ('Test','Reminder','MEAL',?)
                """;
        sql.update(insert, key);
        assertThatThrownBy(() -> sql.update(insert, key)).isInstanceOf(DuplicateKeyException.class);
    }
}
