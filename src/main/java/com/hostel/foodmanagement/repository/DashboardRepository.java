package com.hostel.foodmanagement.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class DashboardRepository {
    private final JdbcTemplate db;

    public DashboardRepository(JdbcTemplate db) {
        this.db = db;
    }

    public List<Map<String,Object>> studentMeals(long user, LocalDate day) {
        return db.queryForList("""
            SELECT t.meal_name AS meal, TIME_FORMAT(m.start_time,'%h:%i %p') AS starts,
                TIME_FORMAT(m.end_time,'%h:%i %p') AS ends,
                TIMESTAMP(m.meal_date,m.start_time) AS upcoming,m.meal_date AS day,
                IF(m.session_status='SCHEDULED' AND f.menu_id IS NOT NULL AND m.selection_deadline>NOW(6),1,0) AS open,
                f.food_items AS items, COALESCE(a.collection_status,s.selection_status,'NOT SELECTED') AS state
            FROM meal_types t
            LEFT JOIN meal_sessions m ON m.meal_type_id=t.meal_type_id AND m.meal_date=?
                AND m.session_status NOT IN ('CANCELLED','DISABLED')
                AND EXISTS (SELECT 1 FROM food_menus published WHERE published.session_id=m.session_id AND published.publication_status='PUBLISHED')
            LEFT JOIN food_menus f ON f.session_id=m.session_id AND f.publication_status='PUBLISHED'
            LEFT JOIN students u ON u.user_id=?
            LEFT JOIN meal_selections s ON s.student_id=u.student_id AND s.session_id=m.session_id
            LEFT JOIN meal_attendance a ON a.student_id=u.student_id AND a.session_id=m.session_id
            ORDER BY COALESCE(m.start_time,t.default_start)
            """, day, user);
    }

    public Map<String,Object> student(long id, LocalDate day) {
        return db.queryForMap("""
            SELECT s.roll_number, s.hostel_name, s.room_number,
                COUNT(a.attendance_id) AS total, COUNT(IF(a.collection_status='COLLECTED',1,NULL)) AS collected
            FROM users u LEFT JOIN students s ON u.user_id=s.user_id
            LEFT JOIN meal_attendance a ON a.student_id=s.student_id AND a.session_id IN
                (SELECT session_id FROM meal_sessions WHERE meal_date BETWEEN ? AND ?)
            WHERE u.user_id=? GROUP BY u.user_id,s.student_id
            """, day.withDayOfMonth(1), day, id);
    }

    public List<Map<String,Object>> inbox(long user) {
        return db.queryForList("""
            SELECT n.title, n.message FROM notification_recipients r JOIN notifications n USING(notification_id)
            WHERE r.user_id=? AND r.delivered_at <= NOW() AND n.scheduled_at <= NOW()
            ORDER BY r.delivered_at DESC LIMIT 4
            """, user);
    }

    // Aggregate independently to avoid multiplying attendance by the number of selections.
    public List<Map<String,Object>> demand(LocalDate day) {
        return db.queryForList("""
            SELECT t.meal_name AS meal, TIME_FORMAT(m.start_time,'%h:%i %p') AS starts,
                TIME_FORMAT(m.end_time,'%h:%i %p') AS ends, m.session_status AS state,
                (SELECT COUNT(*) FROM meal_selections s WHERE s.session_id=m.session_id
                    AND s.selection_status='SELECTED') AS demand,
                (SELECT COUNT(*) FROM meal_attendance a WHERE a.session_id=m.session_id
                    AND a.collection_status='COLLECTED') AS collected,
                (SELECT COUNT(*) FROM meal_selections s LEFT JOIN meal_attendance a USING(session_id,student_id)
                    WHERE s.session_id=m.session_id AND s.selection_status='SELECTED'
                    AND a.attendance_id IS NULL AND m.session_status IN ('ACTIVE','SCHEDULED')) AS pending
            FROM meal_types t LEFT JOIN meal_sessions m ON m.meal_type_id=t.meal_type_id
              AND m.meal_date=? AND m.session_status NOT IN ('CANCELLED','DISABLED')
              AND EXISTS (SELECT 1 FROM food_menus published WHERE published.session_id=m.session_id AND published.publication_status='PUBLISHED')
            ORDER BY COALESCE(m.start_time,t.default_start)
            """, day);
    }

    public Map<String,Object> summary(LocalDate from, LocalDate to) {
        return db.queryForMap("""
            SELECT (SELECT COUNT(*) FROM students) AS students,
             (SELECT COUNT(*) FROM users WHERE role='STAFF' AND account_status='ACTIVE') AS staff,
             (SELECT COUNT(*) FROM complaints WHERE status IN ('PENDING','IN_PROGRESS')) AS complaints,
             (SELECT ROUND(AVG(rating),1) FROM feedback JOIN meal_sessions USING(session_id)
                WHERE meal_date BETWEEN ? AND ?) AS rating,
             ROUND(100*SUM(leftover_quantity)/NULLIF(SUM(prepared_quantity),0),1) AS waste
            FROM food_wastage JOIN meal_sessions USING(session_id) WHERE meal_date BETWEEN ? AND ?
            """,from,to,from,to);
    }

    public List<Map<String,Object>> activity(boolean admin) {
        if (admin) return db.queryForList("""
            SELECT u.full_name AS person, REPLACE(LOWER(l.action),'_',' ') AS event,
                DATE_FORMAT(l.created_at,'%d %b · %H:%i') AS moment
            FROM audit_logs l LEFT JOIN users u USING(user_id) ORDER BY l.log_id DESC LIMIT 5
            """);
        return db.queryForList("""
            SELECT t.meal_name AS person, a.verification_method AS event,
                DATE_FORMAT(a.collected_at,'%d %b · %H:%i') AS moment
            FROM meal_attendance a JOIN meal_sessions m USING(session_id) JOIN meal_types t USING(meal_type_id)
            WHERE a.collection_status='COLLECTED' ORDER BY a.collected_at DESC LIMIT 5
            """);
    }

    public List<Map<String,Object>> trend(LocalDate from, LocalDate to) {
        return db.queryForList("""
            SELECT m.meal_date AS day,
              SUM((SELECT COUNT(*) FROM meal_selections s WHERE s.session_id=m.session_id
                AND s.selection_status='SELECTED')) AS demand,
              SUM((SELECT COUNT(*) FROM meal_attendance a WHERE a.session_id=m.session_id
                AND a.collection_status='COLLECTED')) AS collected,
              ROUND(100*SUM(w.leftover_quantity)/NULLIF(SUM(w.prepared_quantity),0),1) AS waste
            FROM meal_sessions m LEFT JOIN food_wastage w USING(session_id)
            WHERE m.meal_date BETWEEN ? AND ? AND m.session_status NOT IN ('CANCELLED','DISABLED')
              AND EXISTS (SELECT 1 FROM food_menus published WHERE published.session_id=m.session_id AND published.publication_status='PUBLISHED')
            GROUP BY m.meal_date ORDER BY m.meal_date
            """,from,to);
    }

    public List<Map<String,Object>> complaints() {
        return db.queryForList("SELECT REPLACE(status,'_',' ') AS state, COUNT(*) AS amount FROM complaints GROUP BY status");
    }
}
