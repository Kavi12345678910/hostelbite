package com.hostel.foodmanagement;

import com.hostel.foodmanagement.dto.DiningForms.*;
import com.hostel.foodmanagement.entity.Account;
import com.hostel.foodmanagement.entity.Account.Role;
import com.hostel.foodmanagement.repository.AccountRepository;
import com.hostel.foodmanagement.service.DiningService;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class DiningTest {
    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;
    @Autowired AccountRepository accounts;
    @Autowired PasswordEncoder encoder;
    @Autowired DiningService dining;
    @Autowired Clock clock;
    private Account owner,other,staff,admin;
    private long staffId;
    private final String secret=UUID.randomUUID().toString();

    @BeforeEach
    void setup() {
        assertThat(db.queryForObject("SELECT DATABASE()",String.class)).isEqualTo("hostel_food_management_test");
        var hash=encoder.encode(secret);
        owner=account("Maya",Role.STUDENT,hash);
        other=account("Leela",Role.STUDENT,hash);
        admin=account("Manager",Role.ADMIN,hash);
        staff=account("Chef",Role.STAFF,hash);
        db.update("INSERT INTO staff(user_id,employee_id,designation) VALUES (?,'K001','Chef')",staff.getUserId());
        staffId=db.queryForObject("SELECT staff_id FROM staff WHERE user_id=?",Long.class,staff.getUserId());
    }

    private Account account(String name,Role role,String hash) {
        var user=accounts.saveAndFlush(new Account(name,name.toLowerCase()+"@example.test",hash,role));
        if (role==Role.STUDENT) db.update("""
            INSERT INTO students(user_id,roll_number,department,academic_year,hostel_name,room_number)
            VALUES (?,?,'MCA','2026','North','101')
            """,user.getUserId(),name);
        return user;
    }

    private MockHttpSession login(Account user) throws Exception {
        return (MockHttpSession)mvc.perform(post("/login").with(csrf()).param("username",user.getEmail())
                .param("password",secret)).andExpect(status().is3xxRedirection()).andReturn().getRequest().getSession(false);
    }

    private long file() {
        return dining.submit(owner.getUserId(),new Complaint("Food quality","Cold rice","Lunch was cold."));
    }

    @SuppressWarnings("unchecked")
    private List<Map<String,Object>> tickets(Account user) {
        return (List<Map<String,Object>>)dining.complaints(user,"","","",1).get("rows");
    }

    private long revision() { return ((Number)tickets(admin).getFirst().get("revision")).longValue(); }

    @Test
    void assignmentAndRepliesArePrivateAndClosureIsFinal() {
        long id=file();
        assertThat(tickets(other)).isEmpty();
        assertThat(tickets(staff)).isEmpty();
        assertThat(tickets(owner).getFirst()).containsEntry("status","PENDING");
        var before=revision();
        dining.respond(admin.getUserId(),id,new Response(before,"IN_PROGRESS",staffId,"Checking the warmer."));
        assertThat(tickets(staff)).hasSize(1);
        assertThat(tickets(owner).getFirst()).containsEntry("reply","Checking the warmer.");
        assertThatThrownBy(()->dining.respond(admin.getUserId(),id,new Response(before,"REJECTED",null,"Old tab")))
                .hasMessageContaining("Another administrator");
        dining.respond(admin.getUserId(),id,new Response(revision(),"RESOLVED",null,"Warmer repaired."));
        assertThat(tickets(staff)).isEmpty();
        assertThat(tickets(owner).getFirst()).containsEntry("status","RESOLVED").doesNotContainEntry("closed",null);
        assertThat(db.queryForList("SELECT user_id FROM notification_recipients",Long.class))
                .containsExactlyInAnyOrder(admin.getUserId(),owner.getUserId(),owner.getUserId(),staff.getUserId());
        assertThatThrownBy(()->dining.respond(admin.getUserId(),id,new Response(revision(),"IN_PROGRESS",null,"Reopen")))
                .hasMessageContaining("already closed");
    }

    @Test
    void searchAndPaginationKeepTheStudentsScope() {
        for (int i=0;i<11;i++) file();
        dining.submit(other.getUserId(),new Complaint("Food quality","Cold rice","Private complaint"));
        dining.submit(owner.getUserId(),new Complaint("Menu","Cold rice","Different category"));
        var first=dining.complaints(owner,"PENDING","Food quality","rice",1);
        var second=dining.complaints(owner,"PENDING","Food quality","rice",2);
        assertThat((List<?>)first.get("rows")).hasSize(10);
        assertThat(first.get("more")).isEqualTo(true);
        assertThat((List<?>)second.get("rows")).hasSize(1);
        assertThat(second.get("more")).isEqualTo(false);
        assertThat(dining.complaints(owner,"RESOLVED","","",1).get("rows")).isEqualTo(List.of());
    }

    @Test
    void invalidCategoryAndInactiveAssignmentDoNotChangeTickets() {
        assertThatThrownBy(()->dining.submit(owner.getUserId(),new Complaint("Invalid","Test","Details")))
                .hasMessageContaining("category");
        long id=file();
        db.update("UPDATE users SET account_status='INACTIVE' WHERE user_id=?",staff.getUserId());
        assertThatThrownBy(()->dining.respond(admin.getUserId(),id,new Response(revision(),"IN_PROGRESS",staffId,"Check")))
                .hasMessageContaining("active staff");
        assertThat(tickets(owner).getFirst()).containsEntry("status","PENDING");
        dining.respond(admin.getUserId(),id,new Response(revision(),"REJECTED",null,"Duplicate complaint."));
        assertThat(tickets(owner).getFirst()).containsEntry("status","REJECTED");
    }

    @Test
    void formSecurityAndOwnership() throws Exception {
        var auth=login(owner);
        mvc.perform(post("/student/complaints").session(auth)).andExpect(status().isForbidden());
        mvc.perform(post("/admin/complaints/1").with(csrf()).session(auth)).andExpect(status().isForbidden());
        mvc.perform(post("/student/complaints").with(csrf()).session(auth).param("category","Hygiene")
                .param("subject"," ").param("description","Test")).andExpect(flash().attributeExists("problem"));
        assertThat(tickets(owner)).isEmpty();
        mvc.perform(post("/student/complaints").with(csrf()).session(auth).param("studentId",other.getUserId().toString())
                .param("category","Menu").param("subject","<script>alert(1)</script>").param("description","Test"))
                .andExpect(flash().attributeExists("success"));
        var html=mvc.perform(get("/student/complaints").session(auth)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(html).contains("&lt;script&gt;").doesNotContain("<script>alert(1)</script>");
        assertThat(tickets(other)).isEmpty();
        mvc.perform(post("/admin/complaints/1").with(csrf()).session(login(staff))).andExpect(status().isForbidden());
    }

    private long meal(LocalDate date) {
        db.update("""
            INSERT INTO meal_sessions(meal_type_id,meal_date,start_time,end_time,selection_deadline,qr_start_time,qr_end_time,session_status)
            SELECT meal_type_id,?,default_start,default_end,?,default_start,default_end,'CLOSED'
            FROM meal_types WHERE meal_name='Lunch'
            """,date,date.atStartOfDay());
        long id=db.queryForObject("SELECT session_id FROM meal_sessions WHERE meal_date=?",Long.class,date);
        db.update("""
            INSERT INTO meal_attendance(session_id,student_id,collection_status,verification_method,collected_at,verified_by,verification_reason)
            SELECT ?,student_id,'COLLECTED','MANUAL',?,?,'Approved by staff' FROM students WHERE user_id=?
            """,id,date.atTime(13,0),staffId,owner.getUserId());
        db.update("""
            INSERT INTO meal_attendance(session_id,student_id,collection_status)
            SELECT ?,student_id,'MISSED' FROM students WHERE user_id=?
            """,id,other.getUserId());
        return id;
    }

    @Test
    void ratingRequiresCollectionAndCannotBeRepeated() throws Exception {
        long id=meal(LocalDate.now(clock).minusDays(1));
        var auth=login(owner);
        for (String rating:List.of("0","6","bad")) {
            mvc.perform(post("/student/feedback").session(auth).with(csrf()).param("session",""+id).param("rating",rating))
                    .andExpect(flash().attributeExists("problem"));
        }
        var review=new Review(id,5,"Excellent");
        assertThatThrownBy(()->dining.rate(other.getUserId(),review)).hasMessageContaining("collected");
        dining.rate(owner.getUserId(),review);
        assertThatThrownBy(()->dining.rate(owner.getUserId(),review)).isInstanceOf(DuplicateKeyException.class);
        assertThat(dining.feedback(owner,0,null,1).get("available")).isEqualTo(List.of());
        assertThat(dining.feedback(other,0,null,1).get("total")).isEqualTo(0L);
    }

    @Test
    void averagesAndHistoryRespectMealDates() {
        var today=LocalDate.now(clock);
        dining.rate(owner.getUserId(),new Review(meal(today.minusDays(8)),2,null));
        dining.rate(owner.getUserId(),new Review(meal(today.minusDays(1)),5,"Great"));
        assertThat(dining.feedback(admin,30,null,1)).containsEntry("average","3.5").containsEntry("total",2L);
        assertThat(dining.feedback(staff,7,null,1)).containsEntry("average","5.0").containsEntry("total",1L);
        assertThat(dining.feedback(staff,7,null,1).get("rows").toString()).doesNotContain("Maya");
    }
}
