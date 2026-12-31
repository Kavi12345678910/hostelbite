package com.hostel.foodmanagement;

import com.hostel.foodmanagement.entity.Account;
import com.hostel.foodmanagement.repository.AccountRepository;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named="HOSTEL_BROWSER_TEST", matches="true")
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT, properties="server.address=127.0.0.1")
@ActiveProfiles("test")
class BrowserTest {
    @LocalServerPort int port;
    @Autowired AccountRepository accounts;
    @Autowired PasswordEncoder encoder;
    @Autowired JdbcTemplate db;

    @Test
    void responsiveWorkflows() throws Exception {
        assertThat(db.queryForObject("SELECT DATABASE()", String.class)).isEqualTo("hostel_food_management_test");
        String run = UUID.randomUUID().toString();
        String password = UUID.randomUUID().toString();
        var created = new java.util.ArrayList<Long>();
        var sessions = new java.util.ArrayList<Long>();
        try {
            for (var role : Account.Role.values()) {
                String name = switch(role) {
                    case ADMIN -> "Hostel Admin";
                    case STAFF -> "Arun Kumar";
                    case STUDENT -> "Meera Patel";
                };
                var account = accounts.save(new Account(name,role.name().toLowerCase()+run+"@example.test",
                        encoder.encode(password),role));
                created.add(account.getUserId());
            }
            addMeals(created, sessions);
            for (String[] notice:java.util.List.of(
                    new String[]{"MENU_CHANGE","Weekly menu published","Review the new breakfast, lunch and dinner menus."},
                    new String[]{"SELECTION_DEADLINE","Choose or skip Breakfast","Your breakfast selection closes at 9:30 PM IST."},
                    new String[]{"MEAL_SERVICE","Dinner reminder","Your selected dinner is ready at the dining hall."})) {
                db.update("""
                    INSERT INTO notifications(notification_type,title,message,created_by,sent_at,event_key)
                    VALUES (?,?,?,?,NOW(),?)
                    """,notice[0],notice[1],notice[2],created.get(2),run+notice[0]);
                db.update("""
                    INSERT INTO notification_recipients(notification_id,user_id,delivered_at)
                    SELECT notification_id,?,NOW() FROM notifications WHERE event_key=?
                    """,created.getFirst(),run+notice[0]);
            }
            db.update("""
                UPDATE meal_sessions SET start_time='00:00:01',qr_start_time='00:00:01',
                    end_time='23:59:59',qr_end_time='23:59:59' WHERE session_id=?
                """,sessions.getLast());
            var future=java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).plusWeeks(1);
            db.update("""
                INSERT INTO meal_sessions (meal_type_id,meal_date,start_time,end_time,selection_deadline,qr_start_time,qr_end_time)
                SELECT meal_type_id,?,default_start,default_end,?,default_start,default_end FROM meal_types WHERE meal_name='Lunch'
                """,future,future.atStartOfDay());
            sessions.add(db.queryForObject("SELECT session_id FROM meal_sessions JOIN meal_types USING(meal_type_id) WHERE meal_date=? AND meal_name='Lunch'",Long.class,future));
            var open=future.plusWeeks(1);
            db.update("""
                INSERT INTO meal_sessions(meal_type_id,meal_date,start_time,end_time,selection_deadline,qr_start_time,qr_end_time)
                SELECT meal_type_id,?,default_start,default_end,?,default_start,default_end FROM meal_types
                """,open,open.minusDays(1).atTime(21,30));
            sessions.addAll(db.queryForList("SELECT session_id FROM meal_sessions WHERE meal_date=?",Long.class,open));
            db.update("""
                INSERT INTO food_menus(session_id,food_items,publication_status,published_by,published_at)
                SELECT session_id,CASE meal_name WHEN 'Breakfast' THEN JSON_ARRAY('Dosa','Sambar')
                  WHEN 'Lunch' THEN JSON_ARRAY('Lemon rice','Raita') ELSE JSON_ARRAY('Chapati','Dal') END,
                  'PUBLISHED',?,NOW() FROM meal_sessions JOIN meal_types USING(meal_type_id) WHERE meal_date=?
                """,created.get(2),open);
            var process = new ProcessBuilder("node","src/test/browser/portal.cjs")
                    .redirectErrorStream(true).redirectOutput(new java.io.File("target/browser.log"));
            process.environment().keySet().removeIf(k -> k.startsWith("DB_") || k.startsWith("HOSTEL_")
                    || k.startsWith("FCM_") || k.equals("GOOGLE_APPLICATION_CREDENTIALS"));
            process.environment().put("BROWSER_PASSWORD",password);
            process.environment().put("BROWSER_RUN",run);
            process.environment().put("BROWSER_PORT",String.valueOf(port));
            process.environment().put("BROWSER_DATE",future.toString());
            process.environment().put("OPEN_DATE",open.toString());
            assertThat(process.start().waitFor()).isZero();
        } finally {
            // Only the temporary accounts created by this run, in the test schema.
            if (created.size()==3) {
                for (var actor:created) {
                    db.update("DELETE r FROM notification_recipients r JOIN notifications n USING(notification_id) WHERE n.created_by=?",actor);
                    db.update("DELETE FROM notifications WHERE created_by=?",actor);
                }
                created.addAll(db.queryForList("SELECT user_id FROM users WHERE email=?", Long.class,"new"+run+"@example.test"));
                created.addAll(db.queryForList("SELECT user_id FROM users WHERE email=?", Long.class,"walk"+run+"@example.test"));
            }
            for (var id : sessions) {
                for (String table : java.util.List.of("meal_attendance","qr_sessions","meal_selections","food_menus",
                        "food_wastage","feedback","meal_sessions")) {
                    db.update("DELETE FROM " + table + " WHERE session_id=?",id);
                }
            }
            for (var id : created) {
                db.update("DELETE c FROM complaints c JOIN students p USING(student_id) WHERE p.user_id=?",id);
                db.update("DELETE FROM audit_logs WHERE user_id=?",id);
                db.update("DELETE FROM students WHERE user_id=?",id);
                db.update("DELETE FROM staff WHERE user_id=?",id);
                accounts.deleteById(id);
            }
        }
    }

    private void addMeals(java.util.List<Long> users, java.util.List<Long> sessions) {
        long studentUser = users.get(0), staffUser = users.get(1), admin = users.get(2);
        db.update("""
            INSERT INTO students(user_id,roll_number,department,academic_year,hostel_name,room_number)
            VALUES (?,?,'MCA','2026','Jasmine Hall','204')
            """,studentUser,"MCA-"+studentUser);
        db.update("INSERT INTO staff(user_id,employee_id,designation) VALUES (?,?,'Cook')",staffUser,"EMP-"+staffUser);
        long student = db.queryForObject("SELECT student_id FROM students WHERE user_id=?",Long.class,studentUser);
        long staff = db.queryForObject("SELECT staff_id FROM staff WHERE user_id=?",Long.class,staffUser);
        for (int i=6; i>=0; i--) {
            for (String meal : java.util.List.of("Breakfast","Lunch","Dinner")) {
                if (i>0 && meal.equals("Breakfast") && i%2==0) continue;
                var date = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).minusDays(i);
                db.update("""
                    INSERT INTO meal_sessions (meal_type_id,meal_date,start_time,end_time,selection_deadline,
                        qr_start_time,qr_end_time,session_status)
                    SELECT meal_type_id,?,default_start,default_end,?,default_start,default_end,?
                    FROM meal_types WHERE meal_name=?
                    """,date,date.atStartOfDay(),i==0 && meal.equals("Dinner")?"ACTIVE":"CLOSED",meal);
                long id = db.queryForObject("""
                    SELECT session_id FROM meal_sessions JOIN meal_types USING(meal_type_id)
                    WHERE meal_date=? AND meal_name=?
                    """,Long.class,date,meal);
                sessions.add(id);
                String items = switch (meal) {
                    case "Breakfast" -> "[\"Idli\",\"Sambar\",\"Coconut chutney\"]";
                    case "Lunch" -> "[\"Rice\",\"Dal tadka\",\"Curd\"]";
                    default -> "[\"Chapati\",\"Paneer masala\",\"Salad\"]";
                };
                db.update("""
                    INSERT INTO food_menus(session_id,food_items,publication_status,published_by,published_at)
                    VALUES (?,?,'PUBLISHED',?,NOW())
                    """,id,items,admin);
                db.update("INSERT INTO meal_selections(student_id,session_id,selection_status) VALUES (?,?,'SELECTED')",student,id);
                if (i == 0 && meal.equals("Dinner")) continue;
                if ((i==2 || i==5) && meal.equals("Lunch")) {
                    db.update("INSERT INTO meal_attendance(student_id,session_id,collection_status) VALUES (?,?,'MISSED')",student,id);
                    continue;
                }
                db.update("""
                    INSERT INTO meal_attendance(student_id,session_id,collection_status,verification_method,
                        collected_at,verified_by,verification_reason)
                    SELECT ?,session_id,'COLLECTED','MANUAL',TIMESTAMP(meal_date,start_time),?,'Camera unavailable'
                    FROM meal_sessions WHERE session_id=?
                    """,student,staff,id);
                if (i!=0 || !meal.equals("Lunch"))
                    db.update("INSERT INTO feedback(student_id,session_id,rating) VALUES (?,?,?)",student,id,4+i%2);
                if (i==0 && meal.equals("Lunch")) continue;
                int leftover = 1+i%3;
                db.update("""
                    INSERT INTO food_wastage(session_id,prepared_quantity,distributed_quantity,leftover_quantity,recorded_by)
                    VALUES (?,10,?,?,?)
                    """,id,10-leftover,leftover,staff);
            }
        }
    }
}
