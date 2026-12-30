package com.hostel.foodmanagement.repository;

import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class MealRepository {
    private final JdbcTemplate db;
    public MealRepository(JdbcTemplate db) { this.db = db; }

    public Long studentId(long user) {
        return db.queryForObject("""
            SELECT MAX(student_id) FROM students JOIN users USING(user_id)
            WHERE user_id=? AND account_status='ACTIVE'
            """,Long.class,user);
    }

    public LocalDate nextDate(LocalDateTime now) {
        return db.queryForObject("""
            SELECT MIN(meal_date) FROM meal_sessions JOIN food_menus USING(session_id)
            WHERE session_status='SCHEDULED' AND publication_status='PUBLISHED' AND selection_deadline>?
            """,LocalDate.class,now);
    }

    public List<LocalDate> dates(LocalDate monday,LocalDateTime now) {
        return db.queryForList("""
            SELECT DISTINCT meal_date FROM meal_sessions JOIN food_menus USING(session_id)
            WHERE meal_date BETWEEN ? AND ? AND session_status='SCHEDULED'
            AND publication_status='PUBLISHED' AND selection_deadline>?
            """,LocalDate.class,monday,monday.plusDays(6),now);
    }

    public Map<Long,String> decisions(long student,LocalDate date) {
        Map<Long,String> result=new HashMap<>();
        db.query("""
            SELECT m.session_id,s.selection_status FROM meal_selections s JOIN meal_sessions m USING(session_id)
            WHERE s.student_id=? AND m.meal_date=?
            """,rs->{ result.put(rs.getLong(1),rs.getString(2)); },student,date);
        return result;
    }

    public LocalDateTime lockOpenSession(long id,LocalDate date) {
        var deadlines=db.queryForList("""
            SELECT m.selection_deadline FROM meal_sessions m JOIN food_menus f USING(session_id)
            WHERE m.session_id=? AND m.meal_date=? AND m.session_status='SCHEDULED'
                AND f.publication_status='PUBLISHED' FOR UPDATE
            """,LocalDateTime.class,id,date);
        return deadlines.isEmpty()?null:deadlines.getFirst();
    }

    public String lockChoice(long student,long session) {
        return db.queryForList("""
            SELECT selection_status FROM meal_selections WHERE student_id=? AND session_id=? FOR UPDATE
            """,String.class,student,session).stream().findFirst().orElse("NONE");
    }

    public void choose(long student,long session,String status) {
        db.update("""
            INSERT INTO meal_selections(student_id,session_id,selection_status) VALUES (?,?,?)
            ON DUPLICATE KEY UPDATE selection_status=?
            """,student,session,status,status);
    }

    public List<Map<String,Object>> history(long student,LocalDate first,LocalDate last,Long type) {
        return db.queryForList("""
            SELECT m.meal_date AS day,t.meal_name AS meal,s.selection_status AS choice,
                CASE WHEN m.session_status IN ('DISABLED','CANCELLED') THEN m.session_status
                ELSE COALESCE(a.collection_status,s.selection_status) END AS state,
                TIME_FORMAT(a.collected_at,'%h:%i %p') AS time,a.verification_method AS method
            FROM meal_sessions m JOIN meal_types t USING(meal_type_id)
            LEFT JOIN meal_selections s ON s.session_id=m.session_id AND s.student_id=?
            LEFT JOIN meal_attendance a ON a.session_id=m.session_id AND a.student_id=?
            WHERE m.meal_date BETWEEN ? AND ? AND (? IS NULL OR m.meal_type_id=?)
              AND (s.selection_id IS NOT NULL OR a.attendance_id IS NOT NULL)
            ORDER BY m.meal_date DESC,m.start_time
            """,student,student,first,last,type,type);
    }

    public List<Map<String,Object>> roster(LocalDate date,Long type) {
        return db.queryForList("""
            SELECT m.session_id AS id,t.meal_name AS meal,u.full_name AS name,p.roll_number AS roll,
                p.hostel_name AS hostel,p.room_number AS room,
                COALESCE(s.selection_status,'NOT_SELECTED') AS choice,
                CASE WHEN a.collection_status IS NOT NULL THEN a.collection_status
                     WHEN s.selection_status='SELECTED' THEN 'PENDING' ELSE 'NOT_DUE' END AS state,
                a.verification_method AS method,TIME_FORMAT(a.collected_at,'%h:%i %p') AS time,
                verifier.full_name AS operator_name,a.verification_reason AS reason
            FROM meal_sessions m JOIN meal_types t USING(meal_type_id)
            JOIN food_menus f USING(session_id) CROSS JOIN students p JOIN users u ON p.user_id=u.user_id
            LEFT JOIN meal_selections s ON s.student_id=p.student_id AND s.session_id=m.session_id
            LEFT JOIN meal_attendance a ON a.student_id=p.student_id AND a.session_id=m.session_id
            LEFT JOIN qr_sessions qr ON qr.qr_id=a.qr_id
            LEFT JOIN staff operator_staff ON operator_staff.staff_id=COALESCE(a.verified_by,qr.generated_by)
            LEFT JOIN users verifier ON verifier.user_id=operator_staff.user_id
            WHERE m.meal_date=? AND (? IS NULL OR m.meal_type_id=?)
              AND f.publication_status='PUBLISHED' AND m.session_status NOT IN ('CANCELLED','DISABLED')
              AND ((u.account_status='ACTIVE' AND u.created_at<=TIMESTAMP(m.meal_date,m.end_time))
                   OR s.selection_id IS NOT NULL OR a.attendance_id IS NOT NULL)
            ORDER BY m.start_time,u.full_name,p.roll_number
            """,date,type,type);
    }

    public List<Long> due(LocalDateTime now) {
        return db.queryForList("""
            SELECT m.session_id FROM meal_sessions m JOIN food_menus f USING(session_id)
            WHERE m.session_status IN ('SCHEDULED','ACTIVE') AND f.publication_status='PUBLISHED'
            AND m.meal_date<=? AND TIMESTAMP(m.meal_date,m.start_time)<=?
            AND (m.session_status='SCHEDULED' OR TIMESTAMP(m.meal_date,m.end_time)<=?)
            """,Long.class,now.toLocalDate(),now,now);
    }

    public void advance(long id,LocalDateTime now) {
        // Serialize with selection and collection writers. Recheck the schedule after taking the lock.
        var ends=db.queryForList("""
            SELECT TIMESTAMP(m.meal_date,m.end_time) FROM meal_sessions m JOIN food_menus f USING(session_id)
            WHERE m.session_id=? AND m.session_status IN ('SCHEDULED','ACTIVE') AND f.publication_status='PUBLISHED'
              AND TIMESTAMP(m.meal_date,m.start_time)<=? FOR UPDATE
            """,LocalDateTime.class,id,now);
        if (ends.isEmpty()) return;
        boolean closed=!now.isBefore(ends.getFirst());
        if (closed) {
            db.update("""
                INSERT INTO meal_attendance(student_id,session_id,collection_status)
                SELECT s.student_id,s.session_id,'MISSED' FROM meal_selections s
                LEFT JOIN meal_attendance a USING(student_id,session_id)
                WHERE s.session_id=? AND s.selection_status='SELECTED' AND a.attendance_id IS NULL
                """,id);
        }
        db.update("UPDATE meal_sessions SET session_status=? WHERE session_id=?",closed?"CLOSED":"ACTIVE",id);
    }
}
