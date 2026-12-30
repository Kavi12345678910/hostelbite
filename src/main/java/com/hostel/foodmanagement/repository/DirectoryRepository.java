package com.hostel.foodmanagement.repository;

import com.hostel.foodmanagement.dto.PersonForm;
import com.hostel.foodmanagement.entity.Account.Role;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class DirectoryRepository {
    private final JdbcTemplate db;
    private static final String PROFILES = """
        FROM users u LEFT JOIN students s USING(user_id) LEFT JOIN staff f USING(user_id)
        """;
    private static final String COLUMNS = """
        SELECT u.user_id AS id,u.email,u.phone,u.full_name AS fullName,u.account_status AS status,
        COALESCE(s.roll_number,f.employee_id) AS code,s.department,s.hostel_name AS hostel,
        s.room_number AS room,s.academic_year AS year,f.designation
        """;

    public DirectoryRepository(JdbcTemplate db) { this.db = db; }

    public Map<String,Object> person(long id, Role role) {
        return db.queryForMap(COLUMNS + PROFILES + " WHERE u.user_id=? AND u.role=?",id,role.name());
    }

    public Map<String,Object> search(Role role, String q, String hostel, String department, String status, int page) {
        String sql = PROFILES + """
            WHERE u.role=? AND (LOCATE(?,u.full_name)>0 OR LOCATE(?,u.email)>0 OR LOCATE(?,COALESCE(s.roll_number,f.employee_id))>0)
            AND (?='' OR s.hostel_name=?) AND (?='' OR s.department=?) AND (?='' OR u.account_status=?)
            """;
        var args = new ArrayList<Object>(List.of(role.name(), q,q,q, hostel,hostel, department,department, status,status));
        int total = db.queryForObject("SELECT COUNT(*) " + sql,Integer.class,args.toArray());
        int pages = Math.max(1,(total+9)/10);
        page = Math.max(1,Math.min(page,pages));
        args.add((page-1)*10);
        var rows = db.queryForList(COLUMNS + sql + " ORDER BY u.full_name,u.user_id LIMIT 10 OFFSET ?",args.toArray());
        return Map.of("rows",rows,"total",total,"page",page,"pages",pages,
                "hostels",db.queryForList("SELECT DISTINCT hostel_name FROM students ORDER BY 1",String.class),
                "departments",db.queryForList("SELECT DISTINCT department FROM students ORDER BY 1",String.class));
    }

    public void saveDetails(long id, Role role, PersonForm p, boolean create) {
        db.update("UPDATE users SET full_name=?,email=?,phone=?,account_status=? WHERE user_id=? AND role=?",
                p.fullName().strip(),p.email(),p.phone(),p.status().name(),id,role.name());
        if (role == Role.STUDENT) {
            db.update(create ? """
                INSERT INTO students(roll_number,department,academic_year,hostel_name,room_number,user_id)
                VALUES (?,?,?,?,?,?)
                """ : "UPDATE students SET roll_number=?,department=?,academic_year=?,hostel_name=?,room_number=? WHERE user_id=?",
                p.code().strip(),p.department().strip(),p.year().strip(),p.hostel().strip(),p.room().strip(),id);
        } else {
            db.update(create ? "INSERT INTO staff(employee_id,designation,user_id) VALUES (?,?,?)"
                    : "UPDATE staff SET employee_id=?,designation=? WHERE user_id=?", p.code().strip(),p.designation().strip(),id);
        }
    }

    public List<Map<String,Object>> history(long id, Role role) {
        String join = role == Role.STUDENT ? """
                FROM students p JOIN (
                    SELECT student_id,session_id FROM meal_selections
                    UNION SELECT student_id,session_id FROM meal_attendance
                ) entries ON entries.student_id=p.student_id
                JOIN meal_sessions m ON m.session_id=entries.session_id
                LEFT JOIN meal_attendance a ON a.student_id=p.student_id AND a.session_id=m.session_id
                LEFT JOIN meal_selections s ON s.student_id=p.student_id AND s.session_id=m.session_id
                """ : """
                FROM meal_attendance a LEFT JOIN qr_sessions qr ON qr.qr_id=a.qr_id
                JOIN staff p ON p.staff_id=COALESCE(a.verified_by,qr.generated_by)
                JOIN meal_sessions m ON m.session_id=a.session_id
                LEFT JOIN meal_selections s ON s.student_id=a.student_id AND s.session_id=m.session_id
                """;
        return db.queryForList("""
            SELECT m.meal_date AS day,t.meal_name AS meal,COALESCE(a.collection_status,s.selection_status) AS state,
            a.collected_at AS collected,a.verification_method AS method,a.verification_reason AS reason
            """ + join + """
            JOIN meal_types t ON t.meal_type_id=m.meal_type_id
            WHERE p.user_id=? AND (a.attendance_id IS NOT NULL OR s.selection_id IS NOT NULL)
            ORDER BY m.meal_date DESC,m.start_time DESC
            """,id);
    }

    public void password(long id, String hash, boolean temporary, String prior) {
        int changed = db.update("""
            UPDATE users SET password_hash=?,password_change_required=?,failed_login_attempts=0,locked_until=NULL
            WHERE user_id=? AND BINARY password_hash=?
            """, hash,temporary,id,prior);
        if (changed != 1) throw new IllegalArgumentException("Account changed. Please sign in again.");
    }

    public void phone(long id, String phone) {
        db.update("UPDATE users SET phone=? WHERE user_id=?",phone,id);
    }

    public void audit(long actor, String action, String entity, long target) {
        db.update("INSERT INTO audit_logs(user_id,action,entity_type,entity_id) VALUES (?,?,?,?)",actor,action,entity,target);
    }
}
