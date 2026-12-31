package com.hostel.foodmanagement;

import com.hostel.foodmanagement.entity.Account;
import com.hostel.foodmanagement.entity.Account.Role;
import com.hostel.foodmanagement.repository.*;
import com.hostel.foodmanagement.service.NotificationService;
import com.hostel.foodmanagement.service.PushSettings;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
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
class NotificationTest {
    @Autowired JdbcTemplate db;
    @Autowired NotificationRepository notes;
    @Autowired AccountRepository accounts;
    @Autowired MealRepository meals;
    @Autowired DeviceRepository devices;
    @Autowired PushSettings push;
    @Autowired PasswordEncoder encoder;
    @Autowired MockMvc mvc;
    @Autowired Clock clock;
    private final String password=UUID.randomUUID().toString();
    private final LocalDate day=LocalDate.of(2024,8,15);
    private long first,second,admin,session;

    private long student(String name,String hash) {
        long user=accounts.saveAndFlush(new Account(name,name+"@example.test",hash,Role.STUDENT)).getUserId();
        db.update("""
            INSERT INTO students(user_id,roll_number,department,academic_year,hostel_name,room_number)
            VALUES (?,?,'MCA','2024','South','12')
            """,user,name);
        return user;
    }

    @BeforeEach
    void setup() {
        assertThat(db.queryForObject("SELECT DATABASE()",String.class)).isEqualTo("hostel_food_management_test");
        var hash=encoder.encode(password);
        first=student("rohan",hash);
        second=student("divya",hash);
        admin=accounts.saveAndFlush(new Account("Admin","admin@example.test",hash,Role.ADMIN)).getUserId();
        db.update("UPDATE meal_types SET reminders_enabled=TRUE,reminder_minutes=15 WHERE meal_name='Breakfast'");
        db.update("""
            INSERT INTO meal_sessions(meal_type_id,meal_date,start_time,end_time,selection_deadline,qr_start_time,qr_end_time)
            SELECT meal_type_id,?,'08:00','09:00',?,'08:00','09:00' FROM meal_types WHERE meal_name='Breakfast'
            """,day,day.minusDays(1).atTime(21,30));
        session=db.queryForObject("SELECT session_id FROM meal_sessions WHERE meal_date=?",Long.class,day);
        db.update("""
            INSERT INTO food_menus(session_id,food_items,publication_status,published_by,published_at)
            VALUES (?,JSON_ARRAY('Idli'),'PUBLISHED',?,?)
            """,session,admin,day.minusDays(2).atStartOfDay());
    }

    private NotificationService at(LocalDateTime time) {
        return new NotificationService(notes,Clock.fixed(time.atZone(clock.getZone()).toInstant(),clock.getZone()),30);
    }

    @Test
    void previousEveningDeadlineTargetsOnlyUndecidedAndNeverRepeats() {
        meals.choose(meals.studentId(second),session,"SKIPPED");
        var evening=day.minusDays(1).atTime(21,0);
        at(evening.minusSeconds(1)).dispatch();
        assertThat(notes.unread(first)).isZero();
        at(evening).dispatch();
        at(evening.plusMinutes(10)).dispatch();
        assertThat(notes.unread(first)).isOne();
        assertThat(notes.unread(second)).isZero();
        assertThat(notes.unread(admin)).isZero();
        var item=notes.inbox(first,true,"SELECTION_DEADLINE",1).getFirst();
        assertThat(item.mealDate()).isEqualTo(day);
        assertThat(item.message()).contains("14 Aug","15 Aug","9:30 PM");
        notes.mark(first,item.id(),true);
        at(evening.plusMinutes(11)).dispatch();
        assertThat(notes.unread(first)).isZero();
        assertThat(notes.inbox(first,false,"",1)).hasSize(1);
    }

