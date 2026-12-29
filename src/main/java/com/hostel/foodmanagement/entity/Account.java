package com.hostel.foodmanagement.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "users")
public class Account {
    public enum Role { STUDENT, STAFF, ADMIN }
    public enum Status { ACTIVE, INACTIVE }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long userId;
    private String fullName;
    private String email;
    private String passwordHash;
    @Enumerated(EnumType.STRING)
    private Role role;
    @Enumerated(EnumType.STRING)
    private Status accountStatus;
    private LocalDateTime lockedUntil;
    private boolean passwordChangeRequired;

    protected Account() {}

    public Account(String name, String email, String hash, Role role) {
        this.fullName = name;
        this.email = email;
        this.passwordHash = hash;
        this.role = role;
        this.accountStatus = Status.ACTIVE;
    }

    public Long getUserId() { return userId; }
    public String getFullName() { return fullName; }
    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public Role getRole() { return role; }
    public boolean isActive() { return accountStatus == Status.ACTIVE; }
    public boolean isLocked(LocalDateTime now) { return lockedUntil != null && lockedUntil.isAfter(now); }
    public boolean isPasswordChangeRequired() { return passwordChangeRequired; }
}
