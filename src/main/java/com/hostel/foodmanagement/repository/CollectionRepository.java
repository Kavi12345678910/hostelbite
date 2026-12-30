package com.hostel.foodmanagement.repository;

import java.time.*;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class CollectionRepository {
    private final JdbcTemplate db;
    public CollectionRepository(JdbcTemplate db) { this.db=db; }

    public record Window(long id,String meal,LocalDateTime start,LocalDateTime end,
                         LocalDateTime serviceStart,LocalDateTime serviceEnd) {}
    public record Resident(long id,String name,String roll,String choice) {
        public boolean selected() { return "SELECTED".equals(choice); }
    }
    private static final String WINDOWS="""
        SELECT m.session_id,t.meal_name,TIMESTAMP(m.meal_date,m.qr_start_time),
               TIMESTAMP(m.meal_date,m.qr_end_time),TIMESTAMP(m.meal_date,m.start_time),
               TIMESTAMP(m.meal_date,m.end_time)
        FROM meal_sessions m JOIN meal_types t USING(meal_type_id) JOIN food_menus f USING(session_id)
        WHERE m.session_status IN ('SCHEDULED','ACTIVE') AND f.publication_status='PUBLISHED'
        """;
    private static final RowMapper<Window> WINDOW=(r,i)->new Window(r.getLong(1),r.getString(2),
            r.getObject(3,LocalDateTime.class),r.getObject(4,LocalDateTime.class),
            r.getObject(5,LocalDateTime.class),r.getObject(6,LocalDateTime.class));

    public List<Window> today(LocalDate date) {
        return db.query(WINDOWS+" AND m.meal_date=? ORDER BY m.start_time",WINDOW,date);
    }

    public Window lock(long session) {
        return db.query(WINDOWS+" AND m.session_id=? FOR UPDATE",WINDOW,session).stream()
                .findFirst().orElseThrow(()->new IllegalArgumentException("Meal unavailable. Refresh the page."));
    }

    public long staff(long user) {
        return db.queryForList("""
            SELECT staff_id FROM staff JOIN users USING(user_id)
            WHERE user_id=? AND account_status='ACTIVE' FOR SHARE
            """,Long.class,user).stream().findFirst()
                .orElseThrow(()->new IllegalArgumentException("Active staff profile required."));
    }

    private static final String PENDING="""
        SELECT p.student_id,u.full_name,p.roll_number,COALESCE(s.selection_status,'NOT SELECTED')
        FROM students p JOIN users u USING(user_id)
        LEFT JOIN meal_selections s ON s.student_id=p.student_id AND s.session_id=?
        LEFT JOIN meal_attendance a ON a.student_id=p.student_id AND a.session_id=?
        WHERE u.role='STUDENT' AND u.account_status='ACTIVE'
        AND a.attendance_id IS NULL
        """;
    private static final RowMapper<Resident> RESIDENT=(r,i)->
            new Resident(r.getLong(1),r.getString(2),r.getString(3),r.getString(4));

    public List<Resident> pending(long session,Long user) {
        return db.query(PENDING+" AND (? IS NULL OR u.user_id=?) ORDER BY u.full_name",
                RESIDENT,session,session,user,user);
    }

    public Resident eligible(long session,long user,Long student) {
        return db.query(PENDING+" AND IF(? IS NULL,u.user_id=?,p.student_id=?) FOR UPDATE",
                RESIDENT,session,session,student,user,student)
                .stream().findFirst().orElseThrow(()->new IllegalArgumentException(
                        "Already collected or student account is inactive."));
    }

    public void changeWindow(long session,LocalDateTime start,LocalDateTime end,LocalDateTime now) {
        db.update("UPDATE meal_sessions SET qr_start_time=?,qr_end_time=? WHERE session_id=?",
                start.toLocalTime(),end.toLocalTime(),session);
        // Never resurrect a previously expired or revoked code.
        if (!end.isAfter(now) || start.isAfter(now)) revoke(session,null,now);
        else db.update("""
            UPDATE qr_sessions SET expires_at=? WHERE active_session=? AND expires_at>?
            """,end,session,now);
    }

    public Long activeCode(long session,LocalDateTime now) {
        return db.queryForObject("SELECT MAX(qr_id) FROM qr_sessions WHERE active_session=? AND expires_at>?",
                Long.class,session,now);
    }

    public void expire(LocalDateTime now) {
        db.update("""
            UPDATE qr_sessions SET qr_status='EXPIRED', deactivated_at=?
            WHERE qr_status='ACTIVE' AND expires_at<=?
            """,now,now);
    }

    public int revoke(long session,Long id,LocalDateTime now) {
        return db.update("""
            UPDATE qr_sessions SET qr_status=IF(expires_at<=?,'EXPIRED','REVOKED'),deactivated_at=?
            WHERE active_session=? AND (? IS NULL OR qr_id=?)
            """,now,now,session,id,id);
    }

    public long record(long session,long staff,byte[] hash,LocalDateTime now,LocalDateTime end,boolean singleUse) {
        db.update("""
            INSERT INTO qr_sessions(session_id,generated_by,token_hash,generated_at,expires_at,qr_status,deactivated_at)
            VALUES (?,?,?,?,?,?,?)
            """,session,staff,hash,now,end,singleUse?"REVOKED":"ACTIVE",singleUse?now:null);
        return db.queryForObject("SELECT qr_id FROM qr_sessions WHERE token_hash=?",Long.class,hash);
    }

    public long counter(long session,byte[] hash,LocalDateTime now) {
        return db.queryForList("""
            SELECT qr_id FROM qr_sessions WHERE active_session=? AND token_hash=?
            AND generated_at<=? AND expires_at>? FOR UPDATE
            """,Long.class,session,hash,now,now).stream().findFirst()
                .orElseThrow(()->new IllegalArgumentException("Invalid or expired counter code. Scan the latest code."));
    }

    public void collect(long session,long student,Long qr,Long staff,String reason,LocalDateTime now) {
        db.update("""
            INSERT INTO meal_attendance(session_id,student_id,collection_status,verification_method,
                collected_at,qr_id,verified_by,verification_reason) VALUES (?,?,'COLLECTED',?,?,?,?,?)
            """,session,student,qr==null?"MANUAL":"QR",now,qr,staff,reason);
    }

    public List<java.util.Map<String,Object>> recent(long session) {
        return db.queryForList("""
            SELECT p.roll_number AS roll,u.full_name AS name,a.verification_method AS method,
                   TIME_FORMAT(a.collected_at,'%H:%i:%s') AS moment,a.verification_reason AS reason
            FROM meal_attendance a JOIN students p USING(student_id) JOIN users u USING(user_id)
            WHERE session_id=? AND a.collection_status='COLLECTED'
            ORDER BY collected_at DESC LIMIT 10
            """,session);
    }
}
