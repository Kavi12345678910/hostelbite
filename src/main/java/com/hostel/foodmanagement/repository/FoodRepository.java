package com.hostel.foodmanagement.repository;

import com.hostel.foodmanagement.dto.FoodEntry;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class FoodRepository {
    private final JdbcTemplate db;
    public FoodRepository(JdbcTemplate db) { this.db=db; }

    public record Meal(long id, LocalDate date, String meal, int selected, int collected, int missed,
                       int extra, BigDecimal prepared, BigDecimal distributed, BigDecimal leftover,
                       String remarks, long revision) {}

    private static final String CLOSED="""
        FROM meal_sessions m JOIN food_menus f USING(session_id)
        JOIN meal_types t USING(meal_type_id)
        LEFT JOIN food_wastage w USING(session_id)
        WHERE m.session_status='CLOSED' AND f.publication_status='PUBLISHED'
        """;

    // Count attendance independently of selections: manual walk-ins must not inflate demand.
    public List<Meal> meals(LocalDate from, LocalDate to, String meal) {
        return db.query("""
            SELECT m.session_id,m.meal_date,t.meal_name,
              (SELECT COUNT(*) FROM meal_selections s WHERE s.session_id=m.session_id AND s.selection_status='SELECTED'),
              (SELECT COUNT(*) FROM meal_attendance a WHERE a.session_id=m.session_id AND a.collection_status='COLLECTED'),
              (SELECT COUNT(*) FROM meal_attendance a WHERE a.session_id=m.session_id AND a.collection_status='MISSED'),
              (SELECT COUNT(*) FROM meal_attendance a WHERE a.session_id=m.session_id AND a.collection_status='COLLECTED'
                AND NOT EXISTS (SELECT 1 FROM meal_selections s WHERE s.session_id=a.session_id
                  AND s.student_id=a.student_id AND s.selection_status='SELECTED')),
              w.prepared_quantity,w.distributed_quantity,w.leftover_quantity,w.remarks,
              CASE WHEN w.wastage_id IS NULL THEN 0 ELSE 1+COALESCE(
                (SELECT MAX(log_id) FROM audit_logs WHERE entity_type='FOOD_WASTAGE' AND entity_id=w.wastage_id),0) END
            """+CLOSED+"""
            AND m.meal_date BETWEEN ? AND ? AND (?='' OR t.meal_name=?)
            ORDER BY m.meal_date,m.start_time
            """,(r,i)->new Meal(r.getLong(1),r.getObject(2,LocalDate.class),r.getString(3),
                r.getInt(4),r.getInt(5),r.getInt(6),r.getInt(7),r.getBigDecimal(8),r.getBigDecimal(9),
                r.getBigDecimal(10),r.getString(11),r.getLong(12)),
                from,to,meal,meal);
    }

    public List<String> types() {
        return db.queryForList("SELECT meal_name FROM meal_types ORDER BY default_start",String.class);
    }

    public record LockedEntry(Long id,long revision) {}

    public LockedEntry lock(FoodEntry entry) {
        var rows=db.queryForList("SELECT w.wastage_id "+CLOSED+
                " AND m.session_id=? AND m.meal_date=? FOR UPDATE",Long.class,entry.session(),entry.date());
        if (rows.isEmpty()) return null;
        Long id=rows.getFirst();
        // Lock the session before reading the current revision, including for a first entry.
        long revision=0;
        if (id!=null) {
            revision=1+db.queryForList("""
                SELECT log_id FROM audit_logs WHERE entity_type='FOOD_WASTAGE' AND entity_id=?
                ORDER BY log_id DESC LIMIT 1 FOR UPDATE
                """,Long.class,id).stream().findFirst().orElse(0L);
        }
        return new LockedEntry(id,revision);
    }

    public Long activeStaff(long user) {
        return db.queryForList("""
            SELECT staff_id FROM staff JOIN users USING(user_id)
            WHERE user_id=? AND role='STAFF' AND account_status='ACTIVE' FOR UPDATE
            """,Long.class,user).stream().findFirst().orElse(null);
    }

    public long save(long staff,Long id,FoodEntry entry) {
        var leftover=entry.prepared().subtract(entry.distributed());
        String notes=entry.remarks()==null?"":entry.remarks().strip();
        if (id==null) {
            db.update("""
                INSERT INTO food_wastage(session_id,prepared_quantity,distributed_quantity,leftover_quantity,recorded_by,remarks)
                VALUES (?,?,?,?,?,?)
                """,entry.session(),entry.prepared(),entry.distributed(),leftover,staff,notes);
            return db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
        }
        db.update("""
            UPDATE food_wastage SET prepared_quantity=?,distributed_quantity=?,leftover_quantity=?,recorded_by=?,remarks=?
            WHERE wastage_id=?
            """,entry.prepared(),entry.distributed(),leftover,staff,notes,id);
        return id;
    }
}
