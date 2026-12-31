package com.hostel.foodmanagement.repository;

import com.hostel.foodmanagement.dto.DiningForms.*;
import com.hostel.foodmanagement.entity.Account;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class DiningRepository {
    private final JdbcTemplate db;
    public DiningRepository(JdbcTemplate db) { this.db=db; }

    public long create(long student,Complaint form) {
        db.update("""
            INSERT INTO complaints(student_id,category,subject,description) VALUES (?,?,?,?)
            """,student,form.category(),form.subject().strip(),form.description().strip());
        return db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
    }

    private static final String VERSION="""
        COALESCE((SELECT MAX(log_id) FROM audit_logs
            WHERE entity_type='COMPLAINT' AND entity_id=c.complaint_id),0)
        """;

    public List<Map<String,Object>> tickets(Account account,String status,String category,String search,long offset) {
        String scope=switch(account.getRole()) {
            case STUDENT -> "p.user_id=?";
            case STAFF -> "s.user_id=?";
            case ADMIN -> "? IS NOT NULL";
        };
        return db.queryForList("""
            SELECT c.complaint_id AS id,c.subject,c.description,c.category,c.status,c.admin_response AS reply,
                   c.assigned_staff_id AS assigned,u.full_name AS author,p.roll_number AS roll,
                   v.full_name AS assignee,DATE_FORMAT(c.created_at,'%d %b %Y · %h:%i %p') AS opened,
                   DATE_FORMAT(c.resolved_at,'%d %b %Y · %h:%i %p') AS closed,
            """+VERSION+" AS revision "+"""
            FROM complaints c JOIN students p ON p.student_id=c.student_id JOIN users u ON u.user_id=p.user_id
            LEFT JOIN staff s ON s.staff_id=c.assigned_staff_id LEFT JOIN users v ON v.user_id=s.user_id
            WHERE
            """+scope+"""
             AND (?='' OR c.status=?) AND (?='' OR c.category=?)
             AND (LOCATE(?,c.subject)>0 OR CAST(c.complaint_id AS CHAR)=?)
            ORDER BY c.complaint_id DESC LIMIT 11 OFFSET ?
            """,account.getUserId(),status,status,category,category,search,search,offset);
    }

    public List<Map<String,Object>> staff() {
        return db.queryForList("""
            SELECT staff_id AS id,full_name AS name,employee_id AS code FROM staff JOIN users USING(user_id)
            WHERE account_status='ACTIVE' ORDER BY full_name
            """);
    }

    public long update(long id,Response form) {
        var rows=db.queryForList("SELECT c.status,p.user_id,"+VERSION+" AS revision "+"""
            FROM complaints c JOIN students p USING(student_id) WHERE c.complaint_id=? FOR UPDATE
            """,id);
        if (rows.isEmpty()) throw new IllegalArgumentException("Complaint not found.");
        var row=rows.getFirst();
        if (List.of("RESOLVED","REJECTED").contains(row.get("status")))
            throw new IllegalArgumentException("This complaint is already closed.");
        if (((Number)row.get("revision")).longValue()!=form.revision())
            throw new IllegalArgumentException("Another administrator updated this complaint. Review the latest response.");
        if (form.assigned()!=null && db.queryForList("""
                SELECT staff_id FROM staff JOIN users USING(user_id)
                WHERE staff_id=? AND account_status='ACTIVE' FOR SHARE
                """,Long.class,form.assigned()).isEmpty())
            throw new IllegalArgumentException("Choose an active staff member.");
        db.update("""
            UPDATE complaints SET status=?,assigned_staff_id=?,admin_response=?,
                resolved_at=IF(?='IN_PROGRESS',NULL,NOW(6)) WHERE complaint_id=?
            """,form.status(),form.assigned(),form.response().strip(),form.status(),id);
        return ((Number)row.get("user_id")).longValue();
    }

    public void notifyStudent(long actor,long recipient,long id,String state) {
        db.update("""
            INSERT INTO notifications(title,message,notification_type,created_by,sent_at)
            VALUES (?,?,'COMPLAINT_UPDATE',?,NOW(6))
            ""","Complaint #"+id,"Status: "+state.replace('_',' ').toLowerCase(Locale.ROOT)
                +". Open Complaints to read the reply.",actor);
        db.update("""
            INSERT INTO notification_recipients(notification_id,user_id,delivered_at)
            VALUES (LAST_INSERT_ID(),?,NOW(6))
            """,recipient);
    }

    public List<Map<String,Object>> unreviewed(long student) {
        return db.queryForList("""
            SELECT a.session_id AS id, t.meal_name AS meal,m.meal_date AS day
            FROM meal_attendance a JOIN meal_sessions m USING(session_id) JOIN meal_types t USING(meal_type_id)
            LEFT JOIN feedback f USING(student_id,session_id)
            WHERE a.student_id=? AND a.collection_status='COLLECTED' AND f.feedback_id IS NULL
            ORDER BY m.meal_date DESC,m.start_time DESC
            """,student);
    }

    public long rate(long student,Review form) {
        int count=db.update("""
            INSERT INTO feedback(student_id,session_id,rating,comments)
            SELECT student_id,session_id,?,? FROM meal_attendance
            WHERE student_id=? AND session_id=? AND collection_status='COLLECTED'
            """,form.rating(),Objects.toString(form.comments(),"").strip(),student,form.session());
        if (count!=1) throw new IllegalArgumentException("You can only rate a meal you collected.");
        return db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
    }

    private static final String REVIEWS="""
        FROM feedback f JOIN meal_sessions m USING(session_id) JOIN meal_types t USING(meal_type_id)
        WHERE (? IS NULL OR f.student_id=?) AND m.meal_date BETWEEN ? AND ?
          AND (? IS NULL OR t.meal_type_id=?)
        """;

    public List<Map<String,Object>> reviews(Long student,LocalDate from,LocalDate until,Long type,long offset) {
        return db.queryForList("""
            SELECT f.rating,f.comments,m.meal_date AS day,t.meal_name AS meal
            """+REVIEWS+" ORDER BY f.feedback_id DESC LIMIT 11 OFFSET ?",
            student,student,from,until,type,type,offset);
    }

    public List<Map<String,Object>> scores(Long student,LocalDate from,LocalDate until,Long type) {
        return db.queryForList("SELECT t.meal_name AS meal,f.rating,COUNT(*) AS amount "+REVIEWS+
                " GROUP BY t.meal_name,f.rating ORDER BY MIN(t.default_start)",
                student,student,from,until,type,type);
    }
}
