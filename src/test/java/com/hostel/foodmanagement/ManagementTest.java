package com.hostel.foodmanagement;

import com.hostel.foodmanagement.dto.MealPlan;
import com.hostel.foodmanagement.entity.Account;
import com.hostel.foodmanagement.repository.AccountRepository;
import com.hostel.foodmanagement.service.MenuService;
import java.time.*;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ManagementTest {
    @Autowired MockMvc mvc;
    @Autowired AccountRepository accounts;
    @Autowired JdbcTemplate db;
    @Autowired PasswordEncoder encoder;
    @Autowired MenuService menus;
    @Autowired jakarta.persistence.EntityManager em;
    private MockHttpSession admin;
    private long actor;
    private final String password=UUID.randomUUID().toString();

    private MockHttpSession login(String address,String secret,String path) throws Exception {
        return (MockHttpSession)mvc.perform(post("/login").with(csrf()).param("username",address).param("password",secret))
                .andExpect(redirectedUrl(path)).andReturn().getRequest().getSession(false);
    }

    @BeforeEach
    void setup() throws Exception {
        assertThat(db.queryForObject("SELECT DATABASE()",String.class)).isEqualTo("hostel_food_management_test");
        actor=accounts.saveAndFlush(new Account("Admin","manager@example.test",encoder.encode(password),Account.Role.ADMIN)).getUserId();
        admin=login("manager@example.test",password,"/admin/dashboard");
    }

    private MockHttpServletRequestBuilder student(String address,String roll) {
        return post("/admin/students/save").session(admin).with(csrf()).param("fullName","Test Student")
                .param("email",address).param("phone","9000000000").param("code",roll)
                .param("department","MCA").param("year","2026").param("hostel","Hall A").param("room","12")
                .param("password",password).param("status","ACTIVE");
    }

    @Test
    void registrationAndForcedReset() throws Exception {
        String email="teststudent@example.test";
        mvc.perform(student(email,"MCA1")).andExpect(status().is3xxRedirection());
        long id=accounts.findByEmail(email).orElseThrow().getUserId();
        var session=login(email,password,"/student/dashboard");
        mvc.perform(get("/admin/students").session(session)).andExpect(status().isForbidden());
        mvc.perform(post("/admin/menu/publish").session(session).with(csrf())).andExpect(status().isForbidden());
        String temporary=UUID.randomUUID().toString();
        mvc.perform(post("/admin/students/"+id+"/reset").session(admin).with(csrf()).param("temporary",temporary))
                .andExpect(status().is3xxRedirection());
        em.clear();
        mvc.perform(get("/student/dashboard").session(session)).andExpect(redirectedUrl("/login?error"));
        session=login(email,temporary,"/profile");
        mvc.perform(get("/student/dashboard").session(session)).andExpect(redirectedUrl("/profile"));
        String replacement=UUID.randomUUID().toString();
        mvc.perform(post("/profile/password").with(csrf()).session(session).param("current",temporary)
                .param("password",replacement).param("confirm",replacement)).andExpect(redirectedUrl("/login?changed"));
        em.clear();
        login(email,replacement,"/student/dashboard");
    }

    @Test
    void duplicateRollRejected() throws Exception {
        mvc.perform(student("one@example.test","MCA2")).andExpect(status().is3xxRedirection());
        mvc.perform(student("two@example.test","MCA2")).andExpect(model().attributeExists("problem"));
        assertThat(db.queryForObject("SELECT COUNT(*) FROM students WHERE roll_number='MCA2'",Integer.class)).isOne();
    }

    private MealPlan.Edit edit(MealPlan p,String action,String items) {
        return new MealPlan.Edit(p.date(),p.type(),p.revision(),p.start(),p.end(),p.deadline(),p.qrStart(),p.qrEnd(),items,"",action);
    }

    @Test
    void editSearchAndDeactivate() throws Exception {
        String email="resident@example.test";
        mvc.perform(student(email,"MCA3")).andExpect(status().is3xxRedirection());
        long id=accounts.findByEmail(email).orElseThrow().getUserId();
        mvc.perform(post("/admin/students/save").with(csrf()).session(admin).param("id",""+id)
                .param("fullName","Resident").param("email",email).param("phone","9000000001")
                .param("code","MCA3").param("department","Computer Science").param("year","2026")
                .param("hostel","North").param("room","101").param("status","INACTIVE"))
                .andExpect(redirectedUrl("/admin/students/"+id));
        em.clear();
        mvc.perform(get("/admin/students").session(admin).param("q","MCA3").param("department","Computer Science")
                .param("hostel","North").param("status","INACTIVE")).andExpect(model().attribute("total",1));
        login(email,password,"/login?error");
    }

    @Test
    void duplicateEmployeeIdRejected() throws Exception {
        for (String name:new String[]{"First","Second"}) {
            var result=mvc.perform(post("/admin/staff/save").with(csrf()).session(admin)
                    .param("fullName",name).param("email",name+"@example.test").param("phone","9000000001")
                    .param("code","STAFF1").param("designation","Cook").param("status","ACTIVE").param("password",password));
            if(name.equals("First")) result.andExpect(status().is3xxRedirection());
            else result.andExpect(model().attributeExists("problem"));
        }
        assertThat(db.queryForObject("SELECT COUNT(*) FROM staff WHERE employee_id='STAFF1'",Integer.class)).isOne();
    }

    @Test
    void draftsStayPrivateUntilPublishedAndNotificationsAreDelivered() throws Exception {
        String email="viewer@example.test";
        mvc.perform(student(email,"MCA4")).andExpect(status().is3xxRedirection());
        var session=login(email,password,"/student/dashboard");
        var date=menus.now().toLocalDate().plusDays(8);
        long type=db.queryForObject("SELECT MIN(meal_type_id) FROM meal_types",Long.class);
        menus.save(actor,edit(menus.slot(date,type),"DRAFT","Lemon rice"));
        var path="/student/menu?date="+date;
        assertThat(mvc.perform(get(path).session(session)).andReturn().getResponse().getContentAsString()).doesNotContain("Lemon rice");
        menus.save(actor,edit(menus.slot(date,type),"PUBLISH","Lemon rice"));
        assertThat(mvc.perform(get(path).session(session)).andReturn().getResponse().getContentAsString()).contains("Lemon rice");
        assertThat(db.queryForObject("""
            SELECT COUNT(*) FROM notification_recipients r JOIN users u USING(user_id)
            WHERE u.email=? AND delivered_at IS NOT NULL
            """,Integer.class,email)).isOne();
        mvc.perform(post("/profile").session(session).with(csrf()).param("phone","9000000003"))
                .andExpect(redirectedUrl("/profile"));
        assertThat(db.queryForObject("SELECT phone FROM users WHERE email=?",String.class,email)).isEqualTo("9000000003");
    }

    @Test
    void draftsWeeklyPublicationEditsAndCancellation() {
        LocalDate day=menus.now().toLocalDate().plusDays(10);
        long type=db.queryForObject("SELECT meal_type_id FROM meal_types WHERE meal_name='Lunch'",Long.class);
        MealPlan initial=menus.slot(day,type);
        menus.save(actor,edit(initial,"DRAFT","Rice\nDal"));
        assertThat(menus.slot(day,type).available()).isFalse();
        assertThatThrownBy(()->menus.save(actor,edit(initial,"PUBLISH","Obsolete"))).isInstanceOf(IllegalArgumentException.class);
        assertThat(menus.publishWeek(actor,day)).isOne();
        assertThat(menus.publishWeek(actor,day)).isZero();
        var published=menus.slot(day,type);
        assertThat(published.available()).isTrue();
        menus.save(actor,edit(published,"PUBLISH","Soup"));
        assertThat(menus.slot(day,type).items()).isEqualTo("Soup");
        for (String action : new String[]{"DISABLE","ENABLE","CANCEL"}) {
            menus.save(actor,edit(menus.slot(day,type),action,""));
            assertThat(menus.slot(day,type).available()).isEqualTo(action.equals("ENABLE"));
        }
        assertThat(menus.slot(day,type).id()).isEqualTo(published.id());
    }

    @Test
    void plannerAndEditorAllowTodayAfterDefaultStart() throws Exception {
        var now=menus.now();
        var today=now.toLocalDate();
        long type=db.queryForObject("SELECT meal_type_id FROM meal_types WHERE meal_name='Dinner'",Long.class);
        db.update("UPDATE meal_types SET default_start='00:00:00' WHERE meal_type_id=?",type);
        boolean possible=now.isBefore(today.atTime(23,58));
        var html=mvc.perform(get("/admin/menu").session(admin).param("view","day"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html.contains("Choose a later start today")).isEqualTo(possible);
        mvc.perform(get("/admin/menu/edit").session(admin).param("date",today.toString()).param("type",""+type))
                .andExpect(status().isOk()).andExpect(model().attribute("editable",possible))
                .andExpect(model().attribute("suggested",possible));
    }

    @Test
    void emptySlotCanBeScheduledAfterDefaultTimeButExistingServiceLocks() {
        var day=menus.now().toLocalDate().plusDays(2);
        long type=db.queryForObject("SELECT meal_type_id FROM meal_types WHERE meal_name='Dinner'",Long.class);
        var evening=day.atTime(21,15);
        var empty=menus.slot(day,type);
        assertThat(empty.editable(evening)).isTrue();
        var later=empty.suggestedSchedule(evening);
        assertThat(later.deadline()).isAfter(evening);
        assertThat(later.start()).isEqualTo(LocalTime.of(21,30));
        assertThat(later.qrStart()).isEqualTo(later.start());
        assertThat(later.qrEnd()).isEqualTo(later.end());
        assertThat(empty.suggestedSchedule(day.atTime(23,50)).end()).isEqualTo(LocalTime.of(23,59));
        assertThat(empty.editable(day.atTime(23,58))).isFalse();
        menus.save(actor,edit(later,"PUBLISH","Noodles"));
        assertThat(menus.slot(day,type).editable(day.atTime(later.start()))).isFalse();
    }

    @Test
    void rejectsHistoricalMealsAndInvalidQrWindows() {
        long type=db.queryForObject("SELECT MIN(meal_type_id) FROM meal_types",Long.class);
        var old=menus.slot(menus.now().toLocalDate().minusDays(1),type);
        assertThatThrownBy(()->menus.save(actor,edit(old,"PUBLISH","Rice"))).isInstanceOf(IllegalArgumentException.class);
        var p=menus.slot(menus.now().toLocalDate().plusDays(1),type);
        var invalid=new MealPlan.Edit(p.date(),type,"",p.start(),p.end(),p.deadline(),p.end(),p.start(),"Rice","","DRAFT");
        assertThatThrownBy(()->menus.save(actor,invalid)).isInstanceOf(IllegalArgumentException.class);
    }
}
