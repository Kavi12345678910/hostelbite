package com.hostel.foodmanagement;

import com.hostel.foodmanagement.dto.FoodEntry;
import com.hostel.foodmanagement.entity.Account;
import com.hostel.foodmanagement.entity.Account.Role;
import com.hostel.foodmanagement.repository.AccountRepository;
import com.hostel.foodmanagement.service.*;
import com.hostel.foodmanagement.service.FoodService.Period;
import jakarta.validation.ConstraintViolationException;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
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
class FoodTest {
    @Autowired FoodService food;
    @Autowired ReportExport export;
    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;
    @Autowired AccountRepository accounts;
    @Autowired PasswordEncoder encoder;
    private final LocalDate day=LocalDate.of(2024,2,29);
    private final String password=UUID.randomUUID().toString();
    private long staff,admin,lunch;
    private String hash;

    @BeforeEach
    void setup() {
        assertThat(db.queryForObject("SELECT DATABASE()",String.class)).isEqualTo("hostel_food_management_test");
        hash=encoder.encode(password);
        staff=account("cook",Role.STAFF);
        admin=account("manager",Role.ADMIN);
        db.update("INSERT INTO staff(user_id,employee_id,designation) VALUES (?,'F01','Cook')",staff);
        lunch=meal(day,"Lunch");
    }

    private long account(String name,Role role) {
        return accounts.saveAndFlush(new Account(name,name+"@example.test",hash,role)).getUserId();
    }

    private long meal(LocalDate date,String name) {
        db.update("""
            INSERT INTO meal_sessions(meal_type_id,meal_date,start_time,end_time,selection_deadline,
              qr_start_time,qr_end_time,session_status)
            SELECT meal_type_id,?,default_start,default_end,?,default_start,default_end,'CLOSED'
            FROM meal_types WHERE meal_name=?
            """,date,date.atStartOfDay(),name);
        long id=db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
        db.update("""
            INSERT INTO food_menus(session_id,food_items,publication_status,published_by,published_at)
            VALUES (?,JSON_ARRAY('Rice'),'PUBLISHED',?,NOW())
            """,id,admin);
        return id;
    }

    private FoodEntry entry(long id,long revision,String prepared,String served) {
        return new FoodEntry(id,day,revision,new BigDecimal(prepared),new BigDecimal(served),"Kitchen note");
    }

