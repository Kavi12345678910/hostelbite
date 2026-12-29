package com.hostel.foodmanagement.service;

import com.hostel.foodmanagement.entity.Account;
import com.hostel.foodmanagement.repository.AccountRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService implements UserDetailsService {
    private final AccountRepository accounts;
    private final JdbcTemplate db;
    private final Clock clock;

    public AccountService(AccountRepository accounts, JdbcTemplate db, Clock clock) {
        this.accounts = accounts;
        this.db = db;
        this.clock = clock;
    }

    public Optional<Account> find(String email) {
        return accounts.findByEmail(email.trim());
    }

    @Override
    public UserDetails loadUserByUsername(String email) {
        Account account = find(email).orElseThrow(() -> new UsernameNotFoundException("Invalid login"));
        return User.withUsername(account.getEmail()).password(account.getPasswordHash())
                .roles(account.getRole().name()).disabled(!account.isActive() || account.isPasswordChangeRequired())
                .accountLocked(account.isLocked(LocalDateTime.now(clock))).build();
    }

    // One atomic update: concurrent failures cannot overwrite each other's counters.
    public void failed(String email) {
        if (email == null || email.length() > 254) return;
        db.update("""
            UPDATE users SET
              locked_until = IF(failed_login_attempts >= 4, DATE_ADD(NOW(), INTERVAL 15 MINUTE), NULL),
              failed_login_attempts = IF(failed_login_attempts >= 4, 0, failed_login_attempts + 1)
            WHERE email=? AND account_status='ACTIVE' AND (locked_until IS NULL OR locked_until <= NOW())
            """, email.trim());
    }

    @Transactional
    public void signedIn(String email) {
        db.update("UPDATE users SET failed_login_attempts=0, locked_until=NULL WHERE email=? AND (locked_until IS NULL OR locked_until <= NOW())", email);
        audit(find(email).orElseThrow(), "SIGNED_IN");
    }

    public void audit(Account account, String action) {
        db.update("INSERT INTO audit_logs(user_id,action,entity_type,entity_id) VALUES (?,?,'USER',?)",
                account.getUserId(), action, account.getUserId());
    }

    public static boolean validPassword(String password) {
        return password != null && !password.isBlank() && password.length() >= 12
                && password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }
}
