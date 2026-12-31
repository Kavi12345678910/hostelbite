package com.hostel.foodmanagement.repository;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class DeviceRepository {
    private final JdbcTemplate db;
    public DeviceRepository(JdbcTemplate db) { this.db=db; }

    public record Device(long user,String token) {}

    public void register(long user,String token) {
        db.update("""
            INSERT INTO device_tokens(user_id,fcm_token) VALUES (?,?)
            ON DUPLICATE KEY UPDATE user_id=?,updated_at=NOW(6)
            """,user,token,user);
    }

    public void remove(long user,String token) {
        db.update("DELETE FROM device_tokens WHERE user_id=? AND fcm_token=?",user,token);
    }

    public List<Device> devices(NotificationRepository.Delivery event) {
        return db.query("""
            SELECT d.user_id,d.fcm_token FROM notification_recipients r
            JOIN users u USING(user_id) JOIN device_tokens d USING(user_id)
            WHERE r.notification_id=? AND r.delivered_at=? AND u.account_status='ACTIVE' AND r.read_status=FALSE
            """,(r,i)->new Device(r.getLong(1),r.getString(2)),event.id(),event.time());
    }
}
