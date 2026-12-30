package com.hostel.foodmanagement.repository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hostel.foodmanagement.dto.MealPlan;
import com.hostel.foodmanagement.dto.MealPlan.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class MenuRepository {
    private final JdbcTemplate db;
    private final ObjectMapper json;

    public MenuRepository(JdbcTemplate db,ObjectMapper json) {
        this.db=db;
        this.json=json;
    }

    private String unpack(String items) {
        if (items==null) return "";
        try { return String.join("\n",json.readValue(items,String[].class)); }
        catch (JsonProcessingException e) { throw new IllegalStateException("Invalid food list",e); }
    }

    public List<Map<String,Object>> defaults() {
        return db.queryForList("SELECT * FROM meal_types ORDER BY default_start");
    }

    public void defaults(Timing t) {
        db.update("""
            UPDATE meal_types SET default_start=?,default_end=?,selection_lead_minutes=?,
                reminder_minutes=?,reminders_enabled=? WHERE meal_type_id=?
            """,t.start(),t.end(),t.lead(),t.reminder(),t.enabled(),t.type());
    }

    // Lock the meal type too, so competing edits to a previously empty slot serialize.
    public List<MealPlan> day(LocalDate date,Long type,boolean lock) {
        String sql = """
            SELECT t.*,m.session_id,m.start_time,m.end_time,m.selection_deadline,m.qr_start_time,m.qr_end_time,
              m.session_status,f.publication_status,f.food_items,f.description,
              CONCAT_WS('/',m.session_id,m.updated_at,f.updated_at) AS revision
            FROM meal_types t LEFT JOIN meal_sessions m ON m.meal_type_id=t.meal_type_id AND m.meal_date=?
            LEFT JOIN food_menus f ON f.session_id=m.session_id
            WHERE (? IS NULL OR t.meal_type_id=?) ORDER BY COALESCE(m.start_time,t.default_start)
            """ + (lock ? " FOR UPDATE" : "");
        return db.query(sql,(rs,n)->{
            Long id=rs.getObject("session_id",Long.class);
            var start=rs.getObject(id==null?"default_start":"start_time",LocalTime.class);
            var end=rs.getObject(id==null?"default_end":"end_time",LocalTime.class);
            return new MealPlan(date,rs.getLong("meal_type_id"),rs.getString("meal_name"),id,start,end,
                id==null?date.atTime(start).minusMinutes(rs.getInt("selection_lead_minutes")):rs.getObject("selection_deadline",LocalDateTime.class),
                id==null?start:rs.getObject("qr_start_time",LocalTime.class),
                id==null?end:rs.getObject("qr_end_time",LocalTime.class),
                rs.getString("session_status"),rs.getString("publication_status"),unpack(rs.getString("food_items")),
                rs.getString("description"),rs.getString("revision"));
        },date,type,type);
    }

    public long schedule(Long id,Edit e) {
        if (id!=null) {
            db.update("""
                UPDATE meal_sessions SET start_time=?,end_time=?,selection_deadline=?,qr_start_time=?,qr_end_time=?,
                session_status='SCHEDULED' WHERE session_id=?
                """,e.start(),e.end(),e.deadline(),e.qrStart(),e.qrEnd(),id);
            return id;
        }
        db.update("""
            INSERT INTO meal_sessions(meal_type_id,meal_date,start_time,end_time,selection_deadline,qr_start_time,qr_end_time)
            VALUES (?,?,?,?,?,?,?)
            """,e.type(),e.date(),e.start(),e.end(),e.deadline(),e.qrStart(),e.qrEnd());
        return db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
    }

    public void menu(long id,List<String> items,String description) {
        try {
            String list=json.writeValueAsString(items);
            db.update("""
                INSERT INTO food_menus(session_id,food_items,description) VALUES (?,?,?)
                ON DUPLICATE KEY UPDATE food_items=?,description=?,publication_status='DRAFT',published_at=NULL,published_by=NULL
                """,id,list,description,list,description);
        } catch (JsonProcessingException e) { throw new IllegalArgumentException("Invalid menu items."); }
    }

    public void publish(long id,long actor) {
        db.update("UPDATE food_menus SET publication_status='PUBLISHED',published_at=NOW(6),published_by=? WHERE session_id=?",actor,id);
    }

    public void status(long id,String status) {
        db.update("UPDATE meal_sessions SET session_status=? WHERE session_id=?",status,id);
        if (status.equals("CANCELLED")) db.update("UPDATE food_menus SET publication_status='CANCELLED' WHERE session_id=?",id);
    }

    public void announce(long actor,String title,String message) {
        db.update("""
            INSERT INTO notifications(title,message,notification_type,created_by,sent_at)
            VALUES (?,?,'MENU_CHANGE',?,NOW())
            """,title,message,actor);
        long note=db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
        db.update("""
            INSERT INTO notification_recipients(notification_id,user_id,delivered_at)
            SELECT ?,user_id,NOW() FROM users WHERE role='STUDENT' AND account_status='ACTIVE'
            """,note);
    }
}
