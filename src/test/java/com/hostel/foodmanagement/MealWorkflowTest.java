package com.hostel.foodmanagement;

import com.hostel.foodmanagement.dto.SelectionForm;
import com.hostel.foodmanagement.entity.Account;
import com.hostel.foodmanagement.repository.*;
import com.hostel.foodmanagement.service.MealService;
import com.hostel.foodmanagement.service.CollectionService;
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
    @Autowired CollectionRepository collections;
    @Autowired DirectoryRepository audit;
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

    private long server() {
        long staff=account("Server",Account.Role.STAFF,encoder.encode(password));
        db.update("INSERT INTO staff(user_id,employee_id,designation) VALUES (?,'VERIFY1','Chef')",staff);
        return staff;
    }

    private CollectionService counter(String time) {
        return new CollectionService(collections,audit,
                Clock.fixed(date.atTime(LocalTime.parse(time)).atZone(clock.getZone()).toInstant(),clock.getZone()));
    }

    @Test
    void counterCodeSupportsMultipleResidentsButOnlyOneCollectionEach() {
        long staff=server();
        at("06:30").save(first,choice("NONE","SELECTED"));
        at("06:30").save(second,choice("NONE","SELECTED"));
        var desk=counter("08:00");
        var code=desk.issue(staff,session,true);
        assertThat(desk.scan(first,session,code.value(),false)).contains("Asha");
        assertThatThrownBy(()->desk.scan(first,session,code.value(),false)).hasMessageContaining("Already collected");
        assertThatThrownBy(()->desk.manual(staff,session,meals.studentId(first),"Retry")).hasMessageContaining("Already collected");
        assertThat(desk.scan(second,session,code.value(),false)).contains("Arun");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM meal_attendance WHERE qr_id=?",Integer.class,code.id())).isEqualTo(2);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE action='COUNTER_SCANNED' AND entity_id=?",
                Integer.class,code.id())).isEqualTo(2);
    }

    @Test
    void counterRotationRevocationAndExactExpiry() {
        long staff=server();
        at("06:30").save(first,choice("NONE","SELECTED"));
        var desk=counter("08:01");
        var old=desk.issue(staff,session,true);
        var current=desk.issue(staff,session,true);
        assertThatThrownBy(()->desk.scan(first,session,old.value(),false)).hasMessageContaining("expired");
        desk.revoke(staff,session,current.id());
        assertThatThrownBy(()->desk.scan(first,session,current.value(),false)).hasMessageContaining("expired");
        var last=desk.issue(staff,session,true);
        assertThat(last.seconds()).isEqualTo(59*60);
        assertThat(counter("08:50").scan(first,session,last.value(),false)).contains("Asha");
        collections.expire(date.atTime(9,0));
        assertThat(db.queryForObject("SELECT qr_status FROM qr_sessions WHERE qr_id=?",String.class,last.id())).isEqualTo("EXPIRED");
        assertThat(counter("08:59:50").issue(staff,session,true).seconds()).isEqualTo(10);
    }

    @Test
    void liveWindowChangesApplyToExistingCodeAndWalkIns() {
        long staff=server();
        at("06:30").save(first,choice("NONE","SELECTED"));
        at("06:30").save(second,choice("NONE","SELECTED"));
        var service=counter("08:05");
        var code=service.issue(staff,session,true);
        assertThatThrownBy(()->service.changeWindow(staff,session,LocalTime.of(7,55),LocalTime.of(9,0),true))
                .hasMessageContaining("within service");
        service.changeWindow(staff,session,LocalTime.of(8,0),LocalTime.of(8,15),true);
        assertThat(counter("08:10").issue(first,session,false).seconds()).isEqualTo(300);
        counter("08:11").changeWindow(staff,session,LocalTime.of(8,0),LocalTime.of(8,45),true);
        assertThat(counter("08:30").scan(first,session,code.value(),false)).contains("Asha");
        assertThatThrownBy(()->counter("08:45").scan(second,session,code.value(),false)).hasMessageContaining("window");
        assertThat(counter("08:46").manual(staff,session,meals.studentId(second),"Scan failed")).contains("Arun");
        assertThat(collections.pending(session,null)).isEmpty();
    }

    @Test
    void skippedAndUnselectedRequireManualApprovalWithoutChangingDemand() {
        long staff=server();
        at("06:30").save(second,choice("NONE","SKIPPED"));
        var desk=counter("08:10");
        var shared=desk.issue(staff,session,true);
        for (long user:List.of(first,second)) {
            assertThat(desk.page(user,session)).containsEntry("manualOnly",true);
            assertThatThrownBy(()->desk.issue(user,session,false)).hasMessageContaining("manually");
            assertThatThrownBy(()->desk.scan(user,session,shared.value(),false)).hasMessageContaining("manually");
            assertThatThrownBy(()->desk.manual(user,session,meals.studentId(user),"Self approval"))
                    .hasMessageContaining("staff");
        }
        assertThat(collections.recent(session)).isEmpty();
        for (long user:List.of(first,second)) {
            long student=meals.studentId(user);
            desk.manual(staff,session,student,"Spare portion available");
            assertThatThrownBy(()->desk.manual(staff,session,student,"Retry")).hasMessageContaining("Already collected");
        }
        assertThat(meals.decisions(meals.studentId(first),date)).isEmpty();
        assertThat(meals.decisions(meals.studentId(second),date)).containsEntry(session,"SKIPPED");
        assertThat(at("08:15").roster(date,null,false,"","").get("portions")).isEqualTo(Map.of("Breakfast",0));
        assertThat(at("08:15").roster(date,null,true,"","").get("totals")).isEqualTo(Map.of("COLLECTED",2));
    }

    @Test
    void staffScanRechecksSelectionEvenForPreviouslyIssuedPass() {
        long staff=server();
        at("06:30").save(first,choice("NONE","SELECTED"));
        var desk=counter("08:15");
        var pass=desk.issue(first,session,false);
        meals.choose(meals.studentId(first),session,"SKIPPED");
        assertThatThrownBy(()->desk.scan(staff,session,pass.value(),true)).hasMessageContaining("manually");
        assertThat(collections.recent(session)).isEmpty();
    }

    @Test
    void studentPassIsBoundToMealAndLeavesCounterActive() {
        long staff=server();
        at("06:30").save(first,choice("NONE","SELECTED"));
        var desk=counter("08:15");
        var shared=desk.issue(staff,session,true);
        var pass=desk.issue(first,session,false);
        assertThatThrownBy(()->desk.scan(first,session,pass.value(),false)).hasMessageContaining("counter code");
        assertThatThrownBy(()->desk.scan(staff,session,shared.value(),true)).hasMessageContaining("student pass");
        assertThat(desk.scan(staff,session,pass.value(),true)).contains("Asha");
        assertThatThrownBy(()->desk.scan(staff,session,pass.value(),true)).hasMessageContaining("Already collected");
        assertThat(db.queryForObject("SELECT qr_id FROM qr_sessions WHERE active_session=?",Long.class,session)).isEqualTo(shared.id());
        assertThat(collections.recent(session).getFirst()).containsEntry("method","QR");
        assertThat(meals.roster(date,null).stream().filter(r->"COLLECTED".equals(r.get("state"))).findFirst().orElseThrow())
                .containsEntry("operator_name","Server");
        assertThat(audit.history(staff,Account.Role.STAFF).getFirst()).containsEntry("method","QR");
    }

    @Test
    void anotherMealCannotRedeemEitherQrFormat() {
        long staff=server();
        at("06:30").save(first,choice("NONE","SELECTED"));
        at("06:30").save(first,choice("NONE","SELECTED"));
        var desk=counter("08:10");
        var pass=desk.issue(first,session,false);
        var code=desk.issue(staff,session,true);
        db.update("""
            INSERT INTO meal_sessions(meal_type_id,meal_date,start_time,end_time,selection_deadline,qr_start_time,qr_end_time)
            SELECT meal_type_id,?,'08:00','09:00',?,'08:00','09:00' FROM meal_types WHERE meal_name='Lunch'
            """,date,date.atTime(7,0));
        long other=db.queryForObject("""
            SELECT session_id FROM meal_sessions JOIN meal_types USING(meal_type_id) WHERE meal_date=? AND meal_name='Lunch'
            """,Long.class,date);
        db.update("""
            INSERT INTO food_menus(session_id,food_items,publication_status,published_by,published_at)
            SELECT ?,food_items,'PUBLISHED',published_by,published_at FROM food_menus WHERE session_id=?
            """,other,session);
        meals.choose(meals.studentId(first),other,"SELECTED");
        assertThatThrownBy(()->desk.scan(staff,other,pass.value(),true)).hasMessageContaining("wrong meal");
        assertThatThrownBy(()->desk.scan(first,other,code.value(),false)).hasMessageContaining("Invalid");
        assertThat(collections.recent(other)).isEmpty();
    }

    @Test
    void manualRequiresEligibleStudentActiveWindowAndReason() {
        long staff=server();
        at("06:30").save(first,choice("NONE","SELECTED"));
        at("06:30").save(second,choice("NONE","SKIPPED"));
        long id=meals.studentId(first);
        var desk=counter("08:00");
        assertThatThrownBy(()->desk.manual(staff,session,id,"  ")).hasMessageContaining("reason");
        assertThatThrownBy(()->desk.manual(staff,session,-1,"No phone")).hasMessageContaining("inactive");
        for (String time:List.of("07:59:59","09:00")) {
            assertThatThrownBy(()->counter(time).manual(staff,session,id,"No phone")).hasMessageContaining("window");
            assertThatThrownBy(()->counter(time).issue(first,session,false)).hasMessageContaining("window");
        }
        assertThat(desk.manual(staff,session,id," No phone ")).contains("Asha");
        assertThat(collections.recent(session).getFirst()).containsEntry("reason","No phone").containsEntry("method","MANUAL");
        at("09:01").processSessions();
        assertThat(at("09:01").history(first,YearMonth.from(date),null,null).get("rate")).isEqualTo("100%");
    }

    @Test
    void blockedAccountsAndUnpublishedMealsCannotCollect() {
        long staff=server();
        at("06:30").save(first,choice("NONE","SELECTED"));
        var desk=counter("08:20");
        var code=desk.issue(staff,session,true);
        db.update("UPDATE users SET account_status='INACTIVE' WHERE user_id=?",first);
        assertThatThrownBy(()->desk.scan(first,session,code.value(),false)).hasMessageContaining("inactive");
        db.update("UPDATE users SET account_status='ACTIVE' WHERE user_id=?",first);
        db.update("UPDATE food_menus SET publication_status='DRAFT' WHERE session_id=?",session);
        assertThatThrownBy(()->desk.scan(first,session,code.value(),false)).hasMessageContaining("unavailable");
        assertThat(collections.recent(session)).isEmpty();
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
        mvc.perform(post("/staff/collection/manual").session(auth).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(post("/student/collection/code").session(auth)).andExpect(status().isForbidden());
        mvc.perform(post("/student/collection/scan").session(auth).with(csrf())
                .param("session",""+session).param("token","not-confirmed"))
                .andExpect(flash().attribute("problem","Confirm collection before submitting."));
        mvc.perform(post("/staff/collection/window").session(auth).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(get("/student/collection").session(auth)).andExpect(status().isOk());
        mvc.perform(get("/student/history").param("month","2092-01").session(auth)).andExpect(status().isOk());
        mvc.perform(post("/student/selection").session(auth).with(csrf()).param("studentId",""+meals.studentId(second))
                .param("date",date.toString()).param("session",""+session).param("original","NONE").param("decision","SELECTED"))
                .andExpect(redirectedUrl("/student/selection?date="+date));
        assertThat(meals.decisions(meals.studentId(first),date)).containsEntry(session,"SELECTED");
        assertThat(meals.decisions(meals.studentId(second),date)).isEmpty();
    }
}