    @Test
    void correctionsAreAuditedAndStaleTabsCannotOverwrite() {
        food.save(staff,entry(lunch,0,"12.001","11.999"));
        var row=food.report(day,Period.DAILY,"").rows().getFirst();
        assertThat(row.leftover()).isEqualByComparingTo("0.002");
        food.save(staff,entry(lunch,row.revision(),"12","12"));
        assertThatThrownBy(()->food.save(staff,entry(lunch,row.revision(),"10","7")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("changed");
        assertThat(food.report(day,Period.DAILY,"").waste()).isEqualByComparingTo("0");
        assertThat(db.queryForList("SELECT action FROM audit_logs WHERE entity_type='FOOD_WASTAGE' ORDER BY log_id",String.class))
                .containsExactly("FOOD_RECORDED","FOOD_CORRECTED");
    }

    @Test
    void invalidInputsAndNonStaffCannotCreateEntries() {
        for (String value:new String[]{"-1","1.0001","10000000"}) {
            assertThatThrownBy(()->food.save(staff,entry(lunch,0,value,"0"))).isInstanceOf(ConstraintViolationException.class);
        }
        assertThatThrownBy(()->food.save(staff,entry(lunch,0,"2","3"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->food.save(admin,entry(lunch,0,"2","1"))).isInstanceOf(IllegalArgumentException.class);
        for (String status:new String[]{"ACTIVE","CANCELLED","DISABLED","SCHEDULED"}) {
            db.update("UPDATE meal_sessions SET session_status=? WHERE session_id=?",status,lunch);
            assertThatThrownBy(()->food.save(staff,entry(lunch,0,"2","1"))).isInstanceOf(IllegalArgumentException.class);
            assertThat(food.report(day,Period.DAILY,"").rows()).isEmpty();
        }
        assertThat(db.queryForObject("SELECT COUNT(*) FROM food_wastage",Integer.class)).isZero();
    }

    @Test
    void weightedWasteExcludesUnloggedMealsAndUsesCalendarBoundaries() {
        meal(day.plusDays(1),"Lunch");
        long dinner=meal(day,"Dinner");
        meal(day,"Breakfast");
        assertThat(food.report(day,Period.DAILY,"").prepared()).isNull();
        food.save(staff,entry(lunch,0,"10","8"));
        food.save(staff,entry(dinner,0,"90","90"));
        var month=food.report(day,Period.MONTHLY,"");
        assertThat(month.to()).isEqualTo(day);
        assertThat(month.recorded()).isEqualTo(2);
        assertThat(month.rows()).hasSize(3);
        assertThat(month.waste()).isEqualByComparingTo("2");
        var week=food.report(day,Period.WEEKLY,"Lunch");
        assertThat(week.from()).isEqualTo("2024-02-26");
        assertThat(week.to()).isEqualTo("2024-03-03");
        assertThat(week.rows()).hasSize(2);
        assertThat(week.waste()).isEqualByComparingTo("20");
    }

    @Test
    void missingWeightsAreDistinctFromZeroAndDraftMealsAreExcluded() {
        var before=food.report(day,Period.DAILY,"");
        assertThat(before.recorded()).isZero();
        assertThat(before.leftover()).isNull();
        food.save(staff,entry(lunch,0,"0","0"));
        var after=food.report(day,Period.DAILY,"");
        assertThat(after.recorded()).isOne();
        assertThat(after.leftover()).isEqualByComparingTo("0");
        assertThat(after.waste()).isNull();
        long draft=meal(day,"Dinner");
        db.update("UPDATE food_menus SET publication_status='DRAFT' WHERE session_id=?",draft);
        assertThat(food.report(day,Period.DAILY,"").rows()).hasSize(1);
        assertThatThrownBy(()->food.save(staff,entry(draft,0,"10","9"))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void manualWalkInsAndMissedMealsAreIndependentOfDemand() {
        for (String name:new String[]{"walk","miss"}) {
            long user=account(name,Role.STUDENT);
            db.update("""
                INSERT INTO students(user_id,roll_number,department,academic_year,hostel_name,room_number)
                VALUES (?,?,'MCA','2024','West','102')
                """,user,name);
            long student=db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
            if (name.equals("walk")) {
                db.update("""
                    INSERT INTO meal_attendance(student_id,session_id,collection_status,verification_method,
                      collected_at,verified_by,verification_reason)
                    SELECT ?,?,'COLLECTED','MANUAL',NOW(),staff_id,'Approved' FROM staff WHERE user_id=?
                    """,student,lunch,staff);
            } else {
                db.update("INSERT INTO meal_selections(student_id,session_id,selection_status) VALUES (?,?,'SELECTED')",student,lunch);
                db.update("INSERT INTO meal_attendance(student_id,session_id,collection_status) VALUES (?,?,'MISSED')",student,lunch);
            }
        }
        var report=food.report(day,Period.DAILY,"");
        assertThat(report.selected()).isOne();
        assertThat(report.collected()).isOne();
        assertThat(report.extra()).isOne();
        assertThat(report.missed()).isOne();
    }

    @Test
    void exportsHaveNumericWeightsBlankMissingValuesAndRepeatedPageHeaders() throws Exception {
        for(int i=1;i<=24;i++) meal(day.minusDays(i),"Lunch");
        food.save(staff,entry(lunch,0,"11.250","10"));
        var report=food.report(day,Period.MONTHLY,"Lunch");
        try (var pdf=Loader.loadPDF(export.pdf(report));
             var book=new XSSFWorkbook(new ByteArrayInputStream(export.excel(report)))) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(2);
            assertThat(new PDFTextStripper().getText(pdf)).contains("Total","1.250","Page 2","11.1%").doesNotContain("Kitchen note");
            var sheet=book.getSheetAt(0);
            assertThat(sheet.getRow(4).getCell(6).toString()).isEmpty();
            assertThat(sheet.getRow(29).getCell(8).getNumericCellValue()).isEqualTo(1.25);
        }
    }

    private MockHttpSession login(String name) throws Exception {
        return (MockHttpSession)mvc.perform(post("/login").with(csrf()).param("username",name+"@example.test")
                .param("password",password)).andReturn().getRequest().getSession(false);
    }

    @Test
    void staffWriteOnlyWithCsrfAndOnlyAdminsDownload() throws Exception {
        account("resident",Role.STUDENT);
        var resident=login("resident");
        var cook=login("cook");
        var manager=login("manager");
        mvc.perform(get("/staff/food").session(resident)).andExpect(status().isForbidden());
        mvc.perform(get("/admin/reports").session(resident)).andExpect(status().isForbidden());
        mvc.perform(post("/staff/food").session(cook)).andExpect(status().isForbidden());
        mvc.perform(post("/staff/food").with(csrf()).session(manager)).andExpect(status().isForbidden());
        mvc.perform(get("/admin/reports/pdf").session(cook)).andExpect(status().isForbidden());
        mvc.perform(get("/admin/reports/xlsx").session(manager).param("date",day.toString()).param("period","DAILY"))
                .andExpect(status().isOk()).andExpect(header().exists("Content-Disposition"));
    }
}