    @Test
    void serviceWindowAndLateSelectionsShareOneEvent() {
        meals.choose(meals.studentId(first),session,"SELECTED");
        at(day.atTime(7,44,59)).dispatch();
        assertThat(notes.unread(first)).isZero();
        at(day.atTime(7,45)).dispatch();
        assertThat(notes.unread(first)).isOne();
        assertThat(notes.unread(second)).isZero();
        meals.choose(meals.studentId(second),session,"SELECTED");
        at(day.atTime(8,5)).dispatch();
        at(day.atTime(8,6)).dispatch();
        assertThat(notes.inbox(first,false,"MEAL_SERVICE",1)).hasSize(1);
        assertThat(notes.inbox(second,false,"MEAL_SERVICE",1)).hasSize(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM notifications",Integer.class)).isOne();
    }

    @Test
    void inactiveSkippedAndCollectedStudentsDoNotGetServiceAlerts() {
        meals.choose(meals.studentId(first),session,"SELECTED");
        meals.choose(meals.studentId(second),session,"SKIPPED");
        db.update("UPDATE users SET account_status='INACTIVE' WHERE user_id=?",first);
        at(day.atTime(8,0)).dispatch();
        db.update("UPDATE users SET account_status='ACTIVE' WHERE user_id=?",first);
        long cook=accounts.saveAndFlush(new Account("Chef","cook@example.test",encoder.encode(password),Role.STAFF)).getUserId();
        db.update("INSERT INTO staff(user_id,employee_id,designation) VALUES (?,'K7','Chef')",cook);
        db.update("""
            INSERT INTO meal_attendance(student_id,session_id,collection_status,verification_method,collected_at,verified_by,verification_reason)
            SELECT ?,?,'COLLECTED','MANUAL',?,staff_id,'ID checked' FROM staff WHERE user_id=?
            """,meals.studentId(first),session,day.atTime(8,1),cook);
        at(day.atTime(8,2)).dispatch();
        assertThat(notes.unread(first)+notes.unread(second)).isZero();
    }

    @Test
    void noExpiredDraftCancelledOrDisabledAlerts() {
        var due=day.minusDays(1).atTime(21,15);
        for (var state:List.of("DISABLED","CANCELLED","CLOSED")) {
            db.update("UPDATE meal_sessions SET session_status=? WHERE session_id=?",state,session);
            at(due).dispatch();
        }
        db.update("UPDATE meal_sessions SET session_status='SCHEDULED' WHERE session_id=?",session);
        db.update("UPDATE food_menus SET publication_status='DRAFT' WHERE session_id=?",session);
        at(due).dispatch();
        db.update("UPDATE food_menus SET publication_status='PUBLISHED' WHERE session_id=?",session);
        db.update("UPDATE meal_types SET reminders_enabled=FALSE");
        at(due).dispatch();
        db.update("UPDATE meal_types SET reminders_enabled=TRUE");
        at(day.minusDays(1).atTime(21,30)).dispatch();
        meals.choose(meals.studentId(second),session,"SELECTED");
        at(day.atTime(9,0)).dispatch();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM notifications",Integer.class)).isZero();
    }

    @Test
    void zeroLeadSendsAtStartAndRecoversAfterDowntime() {
        db.update("UPDATE meal_types SET reminder_minutes=0");
        meals.choose(meals.studentId(first),session,"SELECTED");
        at(day.atTime(7,59,59)).dispatch();
        assertThat(notes.unread(first)).isZero();
        at(day.atTime(8,0)).dispatch();
        assertThat(notes.unread(first)).isOne();
        meals.choose(meals.studentId(second),session,"SELECTED");
        at(day.atTime(8,40)).dispatch();
        assertThat(notes.unread(second)).isOne();
    }

    @Test
    void inboxIsPrivateAndReadActionsRequireCsrf() throws Exception {
        at(day.atTime(6,0)).menu(admin,"Menu available","Review the breakfast menu.");
        long foreign=notes.inbox(second,false,"",1).getFirst().id();
        var auth=(MockHttpSession)mvc.perform(post("/login").with(csrf()).param("username","rohan@example.test")
                .param("password",password)).andReturn().getRequest().getSession(false);
        mvc.perform(get("/notifications")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/notifications/unread").session(auth)).andExpect(content().string("1"));
        mvc.perform(post("/notifications/read-all").session(auth)).andExpect(status().isForbidden());
        mvc.perform(post("/notifications/"+foreign+"/read").param("seen","true").with(csrf()).session(auth))
                .andExpect(status().is3xxRedirection());
        mvc.perform(post("/notifications/read-all").with(csrf()).session(auth)).andExpect(redirectedUrl("/notifications"));
        assertThat(notes.unread(first)).isZero();
        assertThat(notes.unread(second)).isOne();
        assertThat(push.enabled()).isFalse();
        mvc.perform(get("/notifications").session(auth)).andExpect(status().isOk())
                .andExpect(model().attributeDoesNotExist("push"));
    }

    @Test
    void newScheduleUsesNewReminderAndInboxPagesKeepTheirFilters() {
        var evening=day.minusDays(1).atTime(21,0);
        at(evening).dispatch();
        db.update("UPDATE meal_sessions SET selection_deadline=? WHERE session_id=?",evening.plusHours(1),session);
        at(evening.plusMinutes(30)).dispatch();
        for (int i=0;i<11;i++) at(evening).menu(admin,"Menu "+i,"New menu");
        var service=at(evening);
        var pageOne=service.inbox(first,true,"MENU_CHANGE",1);
        var pageTwo=service.inbox(first,true,"MENU_CHANGE",2);
        assertThat((List<?>)pageOne.get("rows")).hasSize(10);
        assertThat(pageOne.get("more")).isEqualTo(true);
        assertThat((List<?>)pageTwo.get("rows")).hasSize(1);
        assertThat(pageTwo.get("more")).isEqualTo(false);
        assertThat(notes.inbox(first,true,"SELECTION_DEADLINE",1)).hasSize(2);
        assertThat(notes.unread(first)).isEqualTo(13);
    }

    @Test
    void deviceRoutingFollowsCurrentAccountAndDeliveryBatch() {
        var now=day.atTime(6,0);
        var token="test-device-"+UUID.randomUUID();
        devices.register(first,token);
        at(now).menu(admin,"Breakfast","Updated");
        long id=db.queryForObject("SELECT notification_id FROM notifications",Long.class);
        var batch=new NotificationRepository.Delivery(id,now);
        assertThat(devices.devices(batch)).containsExactly(new DeviceRepository.Device(first,token));
        assertThat(devices.devices(new NotificationRepository.Delivery(id,now.plusSeconds(1)))).isEmpty();
        devices.register(second,token);
        devices.remove(first,token);
        assertThat(devices.devices(batch)).containsExactly(new DeviceRepository.Device(second,token));
        devices.remove(second,token);
        assertThat(devices.devices(batch)).isEmpty();
    }
}
