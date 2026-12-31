package com.hostel.foodmanagement.repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class NotificationRepository {
    private final JdbcTemplate db;
    private final ApplicationEventPublisher events;

    public NotificationRepository(JdbcTemplate db,ApplicationEventPublisher events) {
        this.db=db;
        this.events=events;
    }

    public record Delivery(long id,LocalDateTime time) {}
    public record Meal(long id,String name,LocalDateTime deadline,LocalDateTime start,
                       LocalDateTime end,int lead) {}

    public List<Meal> due(LocalDateTime now,int deadlineMinutes) {
        return db.query("""
            SELECT m.session_id,t.meal_name,m.selection_deadline,TIMESTAMP(m.meal_date,m.start_time),
                   TIMESTAMP(m.meal_date,m.end_time),t.reminder_minutes
            FROM meal_sessions m JOIN meal_types t USING(meal_type_id) JOIN food_menus f USING(session_id)
            WHERE m.meal_date>=? AND t.reminders_enabled=1 AND f.publication_status='PUBLISHED'
              AND m.session_status IN ('SCHEDULED','ACTIVE') AND TIMESTAMP(m.meal_date,m.end_time)>?
              AND (m.selection_deadline BETWEEN ? AND ?
                   OR TIMESTAMP(m.meal_date,m.start_time)<=TIMESTAMPADD(MINUTE,t.reminder_minutes,?))
            ORDER BY m.session_id FOR UPDATE
            """,(r,i)->new Meal(r.getLong(1),r.getString(2),r.getObject(3,LocalDateTime.class),
                    r.getObject(4,LocalDateTime.class),r.getObject(5,LocalDateTime.class),r.getInt(6)),
                now.toLocalDate(),now,now,now.plusMinutes(deadlineMinutes),now);
    }

    private long insert(String title,String message,String type,Long actor,String key,LocalDateTime due,LocalDateTime sent) {
        db.update("""
            INSERT INTO notifications(title,message,notification_type,created_by,event_key,scheduled_at,sent_at)
            VALUES (?,?,?,?,?,?,?)
            """,title,message,type,actor,key,due,sent);
        return db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
    }

    // The caller holds the meal lock. Later ticks can reach new selections, never the same recipient twice.
    public void remind(Meal meal,String type,String title,String text,LocalDateTime target,
                       LocalDateTime scheduled,LocalDateTime now) {
        long session=meal.id();
        String key=type+":"+session+":"+meal.start().toLocalDate()+":"+target;
        Long note=db.queryForObject("SELECT MAX(notification_id) FROM notifications WHERE event_key=?",Long.class,key);
        String eligibility=type.equals("SELECTION_DEADLINE")?"s.selection_id IS NULL":"s.selection_status='SELECTED'";
        List<Long> users=db.queryForList("""
            SELECT p.user_id FROM students p JOIN users u USING(user_id)
            LEFT JOIN meal_selections s ON s.student_id=p.student_id AND s.session_id=?
            LEFT JOIN meal_attendance a ON a.student_id=p.student_id AND a.session_id=?
            LEFT JOIN notification_recipients r ON r.user_id=p.user_id AND r.notification_id=?
            WHERE u.account_status='ACTIVE' AND u.role='STUDENT' AND a.attendance_id IS NULL
              AND r.recipient_id IS NULL AND
            """+eligibility,Long.class,session,session,note);
        if (users.isEmpty()) return;
        long id=note==null?insert(title,text,type,null,key,scheduled,now):note;
        db.batchUpdate("INSERT INTO notification_recipients(notification_id,user_id,delivered_at) VALUES (?,?,?)",
                users,250,(ps,user)->{
                    ps.setLong(1,id);
                    ps.setLong(2,user);
                    ps.setObject(3,now);
                });
        events.publishEvent(new Delivery(id,now));
    }

    public void send(long actor,String type,String title,String message,String role,Long recipient,LocalDateTime now) {
        long id=insert(title,message,type,actor,null,now,now);
        int count=db.update("""
            INSERT INTO notification_recipients(notification_id,user_id,delivered_at)
            SELECT ?,user_id,? FROM users WHERE account_status='ACTIVE' AND role=?
            AND (? IS NULL OR user_id=?)
            """,id,now,role,recipient,recipient);
        if (count>0) events.publishEvent(new Delivery(id,now));
    }

    public Long staffUser(long staff) {
        return db.queryForObject("SELECT user_id FROM staff WHERE staff_id=?",Long.class,staff);
    }

    public record Item(long id,String title,String message,String type,boolean seen,LocalDateTime delivered,
                       String eventKey) {
        public LocalDate mealDate() {
            if (eventKey==null || !eventKey.matches("(SELECTION_DEADLINE|MEAL_SERVICE):\\d+:\\d{4}-\\d{2}-\\d{2}:.+"))
                return null;
            return LocalDate.parse(eventKey.split(":",4)[2]);
        }
        public String mealSession() { return mealDate()==null?null:eventKey.split(":",4)[1]; }
    }

    public List<Item> inbox(long user,boolean unread,String type,int page) {
        return db.query("""
            SELECT r.recipient_id,n.title,n.message,n.notification_type,r.read_status,r.delivered_at,n.event_key
            FROM notification_recipients r JOIN notifications n USING(notification_id)
            WHERE r.user_id=? AND r.delivered_at<=NOW(6) AND (?=FALSE OR r.read_status=FALSE)
              AND (?='' OR n.notification_type=?)
            ORDER BY r.delivered_at DESC,r.recipient_id DESC LIMIT 11 OFFSET ?
            """,(r,i)->new Item(r.getLong(1),r.getString(2),r.getString(3),r.getString(4),r.getBoolean(5),
                r.getObject(6,LocalDateTime.class),r.getString(7)),user,unread,type,type,10L*(page-1));
    }

    public long unread(long user) {
        return db.queryForObject("""
            SELECT COUNT(*) FROM notification_recipients
            WHERE user_id=? AND read_status=FALSE AND delivered_at<=NOW(6)
            """,Long.class,user);
    }

    public void mark(long user,long recipient,boolean seen) {
        db.update("""
            UPDATE notification_recipients SET read_status=?,read_at=IF(?,NOW(6),NULL)
            WHERE recipient_id=? AND user_id=? AND delivered_at<=NOW(6)
            """,seen,seen,recipient,user);
    }

    public void markAll(long user) {
        db.update("""
            UPDATE notification_recipients SET read_status=TRUE,read_at=NOW(6)
            WHERE user_id=? AND read_status=FALSE AND delivered_at<=NOW(6)
            """,user);
    }
}
