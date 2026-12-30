package com.hostel.foodmanagement;

import com.hostel.foodmanagement.dto.SelectionForm;
import com.hostel.foodmanagement.entity.Account;
import com.hostel.foodmanagement.repository.*;
import com.hostel.foodmanagement.service.MealService;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class MealWorkflowTest {
    @Autowired JdbcTemplate db;
    @Autowired MealRepository meals;
    @Autowired MenuRepository menus;
    @Autowired AccountRepository accounts;
    @Autowired PasswordEncoder encoder;
    @Autowired MockMvc mvc;
    @Autowired Clock clock;
    private final LocalDate date=LocalDate.of(2092,1,5);
    private long first,second,session;
    private String password;

    private long account(String name,Account.Role role,String hash) {
        long id=accounts.saveAndFlush(new Account(name,name+"@example.test",hash,role)).getUserId();
        if (role==Account.Role.STUDENT) {
            db.update("""
                INSERT INTO students(user_id,roll_number,department,academic_year,hostel_name,room_number)
                VALUES (?,?,'MCA','2092','North','1')
                """,id,name);
        }
        return id;
    }

    @BeforeEach
    void setup() {
        assertThat(db.queryForObject("SELECT DATABASE()",String.class)).isEqualTo("hostel_food_management_test");
        password=UUID.randomUUID().toString();
        String hash=encoder.encode(password);
        first=account("Asha",Account.Role.STUDENT,hash);
        second=account("Arun",Account.Role.STUDENT,hash);
        long admin=account("Owner",Account.Role.ADMIN,hash);
        db.update("""
            INSERT INTO meal_sessions(meal_type_id,meal_date,start_time,end_time,selection_deadline,qr_start_time,qr_end_time)
            SELECT meal_type_id,?,'08:00','09:00',?,'08:00','09:00' FROM meal_types WHERE meal_name='Breakfast'
            """,date,date.atTime(7,0));
        session=db.queryForObject("SELECT session_id FROM meal_sessions WHERE meal_date=?",Long.class,date);
        db.update("""
            INSERT INTO food_menus(session_id,food_items,publication_status,published_by,published_at)
            VALUES (?,JSON_ARRAY('Pongal'),'PUBLISHED',?,NOW())
            """,session,admin);
    }

    private MealService at(String time) {
        var instant=date.atTime(LocalTime.parse(time)).atZone(clock.getZone()).toInstant();
        return new MealService(meals,menus,Clock.fixed(instant,clock.getZone()));
    }

    private SelectionForm choice(String before,String after) {
        return new SelectionForm(date,List.of(session),List.of(before),List.of(after));
    }

    @Test
    void deadlineIsExclusiveAndEnforcedOnEdits() {
        assertThat(at("06:59:59").save(first,choice("NONE","SELECTED"))).isOne();
        assertThatThrownBy(()->at("07:00").save(first,choice("SELECTED","SKIPPED"))).hasMessageContaining("deadline");
        assertThatThrownBy(()->at("07:01").save(second,choice("NONE","SELECTED"))).hasMessageContaining("deadline");
        assertThat(meals.decisions(meals.studentId(first),date)).containsEntry(session,"SELECTED");
    }

    @Test
    void retriesDoNotDuplicateAndDemandTracksChanges() {
        var service=at("06:00");
        var request=choice("NONE","SELECTED");
        assertThat(service.save(first,request)).isOne();
        assertThat(service.save(first,request)).isZero();
        assertThat(meals.roster(date,null)).extracting(r->r.get("choice")).containsExactlyInAnyOrder("SELECTED","NOT_SELECTED");
        assertThat(service.save(first,choice("SELECTED","SKIPPED"))).isOne();
        assertThatThrownBy(()->service.save(first,request)).hasMessageContaining("Another tab");
        assertThat(service.roster(date,null,false,"","").get("portions")).isEqualTo(Map.of("Breakfast",0));
        assertThat(service.roster(date,null,false,"","").get("totals")).isEqualTo(Map.of("SKIPPED",1,"NOT_SELECTED",1));
    }

    @Test
    void blocksUnavailableMenusAndDuplicateFields() {
        var service=at("06:00");
        var duplicate=new SelectionForm(date,List.of(session,session),List.of("NONE","NONE"),List.of("SKIPPED","SELECTED"));
        assertThatThrownBy(()->service.save(first,duplicate)).hasMessageContaining("Duplicate");
        for (String state:List.of("DISABLED","CANCELLED","ACTIVE","CLOSED")) {
            db.update("UPDATE meal_sessions SET session_status=? WHERE session_id=?",state,session);
            assertThatThrownBy(()->service.save(first,choice("NONE","SELECTED"))).hasMessageContaining("available");
        }
        db.update("UPDATE meal_sessions SET session_status='SCHEDULED' WHERE session_id=?",session);
        db.update("UPDATE food_menus SET publication_status='DRAFT' WHERE session_id=?",session);
        assertThatThrownBy(()->service.save(first,choice("NONE","SELECTED"))).hasMessageContaining("available");
        assertThat(meals.decisions(meals.studentId(first),date)).isEmpty();
    }

    @Test
    void closureMarksOnlyUncollectedSelectedAndIsIdempotent() {
        at("06:00").save(first,choice("NONE","SELECTED"));
        at("06:00").save(second,choice("NONE","SKIPPED"));
        at("08:00").processSessions();
        assertThat(db.queryForObject("SELECT session_status FROM meal_sessions WHERE session_id=?",String.class,session)).isEqualTo("ACTIVE");
        assertThat(at("08:30").roster(date,null,true,"","").get("totals")).isEqualTo(Map.of("PENDING",1));
        at("09:00").processSessions();
        at("09:01").processSessions();
        assertThat(db.queryForObject("SELECT session_status FROM meal_sessions WHERE session_id=?",String.class,session)).isEqualTo("CLOSED");
        assertThat(db.queryForObject("SELECT collection_status FROM meal_attendance WHERE session_id=?",String.class,session)).isEqualTo("MISSED");
        assertThat(at("09:01").history(first,YearMonth.from(date),null,null).get("rate")).isEqualTo("0%");
        assertThat(at("09:01").history(second,YearMonth.from(date),null,null).get("counts")).isEqualTo(Map.of("SKIPPED",1));
    }

    @Test
    void catchUpKeepsExistingCollection() {
        at("06:00").save(first,choice("NONE","SELECTED"));
        long staff=account("Cook",Account.Role.STAFF,encoder.encode(password));
        db.update("INSERT INTO staff(user_id,employee_id,designation) VALUES (?,'COOK1','Chef')",staff);
        db.update("""
            INSERT INTO meal_attendance(student_id,session_id,collection_status,verification_method,collected_at,verified_by,verification_reason)
            SELECT ?,?,'COLLECTED','MANUAL',?,staff_id,'Camera unavailable' FROM staff WHERE user_id=?
            """,meals.studentId(first),session,date.atTime(8,10),staff);
        at("11:00").processSessions();
        assertThat(at("11:00").history(first,YearMonth.from(date),null,null).get("rate")).isEqualTo("100%");
        assertThat(at("11:00").roster(date,null,true,"","").get("totals")).isEqualTo(Map.of("COLLECTED",1));
    }

    @Test
    void studentCannotOverrideIdentityOrReadRoster() throws Exception {
        var login=mvc.perform(post("/login").with(csrf()).param("username","Asha@example.test").param("password",password))
                .andExpect(redirectedUrl("/student/dashboard")).andReturn();
        var auth=(org.springframework.mock.web.MockHttpSession)login.getRequest().getSession(false);
        mvc.perform(post("/student/selection").session(auth)).andExpect(status().isForbidden());
        mvc.perform(get("/staff/demand").session(auth)).andExpect(status().isForbidden());
        mvc.perform(get("/student/history").param("month","2092-01").session(auth)).andExpect(status().isOk());
        mvc.perform(post("/student/selection").session(auth).with(csrf()).param("studentId",""+meals.studentId(second))
                .param("date",date.toString()).param("session",""+session).param("original","NONE").param("decision","SELECTED"))
                .andExpect(redirectedUrl("/student/selection?date="+date));
        assertThat(meals.decisions(meals.studentId(first),date)).containsEntry(session,"SELECTED");
        assertThat(meals.decisions(meals.studentId(second),date)).isEmpty();
    }
}
