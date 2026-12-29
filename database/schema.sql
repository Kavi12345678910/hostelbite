-- Run as a schema owner, not as the web application. No tables are dropped.
CREATE DATABASE IF NOT EXISTS hostel_food_management
    CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE hostel_food_management;
SET time_zone = '+05:30';

CREATE TABLE IF NOT EXISTS users (
    user_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    full_name VARCHAR(150) NOT NULL,
    email VARCHAR(254) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    phone VARCHAR(20),
    role ENUM('STUDENT','STAFF','ADMIN') NOT NULL,
    account_status ENUM('ACTIVE','INACTIVE') NOT NULL DEFAULT 'ACTIVE',
    failed_login_attempts INT UNSIGNED NOT NULL DEFAULT 0,
    locked_until DATETIME(6),
    password_change_required BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    INDEX idx_role_status (role, account_status),
    INDEX idx_user_name (full_name)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS students (
    student_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL UNIQUE,
    roll_number VARCHAR(50) NOT NULL UNIQUE,
    department VARCHAR(100) NOT NULL,
    academic_year VARCHAR(30) NOT NULL,
    hostel_name VARCHAR(100) NOT NULL,
    room_number VARCHAR(20) NOT NULL,
    FOREIGN KEY (user_id) REFERENCES users(user_id),
    INDEX idx_hostel_department (hostel_name, department)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS staff (
    staff_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL UNIQUE,
    employee_id VARCHAR(50) NOT NULL UNIQUE,
    designation VARCHAR(100) NOT NULL,
    FOREIGN KEY (user_id) REFERENCES users(user_id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS meal_types (
    meal_type_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    meal_name VARCHAR(50) NOT NULL UNIQUE,
    default_start TIME NOT NULL,
    default_end TIME NOT NULL,
    selection_lead_minutes INT UNSIGNED NOT NULL,
    reminder_minutes INT UNSIGNED NOT NULL DEFAULT 30,
    reminders_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    CHECK (default_start < default_end)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS meal_sessions (
    session_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    meal_type_id BIGINT NOT NULL,
    meal_date DATE NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    selection_deadline DATETIME(6) NOT NULL,
    qr_start_time TIME NOT NULL,
    qr_end_time TIME NOT NULL,
    session_status ENUM('SCHEDULED','ACTIVE','CLOSED','DISABLED','CANCELLED') NOT NULL DEFAULT 'SCHEDULED',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    UNIQUE (meal_date, meal_type_id),
    FOREIGN KEY (meal_type_id) REFERENCES meal_types(meal_type_id),
    CHECK (selection_deadline <= TIMESTAMP(meal_date, start_time)),
    CHECK (start_time >= '00:00:00' AND end_time < '24:00:00'
           AND start_time <= qr_start_time AND qr_start_time < qr_end_time AND qr_end_time <= end_time),
    INDEX idx_session_closure (session_status, meal_date, end_time),
    INDEX idx_deadline (selection_deadline)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS food_menus (
    menu_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    session_id BIGINT NOT NULL UNIQUE,
    food_items JSON NOT NULL,
    description TEXT,
    publication_status ENUM('DRAFT','PUBLISHED','CANCELLED') NOT NULL DEFAULT 'DRAFT',
    published_by BIGINT,
    published_at DATETIME(6),
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    FOREIGN KEY (session_id) REFERENCES meal_sessions(session_id),
    FOREIGN KEY (published_by) REFERENCES users(user_id),
    CHECK (JSON_TYPE(food_items) = 'ARRAY' AND JSON_LENGTH(food_items) > 0),
    CHECK (publication_status <> 'PUBLISHED' OR (published_by IS NOT NULL AND published_at IS NOT NULL))
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS meal_selections (
    selection_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    student_id BIGINT NOT NULL,
    session_id BIGINT NOT NULL,
    selection_status ENUM('SELECTED','SKIPPED') NOT NULL,
    selected_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    UNIQUE (student_id, session_id),
    FOREIGN KEY (student_id) REFERENCES students(student_id),
    FOREIGN KEY (session_id) REFERENCES meal_sessions(session_id),
    INDEX idx_meal_demand (session_id, selection_status)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS qr_sessions (
    qr_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    session_id BIGINT NOT NULL,
    token_hash BINARY(32) NOT NULL UNIQUE,
    generated_by BIGINT NOT NULL,
    generated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    expires_at DATETIME(6) NOT NULL,
    qr_status ENUM('ACTIVE','EXPIRED','REVOKED') NOT NULL,
    deactivated_at DATETIME(6),
    -- NULL permits multiple historical codes but only one active code per meal.
    active_session BIGINT GENERATED ALWAYS AS (IF(qr_status='ACTIVE', session_id, NULL)) STORED UNIQUE,
    UNIQUE (qr_id, session_id),
    FOREIGN KEY (session_id) REFERENCES meal_sessions(session_id),
    FOREIGN KEY (generated_by) REFERENCES staff(staff_id),
    CHECK (expires_at > generated_at),
    INDEX idx_qr_expiry (qr_status, expires_at)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS meal_attendance (
    attendance_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    student_id BIGINT NOT NULL,
    session_id BIGINT NOT NULL,
    collection_status ENUM('COLLECTED','MISSED') NOT NULL,
    verification_method ENUM('QR','MANUAL'),
    collected_at DATETIME(6),
    verified_by BIGINT,
    verification_reason VARCHAR(500),
    qr_id BIGINT,
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    UNIQUE (student_id, session_id),
    FOREIGN KEY (student_id) REFERENCES students(student_id),
    FOREIGN KEY (session_id) REFERENCES meal_sessions(session_id),
    FOREIGN KEY (verified_by) REFERENCES staff(staff_id),
    FOREIGN KEY (qr_id, session_id) REFERENCES qr_sessions(qr_id, session_id),
    CHECK (
        (collection_status='MISSED' AND collected_at IS NULL AND verification_method IS NULL
            AND verified_by IS NULL AND qr_id IS NULL)
        OR (collection_status='COLLECTED' AND collected_at IS NOT NULL AND verification_method IS NOT NULL
            AND ((verification_method='QR' AND qr_id IS NOT NULL AND verified_by IS NULL)
                OR (verification_method='MANUAL' AND qr_id IS NULL AND verified_by IS NOT NULL
                    AND CHAR_LENGTH(TRIM(COALESCE(verification_reason,''))) > 0)))
    ),
    INDEX idx_collection (session_id, collection_status),
    INDEX idx_verifier (verified_by, collected_at)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS complaints (
    complaint_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    student_id BIGINT NOT NULL,
    category VARCHAR(80) NOT NULL,
    subject VARCHAR(200) NOT NULL,
    description TEXT NOT NULL,
    status ENUM('PENDING','IN_PROGRESS','RESOLVED','REJECTED') NOT NULL DEFAULT 'PENDING',
    assigned_staff_id BIGINT,
    admin_response TEXT,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    resolved_at DATETIME(6),
    FOREIGN KEY (student_id) REFERENCES students(student_id),
    FOREIGN KEY (assigned_staff_id) REFERENCES staff(staff_id),
    INDEX idx_complaint_queue (status, category, created_at)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS feedback (
    feedback_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    student_id BIGINT NOT NULL,
    session_id BIGINT NOT NULL,
    rating TINYINT NOT NULL,
    comments TEXT,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE (student_id, session_id),
    FOREIGN KEY (student_id) REFERENCES students(student_id),
    FOREIGN KEY (session_id) REFERENCES meal_sessions(session_id),
    CHECK (rating BETWEEN 1 AND 5),
    INDEX idx_session_rating (session_id, rating)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS food_wastage (
    wastage_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    session_id BIGINT NOT NULL UNIQUE,
    prepared_quantity DECIMAL(10,3) NOT NULL,
    distributed_quantity DECIMAL(10,3) NOT NULL,
    leftover_quantity DECIMAL(10,3) NOT NULL,
    recorded_by BIGINT NOT NULL,
    remarks TEXT,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (session_id) REFERENCES meal_sessions(session_id),
    FOREIGN KEY (recorded_by) REFERENCES staff(staff_id),
    CHECK (prepared_quantity >= 0 AND distributed_quantity >= 0 AND leftover_quantity >= 0),
    CHECK (distributed_quantity + leftover_quantity = prepared_quantity)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS notifications (
    notification_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    title VARCHAR(200) NOT NULL,
    message TEXT NOT NULL,
    notification_type VARCHAR(50) NOT NULL,
    created_by BIGINT,
    scheduled_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    event_key VARCHAR(190) UNIQUE,
    sent_at DATETIME(6),
    FOREIGN KEY (created_by) REFERENCES users(user_id),
    INDEX idx_due (sent_at, scheduled_at)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS notification_recipients (
    recipient_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    notification_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    read_status BOOLEAN NOT NULL DEFAULT FALSE,
    read_at DATETIME(6),
    delivered_at DATETIME(6),
    UNIQUE (notification_id, user_id),
    FOREIGN KEY (notification_id) REFERENCES notifications(notification_id),
    FOREIGN KEY (user_id) REFERENCES users(user_id),
    INDEX idx_inbox (user_id, read_status, delivered_at)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS device_tokens (
    token_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    fcm_token VARCHAR(2048) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    FOREIGN KEY (user_id) REFERENCES users(user_id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS audit_logs (
    log_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT,
    action VARCHAR(100) NOT NULL,
    entity_type VARCHAR(80) NOT NULL,
    entity_id BIGINT,
    details JSON,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (user_id) REFERENCES users(user_id),
    INDEX idx_audit_entity (entity_type, entity_id, created_at),
    INDEX idx_audit_time (created_at)
) ENGINE=InnoDB;
